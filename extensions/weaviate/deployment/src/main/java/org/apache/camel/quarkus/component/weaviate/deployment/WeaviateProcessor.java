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
package org.apache.camel.quarkus.component.weaviate.deployment;

import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.BytecodeTransformerBuildItem;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.IndexDependencyBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import org.jboss.jandex.IndexView;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

class WeaviateProcessor {

    private static final String FEATURE = "camel-weaviate";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    void registerForReflection(CombinedIndexBuildItem combinedIndex, BuildProducer<ReflectiveClassBuildItem> reflectiveClass) {
        IndexView index = combinedIndex.getIndex();

        String[] dtos = index.getKnownClasses().stream()
                .map(ci -> ci.name().toString())
                .filter(n -> n.startsWith("io.weaviate.client6.v1.api."))
                .sorted()
                .toArray(String[]::new);

        reflectiveClass.produce(ReflectiveClassBuildItem.builder(dtos).methods().fields().build());

        // Internal records that Gson deserializes from REST error responses
        reflectiveClass.produce(ReflectiveClassBuildItem.builder(
                "io.weaviate.client6.v1.internal.rest.EndpointBase$ErrorResponse1",
                "io.weaviate.client6.v1.internal.rest.EndpointBase$ErrorResponse1$ErrorMessage",
                "io.weaviate.client6.v1.internal.rest.EndpointBase$ErrorResponse2")
                .methods()
                .fields()
                .build());
    }

    @BuildStep
    IndexDependencyBuildItem registerDependencyForIndex() {
        return new IndexDependencyBuildItem("io.weaviate", "client6");
    }

    @BuildStep
    void relocateShadedGrpcCalls(
            CombinedIndexBuildItem index,
            BuildProducer<BytecodeTransformerBuildItem> transformers) {

        index.getIndex().getKnownClasses().stream()
                .filter(ci -> ci.name().toString().startsWith("io.weaviate.client6"))
                .forEach(ci -> transformers.produce(new BytecodeTransformerBuildItem(
                        ci.name().toString(),
                        (name, cv) -> new ShadedRelocationVisitor(cv))));
    }

    private static class ShadedRelocationVisitor extends ClassRemapper {
        ShadedRelocationVisitor(ClassVisitor cv) {
            super(Opcodes.ASM9, cv, new Remapper(Opcodes.ASM9) {
                @Override
                public String map(String internalName) {
                    if (internalName == null) {
                        return null;
                    }
                    if (internalName.startsWith("io/grpc/netty/shaded/io/grpc")) {
                        return internalName.replace("io/grpc/netty/shaded/io/grpc", "io/grpc");
                    }
                    if (internalName.startsWith("io/grpc/netty/shaded/io/netty")) {
                        return internalName.replace("io/grpc/netty/shaded/io/netty", "io/netty");
                    }
                    return super.map(internalName);
                }
            });
        }
    }
}
