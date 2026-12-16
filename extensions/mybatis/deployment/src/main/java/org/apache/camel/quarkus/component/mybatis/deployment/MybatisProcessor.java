/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.camel.quarkus.component.mybatis.deployment;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.quarkiverse.mybatis.deployment.SqlSessionFactoryBuildItem;
import io.quarkus.deployment.ApplicationArchive;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.ApplicationArchivesBuildItem;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.GeneratedNativeImageClassBuildItem;
import io.quarkus.deployment.builditem.NativeImageFeatureBuildItem;
import io.quarkus.deployment.pkg.steps.NativeOrNativeSourcesBuild;
import io.quarkus.gizmo2.Const;
import io.quarkus.gizmo2.Gizmo;
import io.quarkus.gizmo2.LocalVar;
import io.quarkus.gizmo2.desc.MethodDesc;
import io.quarkus.runtime.configuration.ConfigurationException;
import org.apache.camel.component.mybatis.MyBatisBeanComponent;
import org.apache.camel.component.mybatis.MyBatisComponent;
import org.apache.camel.quarkus.component.mybatis.runtime.CamelMyBatisRecorder;
import org.apache.camel.quarkus.core.deployment.spi.CamelBeanBuildItem;
import org.apache.ibatis.builder.xml.XMLMapperEntityResolver;
import org.apache.ibatis.parsing.XNode;
import org.apache.ibatis.parsing.XPathParser;
import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.hosted.RuntimeProxyCreation;
import org.graalvm.nativeimage.hosted.RuntimeReflection;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;
import org.jboss.logging.Logger;

class MybatisProcessor {

    private static final Logger LOG = Logger.getLogger(MybatisProcessor.class);
    private static final String FEATURE = "camel-mybatis";
    private static final List<DotName> STATEMENT_ANNOTATIONS = Stream.of(
            "Select", "Insert", "Update", "Delete", "SelectProvider", "InsertProvider", "UpdateProvider", "DeleteProvider")
            .flatMap(name -> Stream.of(name, name + "$List"))
            .map(name -> DotName.createSimple("org.apache.ibatis.annotations." + name))
            .toList();
    private static final DotName MAPPER = DotName.createSimple("org.apache.ibatis.annotations.Mapper");
    private static final String MAPPER_PROXY_FEATURE = "org.apache.camel.quarkus.component.mybatis.MyBatisMapperProxyFeature";
    private static final MethodDesc CLASS_FOR_NAME = MethodDesc.of(Class.class, "forName", Class.class, String.class,
            boolean.class, ClassLoader.class);
    private static final MethodDesc CLASS_GET_CLASS_LOADER = MethodDesc.of(Class.class, "getClassLoader",
            ClassLoader.class);
    private static final MethodDesc CLASS_GET_METHODS = MethodDesc.of(Class.class, "getMethods", Method[].class);
    private static final MethodDesc PROXY_GET_PROXY_CLASS = MethodDesc.of(Proxy.class, "getProxyClass", Class.class,
            ClassLoader.class, Class[].class);
    private static final MethodDesc RUNTIME_PROXY_CREATION_REGISTER = MethodDesc.of(RuntimeProxyCreation.class,
            "register", void.class, Class[].class);
    private static final MethodDesc RUNTIME_REFLECTION_REGISTER_CLASSES = MethodDesc.of(RuntimeReflection.class,
            "register", void.class, Class[].class);
    private static final MethodDesc RUNTIME_REFLECTION_REGISTER_EXECUTABLES = MethodDesc.of(RuntimeReflection.class,
            "register", void.class, Executable[].class);

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @Record(ExecutionTime.STATIC_INIT)
    @BuildStep
    CamelBeanBuildItem mybatisComponent(
            List<SqlSessionFactoryBuildItem> sqlSessionFactoryBuildItems, CamelMyBatisRecorder recorder) throws Throwable {
        return new CamelBeanBuildItem("mybatis", MyBatisComponent.class.getName(),
                recorder.createMyBatisComponent(
                        findXmlSqlSessionFactory(sqlSessionFactoryBuildItems).getSqlSessionFactory()));
    }

    @Record(ExecutionTime.STATIC_INIT)
    @BuildStep
    CamelBeanBuildItem mybatisBeanComponent(
            List<SqlSessionFactoryBuildItem> sqlSessionFactoryBuildItems, CamelMyBatisRecorder recorder) throws Throwable {
        return new CamelBeanBuildItem("mybatis-bean", MyBatisBeanComponent.class.getName(),
                recorder.createMyBatisBeanComponent(
                        findXmlSqlSessionFactory(sqlSessionFactoryBuildItems).getSqlSessionFactory()));
    }

    @BuildStep(onlyIf = NativeOrNativeSourcesBuild.class)
    void registerMapperProxies(
            CombinedIndexBuildItem combinedIndex,
            ApplicationArchivesBuildItem applicationArchives,
            BuildProducer<GeneratedNativeImageClassBuildItem> nativeImageClasses,
            BuildProducer<NativeImageFeatureBuildItem> nativeImageFeatures) {
        // quarkus-mybatis registers @Mapper interfaces for proxy creation, but mybatis-bean also needs the proxy class
        // registered for reflection, and needs mappers found through statement annotations or XML namespaces
        Set<String> mappers = findMapperInterfaces(combinedIndex.getIndex(), findXmlMapperNamespaces(applicationArchives));
        if (mappers.isEmpty()) {
            return;
        }

        Gizmo gizmo = Gizmo.create((resourceName, bytes) -> {
            if (resourceName.endsWith(".class")) {
                String className = resourceName.substring(0, resourceName.length() - 6).replace('/', '.');
                nativeImageClasses.produce(new GeneratedNativeImageClassBuildItem(className, bytes));
            }
        });

        // Camel bean binding introspects and invokes the methods of the proxy class itself, so the generated feature
        // registers the proxy class and its methods for reflection in addition to the mapper interface
        gizmo.class_(MAPPER_PROXY_FEATURE, cc -> {
            cc.implements_(Feature.class);
            cc.defaultConstructor();
            cc.method("beforeAnalysis", mc -> {
                mc.public_();
                mc.parameter("access", Feature.BeforeAnalysisAccess.class);
                mc.body(b0 -> {
                    LocalVar featureClassLoader = b0.localVar("featureClassLoader",
                            b0.invokeVirtual(CLASS_GET_CLASS_LOADER, Const.of(cc.type())));
                    for (String mapper : mappers) {
                        b0.block(b1 -> {
                            LocalVar mapperClass = b1.localVar("mapperClass",
                                    b1.invokeStatic(CLASS_FOR_NAME, Const.of(mapper), Const.of(false), featureClassLoader));
                            b1.invokeStatic(RUNTIME_PROXY_CREATION_REGISTER, b1.newArray(Class.class, mapperClass));
                            b1.invokeStatic(RUNTIME_REFLECTION_REGISTER_CLASSES, b1.newArray(Class.class, mapperClass));
                            b1.invokeStatic(RUNTIME_REFLECTION_REGISTER_EXECUTABLES,
                                    b1.invokeVirtual(CLASS_GET_METHODS, mapperClass));

                            LocalVar proxyClass = b1.localVar("proxyClass", b1.invokeStatic(PROXY_GET_PROXY_CLASS,
                                    b1.invokeVirtual(CLASS_GET_CLASS_LOADER, mapperClass),
                                    b1.newArray(Class.class, mapperClass)));
                            b1.invokeStatic(RUNTIME_REFLECTION_REGISTER_CLASSES, b1.newArray(Class.class, proxyClass));
                            b1.invokeStatic(RUNTIME_REFLECTION_REGISTER_EXECUTABLES,
                                    b1.invokeVirtual(CLASS_GET_METHODS, proxyClass));
                        });
                    }
                    b0.return_();
                });
            });
        });

        nativeImageFeatures.produce(new NativeImageFeatureBuildItem(MAPPER_PROXY_FEATURE));
    }

    private static Set<String> findMapperInterfaces(IndexView index, Set<String> xmlMapperNamespaces) {
        Set<DotName> mappers = new HashSet<>();
        STATEMENT_ANNOTATIONS.stream()
                .flatMap(annotation -> index.getAnnotations(annotation).stream())
                .filter(annotation -> annotation.target().kind() == AnnotationTarget.Kind.METHOD)
                .map(annotation -> annotation.target().asMethod().declaringClass())
                .filter(ClassInfo::isInterface)
                .forEach(classInfo -> mappers.add(classInfo.name()));
        index.getAnnotations(MAPPER).stream()
                .filter(annotation -> annotation.target().kind() == AnnotationTarget.Kind.CLASS)
                .map(annotation -> annotation.target().asClass())
                .filter(ClassInfo::isInterface)
                .forEach(classInfo -> mappers.add(classInfo.name()));
        xmlMapperNamespaces.stream()
                .map(index::getClassByName)
                .filter(classInfo -> classInfo != null && classInfo.isInterface())
                .forEach(classInfo -> mappers.add(classInfo.name()));

        // The proxy is created for the interface passed to getMapper(), which may only inherit the mapper methods
        for (DotName mapper : List.copyOf(mappers)) {
            index.getAllKnownSubinterfaces(mapper).forEach(classInfo -> mappers.add(classInfo.name()));
        }

        return mappers.stream()
                .map(DotName::toString)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> findXmlMapperNamespaces(ApplicationArchivesBuildItem applicationArchives) {
        Set<String> namespaces = new HashSet<>();
        for (ApplicationArchive archive : applicationArchives.getAllApplicationArchives()) {
            archive.accept(tree -> tree.walk(visit -> {
                String path = visit.getRelativePath("/");
                if (!path.endsWith(".xml") || Files.isDirectory(visit.getPath())) {
                    return;
                }
                try {
                    String xml = Files.readString(visit.getPath());
                    if (xml.contains("<mapper")) {
                        XNode mapper = new XPathParser(xml, false, null, new XMLMapperEntityResolver()).evalNode("/mapper");
                        if (mapper != null && mapper.getStringAttribute("namespace") != null) {
                            namespaces.add(mapper.getStringAttribute("namespace"));
                        }
                    }
                } catch (Exception e) {
                    LOG.debugf(e, "Unable to read the MyBatis mapper namespace from %s", path);
                }
            }));
        }
        return namespaces;
    }

    private SqlSessionFactoryBuildItem findXmlSqlSessionFactory(
            List<SqlSessionFactoryBuildItem> sqlSessionFactoryBuildItems) throws Throwable {
        return sqlSessionFactoryBuildItems.stream().filter(s -> s.isFromXmlConfig()).findFirst()
                .orElseThrow((Supplier<Throwable>) () -> new ConfigurationException("No MyBatis XML Config"));
    }
}
