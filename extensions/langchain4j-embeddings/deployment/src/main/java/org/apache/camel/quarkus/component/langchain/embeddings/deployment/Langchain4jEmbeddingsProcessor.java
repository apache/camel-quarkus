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
package org.apache.camel.quarkus.component.langchain.embeddings.deployment;

import io.quarkus.bootstrap.classloading.QuarkusClassLoader;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.CamelServiceDestination;
import org.apache.camel.quarkus.core.deployment.spi.CamelServicePatternBuildItem;

class Langchain4jEmbeddingsProcessor {
    private static final String FEATURE = "camel-langchain4j-embeddings";
    private static final String DOCLING_CHUNK = "ai.docling.serve.api.chunk.response.Chunk";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    CamelServicePatternBuildItem excludeDoclingChunksTransformer() {
        // The docling-chunks transformer needs the optional docling-serve-api (e.g. from camel-quarkus-docling)
        if (!QuarkusClassLoader.isClassPresentAtRuntime(DOCLING_CHUNK)) {
            return new CamelServicePatternBuildItem(CamelServiceDestination.DISCOVERY, false,
                    "META-INF/services/org/apache/camel/transformer/langchain4j-embeddings-docling-chunks");
        }
        return null;
    }
}
