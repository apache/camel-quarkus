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
package org.apache.camel.quarkus.component.langchain4j.embeddingstore;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

// BUILD_AND_RUN_TIME_FIXED: augmentor bean definitions are baked in at build time and cannot change at runtime
@ConfigRoot(phase = ConfigPhase.BUILD_AND_RUN_TIME_FIXED)
@ConfigMapping(prefix = "quarkus.camel.langchain4j.rag")
public interface RagBridgeConfig {

    /**
     * Named RetrievalAugmentor beans, each backed by a specific EmbeddingStore.
     * The map key becomes the CDI bean name ({@code @Named("key")}).
     *
     * Example:
     *
     * <pre>
     * quarkus.camel.langchain4j.rag.augmentors.products.embedding-store-name=products
     * quarkus.camel.langchain4j.rag.augmentors.support.embedding-store-name=support-docs
     * </pre>
     */
    Map<String, AugmentorConfig> augmentors();

    /**
     * Allows a `RagRetrievalFilterSupplier` and an augmentor that references Camel retrievers to coexist. The filter
     * can only constrain the embedding store: a store `Filter` cannot constrain a Camel route, so the content those
     * retrievers return reaches the prompt unfiltered. The build fails by default rather than let an access control
     * quietly stop applying to part of the answer.
     *
     * @asciidoclet
     */
    @WithName("allow-unfiltered-retrievers")
    @WithDefault("false")
    boolean allowUnfilteredRetrievers();

    interface AugmentorConfig {

        /**
         * CDI bean name of the `EmbeddingStore` to use.
         * Matches beans annotated with `@Named("name")` or `@EmbeddingStoreName("name")`.
         * Optional when the augmentor references at least one Camel retriever.
         *
         * @asciidoclet
         */
        Optional<String> embeddingStoreName();

        /**
         * Camel retrievers this augmentor retrieves from, next to its embedding store, by the name they are declared
         * with in `quarkus.camel.langchain4j.retriever.<name>` or `@Retriever("<name>")`, comma separated. Requires
         * the `langchain4j-content-retriever` extension, which provides the named retriever beans; the build fails if
         * it is missing.
         *
         * @asciidoclet
         */
        Optional<List<String>> retrievers();

        /**
         * CDI bean name of the `EmbeddingModel` to use.
         * When not set, the default (unnamed) `EmbeddingModel` is used.
         *
         * @asciidoclet
         */
        Optional<String> embeddingModelName();

        /**
         * Marks this augmentor as the one `@RegisterAiService` AI services use when they
         * do not select an augmentor explicitly. Exactly one augmentor must be marked when more
         * than one is configured — otherwise the build fails, because an unmarked ambiguity
         * would silently disable RAG for every AI service in the application.
         *
         * @asciidoclet
         */
        @WithName("default")
        @WithDefault("false")
        boolean defaultAugmentor();
    }
}
