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
package org.apache.camel.quarkus.component.langchain4j.embeddingstore.deployment;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.quarkus.runtime.configuration.ConfigurationException;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.RagBridgeConfig;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.RagBridgeConfig.AugmentorConfig;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.deployment.Langchain4jEmbeddingstoreRagProcessor.AugmentorDefinition;
import org.junit.jupiter.api.Test;

import static org.apache.camel.quarkus.component.langchain4j.embeddingstore.deployment.Langchain4jEmbeddingstoreRagProcessor.validateAugmentor;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RagAugmentorRetrieversValidationTest {

    @Test
    void storeOnlyIsValid() {
        assertDoesNotThrow(() -> validateAugmentor("a", new AugmentorDefinition("store", null, false), Set.of()));
    }

    @Test
    void retrieversOnlyIsValid() {
        assertDoesNotThrow(() -> validateAugmentor("a",
                new AugmentorDefinition(null, null, false, List.of("orders")), Set.of("orders", "kb")));
    }

    @Test
    void noSourceFailsTheBuild() {
        ConfigurationException e = assertThrows(ConfigurationException.class,
                () -> validateAugmentor("a", new AugmentorDefinition(null, null, false), Set.of()));
        assertTrue(e.getMessage().contains("has no source"), e.getMessage());
    }

    @Test
    void modelWithoutStoreFailsTheBuild() {
        ConfigurationException e = assertThrows(ConfigurationException.class,
                () -> validateAugmentor("a", new AugmentorDefinition(null, "model", false, List.of("orders")),
                        Set.of("orders")));
        assertTrue(e.getMessage().contains("without .embedding-store-name"), e.getMessage());
    }

    @Test
    void unknownRetrieverFailsTheBuild() {
        ConfigurationException e = assertThrows(ConfigurationException.class,
                () -> validateAugmentor("a", new AugmentorDefinition("store", null, false, List.of("orders", "typo")),
                        Set.of("orders")));
        assertTrue(e.getMessage().contains("[typo]"), e.getMessage());
        assertTrue(e.getMessage().contains("declared: [orders]"), e.getMessage());
    }

    @Test
    void duplicateRetrieverFailsTheBuild() {
        ConfigurationException e = assertThrows(ConfigurationException.class,
                () -> validateAugmentor("a", new AugmentorDefinition(null, null, false, List.of("orders", "orders")),
                        Set.of("orders")));
        assertTrue(e.getMessage().contains("[orders]"), e.getMessage());
        assertTrue(e.getMessage().contains("more than once"), e.getMessage());
    }

    @Test
    void storeNamedLikeRetrieverFailsTheBuild() {
        ConfigurationException e = assertThrows(ConfigurationException.class,
                () -> validateAugmentor("a", new AugmentorDefinition("orders", null, false, List.of("orders")),
                        Set.of("orders")));
        assertTrue(e.getMessage().contains("camel_retrieval_source 'orders'"), e.getMessage());
    }

    @Test
    void retrieversWithoutContentRetrieverExtensionFailTheBuild() {
        AugmentorConfig augmentor = new AugmentorConfig() {
            @Override
            public Optional<String> embeddingStoreName() {
                return Optional.empty();
            }

            @Override
            public Optional<List<String>> retrievers() {
                return Optional.of(List.of("orders"));
            }

            @Override
            public Optional<String> embeddingModelName() {
                return Optional.empty();
            }

            @Override
            public boolean defaultAugmentor() {
                return false;
            }
        };
        RagBridgeConfig config = new RagBridgeConfig() {
            @Override
            public Map<String, AugmentorConfig> augmentors() {
                return Map.of("a", augmentor);
            }

            @Override
            public boolean allowUnfilteredRetrievers() {
                return false;
            }
        };

        ConfigurationException e = assertThrows(ConfigurationException.class,
                () -> new Langchain4jEmbeddingstoreRagProcessor().validateAugmentorConfig(config, List.of()));
        assertTrue(e.getMessage().contains("camel-quarkus-langchain4j-content-retriever extension is not present"),
                e.getMessage());
    }
}
