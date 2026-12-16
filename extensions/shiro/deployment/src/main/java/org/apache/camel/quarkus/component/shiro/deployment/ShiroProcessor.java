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
package org.apache.camel.quarkus.component.shiro.deployment;

import java.io.File;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URL;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.Calendar;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.IndexDependencyBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import org.apache.shiro.lang.ShiroException;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;
import org.jboss.jandex.MethodInfo;

class ShiroProcessor {

    private static final String FEATURE = "camel-shiro";

    private static final List<String> SHIRO_INDEXED_ARTIFACTS = List.of(
            "shiro-cache",
            "shiro-config-ogdl",
            "shiro-core",
            "shiro-crypto-cipher",
            "shiro-crypto-core",
            "shiro-crypto-hash",
            "shiro-event");

    // Requires the optional commons-configuration2 dependency and is replaced by ReflectionBuilderSubstitute
    private static final DotName COMMONS_INTERPOLATOR_NAME = DotName
            .createSimple("org.apache.shiro.config.ogdl.CommonsInterpolator");

    private static final DotName SHIRO_EXCEPTION_NAME = DotName.createSimple(ShiroException.class.getName());

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    ReflectiveClassBuildItem registerForReflection(CombinedIndexBuildItem combinedIndex) {
        List<String> reflectiveClasses = combinedIndex.getIndex()
                .getAllKnownSubclasses(SHIRO_EXCEPTION_NAME)
                .stream()
                .map(c -> c.name().toString())
                .filter(n -> n.startsWith("org.apache.shiro.auth"))
                .collect(Collectors.toList());

        // commons-beanutils converter types and their array counterparts need to be registered for reflection
        reflectiveClasses.add(BigDecimal.class.getName());
        reflectiveClasses.add(BigDecimal[].class.getName());
        reflectiveClasses.add(BigInteger.class.getName());
        reflectiveClasses.add(BigInteger[].class.getName());
        reflectiveClasses.add(Boolean.class.getName());
        reflectiveClasses.add(Boolean[].class.getName());
        reflectiveClasses.add(Byte.class.getName());
        reflectiveClasses.add(Byte[].class.getName());
        reflectiveClasses.add(Calendar.class.getName());
        reflectiveClasses.add(Calendar[].class.getName());
        reflectiveClasses.add(Character.class.getName());
        reflectiveClasses.add(Character[].class.getName());
        reflectiveClasses.add(java.util.Date.class.getName());
        reflectiveClasses.add(java.util.Date[].class.getName());
        reflectiveClasses.add(java.sql.Date.class.getName());
        reflectiveClasses.add(java.sql.Date[].class.getName());
        reflectiveClasses.add(Double.class.getName());
        reflectiveClasses.add(Double[].class.getName());
        reflectiveClasses.add(File.class.getName());
        reflectiveClasses.add(File[].class.getName());
        reflectiveClasses.add(Float.class.getName());
        reflectiveClasses.add(Float[].class.getName());
        reflectiveClasses.add(Integer.class.getName());
        reflectiveClasses.add(Integer[].class.getName());
        reflectiveClasses.add(Long.class.getName());
        reflectiveClasses.add(Long[].class.getName());
        reflectiveClasses.add(Short.class.getName());
        reflectiveClasses.add(Short[].class.getName());
        reflectiveClasses.add(String.class.getName());
        reflectiveClasses.add(String[].class.getName());
        reflectiveClasses.add(Time.class.getName());
        reflectiveClasses.add(Time[].class.getName());
        reflectiveClasses.add(Timestamp.class.getName());
        reflectiveClasses.add(Timestamp[].class.getName());
        reflectiveClasses.add(URL.class.getName());
        reflectiveClasses.add(URL[].class.getName());

        return ReflectiveClassBuildItem.builder(reflectiveClasses.toArray(new String[reflectiveClasses.size()]))
                .build();
    }

    @BuildStep
    ReflectiveClassBuildItem registerIniConfigurableClassesForReflection(CombinedIndexBuildItem combinedIndex) {
        // The INI [main] section instantiates objects by class name and sets their properties with commons-beanutils,
        // which also invokes setters inherited from superclasses
        IndexView index = combinedIndex.getIndex();
        Set<String> classes = new TreeSet<>();
        index.getKnownClasses()
                .stream()
                .filter(ShiroProcessor::isShiroClass)
                .filter(classInfo -> !classInfo.name().equals(COMMONS_INTERPOLATOR_NAME))
                .filter(classInfo -> Modifier.isPublic(classInfo.flags()))
                .filter(classInfo -> !classInfo.isInterface() && !Modifier.isAbstract(classInfo.flags()))
                .filter(classInfo -> classInfo.nestingType() == ClassInfo.NestingType.TOP_LEVEL)
                .filter(classInfo -> {
                    MethodInfo constructor = classInfo.method("<init>");
                    return constructor != null && Modifier.isPublic(constructor.flags());
                })
                .forEach(classInfo -> {
                    ClassInfo current = classInfo;
                    while (current != null && isShiroClass(current)) {
                        classes.add(current.name().toString());
                        current = index.getClassByName(current.superName());
                    }
                });
        return ReflectiveClassBuildItem.builder(classes.toArray(new String[0])).methods().build();
    }

    private static boolean isShiroClass(ClassInfo classInfo) {
        return classInfo.name().toString().startsWith("org.apache.shiro.");
    }

    @BuildStep
    void registerDependenciesForIndex(BuildProducer<IndexDependencyBuildItem> indexDependencies) {
        for (String artifactId : SHIRO_INDEXED_ARTIFACTS) {
            indexDependencies.produce(new IndexDependencyBuildItem("org.apache.shiro", artifactId));
        }
    }

}
