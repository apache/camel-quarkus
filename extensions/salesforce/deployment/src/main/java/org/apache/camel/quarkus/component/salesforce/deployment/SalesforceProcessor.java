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
package org.apache.camel.quarkus.component.salesforce.deployment;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.ExtensionSslNativeSupportBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveFieldBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveMethodBuildItem;
import org.apache.camel.component.salesforce.api.dto.AbstractDTOBase;
import org.apache.camel.quarkus.core.deployment.spi.CamelPackageScanClassBuildItem;
import org.apache.camel.support.jsse.KeyStoreParameters;
import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;

class SalesforceProcessor {

    private static final String SALESFORCE_DTO_PACKAGE = "org.apache.camel.component.salesforce.api.dto";
    private static final String SALESFORCE_EVENTBUS_PACKAGE = "com.sforce.eventbus";
    private static final String SALESFORCE_INTERNAL_DTO_PACKAGE = "org.apache.camel.component.salesforce.internal.dto";
    private static final String FEATURE = "camel-salesforce";
    private static final DotName SPECIFIC_RECORD = DotName.createSimple("org.apache.avro.specific.SpecificRecord");
    private static final DotName SPECIFIC_RECORD_BASE = DotName.createSimple("org.apache.avro.specific.SpecificRecordBase");
    private static final DotName JSON_VALUE = DotName.createSimple("com.fasterxml.jackson.annotation.JsonValue");
    private static final DotName JSON_TYPE_RESOLVER = DotName
            .createSimple("tools.jackson.databind.annotation.JsonTypeResolver");

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    ExtensionSslNativeSupportBuildItem activateSslNativeSupport() {
        return new ExtensionSslNativeSupportBuildItem(FEATURE);
    }

    @BuildStep
    void registerForReflection(
            CombinedIndexBuildItem combinedIndex,
            BuildProducer<ReflectiveClassBuildItem> reflectiveClass,
            BuildProducer<CamelPackageScanClassBuildItem> packageScanClass) {

        IndexView index = combinedIndex.getIndex();

        // NOTE: DTO classes are registered for reflection with fields and methods due to:
        // https://issues.apache.org/jira/browse/CAMEL-16860

        // Register Camel Salesforce DTO classes for reflection
        String[] camelSalesforceDtoClasses = index.getKnownClasses()
                .stream()
                .map(classInfo -> classInfo.name().toString())
                .filter(className -> className.startsWith(SALESFORCE_DTO_PACKAGE)
                        || className.startsWith(SALESFORCE_INTERNAL_DTO_PACKAGE))
                .toArray(String[]::new);

        reflectiveClass.produce(ReflectiveClassBuildItem.builder(camelSalesforceDtoClasses).methods().fields().build());

        // Register user generated DTOs for reflection
        DotName dtoBaseName = DotName.createSimple(AbstractDTOBase.class.getName());
        String[] userDtoClasses = index.getAllKnownSubclasses(dtoBaseName)
                .stream()
                .map(classInfo -> classInfo.name().toString())
                .filter(className -> !className.startsWith("org.apache.camel.component.salesforce"))
                .toArray(String[]::new);

        reflectiveClass.produce(ReflectiveClassBuildItem.builder(userDtoClasses).methods().fields().build());
        reflectiveClass.produce(ReflectiveClassBuildItem.builder(KeyStoreParameters.class).methods().build());

        // Ensure package scanning for user DTO classes can work in native mode
        packageScanClass.produce(new CamelPackageScanClassBuildItem(userDtoClasses));
    }

    // Jackson invokes @JsonValue members reflectively, such as the value() of the generated picklist enums, and
    // Quarkus does not register them
    @BuildStep
    void registerJsonValueMembers(
            CombinedIndexBuildItem combinedIndex,
            BuildProducer<ReflectiveMethodBuildItem> reflectiveMethod,
            BuildProducer<ReflectiveFieldBuildItem> reflectiveField) {
        for (AnnotationInstance instance : combinedIndex.getIndex().getAnnotations(JSON_VALUE)) {
            AnnotationTarget target = instance.target();
            if (target.kind() == AnnotationTarget.Kind.METHOD) {
                reflectiveMethod.produce(new ReflectiveMethodBuildItem(getClass().getName(), target.asMethod()));
            } else if (target.kind() == AnnotationTarget.Kind.FIELD) {
                reflectiveField.produce(new ReflectiveFieldBuildItem(getClass().getName(), target.asField()));
            }
        }
    }

    // Generated DTOs annotate lookups that reference more than one SObject type with
    // @JsonTypeResolver(AsNestedPropertyResolver.class), which Jackson instantiates reflectively, and Quarkus does not
    // register them
    @BuildStep
    void registerJsonTypeResolvers(
            CombinedIndexBuildItem combinedIndex,
            BuildProducer<ReflectiveClassBuildItem> reflectiveClass) {
        String[] typeResolverClasses = combinedIndex.getIndex()
                .getAnnotations(JSON_TYPE_RESOLVER)
                .stream()
                .map(annotation -> annotation.value().asClass().name().toString())
                .distinct()
                .toArray(String[]::new);

        if (typeResolverClasses.length > 0) {
            reflectiveClass.produce(ReflectiveClassBuildItem.builder(typeResolverClasses).build());
        }
    }

    @BuildStep
    CamelPackageScanClassBuildItem registerEventBusPackageScanClasses(CombinedIndexBuildItem combinedIndexBuildItem) {
        Set<String> eventBusDTOClasses = combinedIndexBuildItem.getIndex()
                .getClassesInPackage(SALESFORCE_EVENTBUS_PACKAGE)
                .stream()
                .map(classInfo -> classInfo.name().toString())
                .collect(Collectors.toUnmodifiableSet());
        return new CamelPackageScanClassBuildItem(eventBusDTOClasses);
    }

    // Avro reads the SCHEMA$ field of SpecificRecord classes reflectively. Quarkus only registers classes annotated
    // with @AvroGenerated, so register the event classes that do not have it, such as those written by hand
    @BuildStep
    void registerEventBusSpecificRecordsForReflection(
            CombinedIndexBuildItem combinedIndex,
            BuildProducer<ReflectiveClassBuildItem> reflectiveClass) {
        IndexView index = combinedIndex.getIndex();
        // The Avro jar is not indexed, so subclasses of SpecificRecordBase are not known implementations of SpecificRecord
        String[] specificRecordClasses = Stream.concat(
                index.getAllKnownImplementations(SPECIFIC_RECORD).stream(),
                index.getAllKnownSubclasses(SPECIFIC_RECORD_BASE).stream())
                .filter(classInfo -> classInfo.name().packagePrefix().equals(SALESFORCE_EVENTBUS_PACKAGE))
                .map(classInfo -> classInfo.name().toString())
                .distinct()
                .toArray(String[]::new);

        if (specificRecordClasses.length > 0) {
            reflectiveClass.produce(ReflectiveClassBuildItem.builder(specificRecordClasses).methods().fields().build());
        }
    }
}
