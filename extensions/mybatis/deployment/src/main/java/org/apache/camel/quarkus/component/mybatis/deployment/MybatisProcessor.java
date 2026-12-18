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

import java.nio.charset.StandardCharsets;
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
import io.quarkus.deployment.builditem.GeneratedResourceBuildItem;
import io.quarkus.deployment.builditem.NativeImageFeatureBuildItem;
import io.quarkus.deployment.pkg.steps.NativeOrNativeSourcesBuild;
import io.quarkus.runtime.configuration.ConfigurationException;
import org.apache.camel.component.mybatis.MyBatisBeanComponent;
import org.apache.camel.component.mybatis.MyBatisComponent;
import org.apache.camel.quarkus.component.mybatis.runtime.CamelMyBatisRecorder;
import org.apache.camel.quarkus.component.mybatis.runtime.MyBatisMapperProxyFeature;
import org.apache.camel.quarkus.core.deployment.spi.CamelBeanBuildItem;
import org.apache.ibatis.builder.xml.XMLMapperEntityResolver;
import org.apache.ibatis.parsing.XNode;
import org.apache.ibatis.parsing.XPathParser;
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
            BuildProducer<GeneratedResourceBuildItem> generatedResources,
            BuildProducer<NativeImageFeatureBuildItem> nativeImageFeatures) {
        // quarkus-mybatis registers @Mapper interfaces for proxy creation, but mybatis-bean also needs the proxy class
        // registered for reflection, and needs mappers found through statement annotations or XML namespaces
        Set<String> mappers = findMapperInterfaces(combinedIndex.getIndex(), findXmlMapperNamespaces(applicationArchives));
        if (mappers.isEmpty()) {
            return;
        }

        generatedResources.produce(new GeneratedResourceBuildItem(MyBatisMapperProxyFeature.MAPPERS_RESOURCE,
                String.join("\n", mappers).getBytes(StandardCharsets.UTF_8)));
        nativeImageFeatures.produce(new NativeImageFeatureBuildItem(MyBatisMapperProxyFeature.class));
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

    // Mapper namespaces are only declared in XML, so every XML file in the application archives is checked for a <mapper>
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
