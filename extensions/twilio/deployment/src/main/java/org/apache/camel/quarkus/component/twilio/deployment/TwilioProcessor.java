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
package org.apache.camel.quarkus.component.twilio.deployment;

import java.util.stream.Stream;

import com.twilio.base.Creator;
import com.twilio.base.Deleter;
import com.twilio.base.Fetcher;
import com.twilio.base.Reader;
import com.twilio.base.Updater;
import com.twilio.type.Endpoint;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.AdditionalApplicationArchiveMarkerBuildItem;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.ExtensionSslNativeSupportBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.RuntimeInitializedClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ServiceProviderBuildItem;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;

class TwilioProcessor {

    private static final String FEATURE = "camel-twilio";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    ExtensionSslNativeSupportBuildItem activateSslNativeSupport() {
        return new ExtensionSslNativeSupportBuildItem(FEATURE);
    }

    @BuildStep
    AdditionalApplicationArchiveMarkerBuildItem boxArchiveMarker() {
        return new AdditionalApplicationArchiveMarkerBuildItem("com/twilio");
    }

    @BuildStep
    void registerForReflection(BuildProducer<ReflectiveClassBuildItem> reflectiveClass, CombinedIndexBuildItem combinedIndex) {
        IndexView index = combinedIndex.getIndex();

        // Register Twilio API CRUD generator classes for reflection
        String[] reflectiveClasses = Stream.of(Creator.class, Deleter.class, Fetcher.class, Reader.class, Updater.class)
                .map(aClass -> aClass.getName())
                .map(DotName::createSimple)
                .flatMap(dotName -> index.getAllKnownSubclasses(dotName).stream())
                .map(classInfo -> classInfo.name().toString())
                .filter(className -> className.startsWith("com.twilio.rest.api.v2010"))
                .toArray(String[]::new);
        reflectiveClass.produce(ReflectiveClassBuildItem.builder(reflectiveClasses).methods().build());

        // Register Twilio types and JWT payloads for Jackson (de)serialization
        String[] types = index.getKnownClasses()
                .stream()
                .map(classInfo -> classInfo.name().toString())
                .filter(className -> className.startsWith("com.twilio.type.") || className.startsWith("com.twilio.jwt."))
                .toArray(String[]::new);
        reflectiveClass.produce(ReflectiveClassBuildItem.builder(types).fields().methods().build());

        // Register Twilio Endpoint implementors for reflection
        String[] endpointImplementors = index.getAllKnownImplementations(DotName.createSimple(Endpoint.class.getName()))
                .stream()
                .map(classInfo -> classInfo.name().toString())
                .toArray(String[]::new);

        reflectiveClass.produce(ReflectiveClassBuildItem.builder(endpointImplementors).build());
    }

    @BuildStep
    void registerJjwtImplForReflection(BuildProducer<ReflectiveClassBuildItem> reflectiveClass) {
        // The Twilio JWT classes, such as AccessToken, use jjwt. jjwt-api creates these jjwt-impl classes by name
        reflectiveClass.produce(ReflectiveClassBuildItem.builder(
                "io.jsonwebtoken.impl.DefaultClaimsBuilder",
                "io.jsonwebtoken.impl.DefaultJwtBuilder",
                "io.jsonwebtoken.impl.DefaultJwtHeaderBuilder",
                "io.jsonwebtoken.impl.DefaultJwtParserBuilder",
                "io.jsonwebtoken.impl.io.StandardCompressionAlgorithms",
                "io.jsonwebtoken.impl.security.DefaultDynamicJwkBuilder",
                "io.jsonwebtoken.impl.security.DefaultJwkParserBuilder",
                "io.jsonwebtoken.impl.security.DefaultJwkSetBuilder",
                "io.jsonwebtoken.impl.security.DefaultJwkSetParserBuilder",
                "io.jsonwebtoken.impl.security.DefaultKeyOperationBuilder",
                "io.jsonwebtoken.impl.security.DefaultKeyOperationPolicyBuilder",
                "io.jsonwebtoken.impl.security.StandardCurves",
                "io.jsonwebtoken.impl.security.StandardEncryptionAlgorithms",
                "io.jsonwebtoken.impl.security.StandardHashAlgorithms",
                "io.jsonwebtoken.impl.security.StandardKeyAlgorithms",
                "io.jsonwebtoken.impl.security.StandardKeyOperations",
                "io.jsonwebtoken.impl.security.StandardSecureDigestAlgorithms")
                .constructors()
                .build());

        // jjwt-api calls static methods of these classes by name
        reflectiveClass.produce(ReflectiveClassBuildItem.builder(
                "io.jsonwebtoken.impl.security.JwksBridge",
                "io.jsonwebtoken.impl.security.KeysBridge")
                .methods()
                .build());
    }

    @BuildStep
    void registerJjwtServiceProviders(BuildProducer<ServiceProviderBuildItem> serviceProvider) {
        Stream.of("io.jsonwebtoken.io.Serializer", "io.jsonwebtoken.io.Deserializer")
                .map(ServiceProviderBuildItem::allProvidersFromClassPath)
                .forEach(serviceProvider::produce);
    }

    @BuildStep
    RuntimeInitializedClassBuildItem runtimeInitializedClasses() {
        // Holds a static SecureRandom
        return new RuntimeInitializedClassBuildItem("io.jsonwebtoken.impl.security.Randoms");
    }
}
