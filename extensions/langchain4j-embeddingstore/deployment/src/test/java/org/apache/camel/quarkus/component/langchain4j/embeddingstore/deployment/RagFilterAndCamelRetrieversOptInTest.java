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

import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.rag.query.Query;
import dev.langchain4j.store.embedding.filter.Filter;
import io.quarkus.arc.Arc;
import io.quarkus.arc.Unremovable;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.RagRetrievalFilterSupplier;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * {@code allow-unfiltered-retrievers=true} accepts that the Camel retrievers an augmentor references are not filtered
 * by the store's {@link RagRetrievalFilterSupplier}, instead of failing the build. The holder bean's injection is the
 * point that keeps the produced augmentor bean, so the test sees it rather than an unused-bean removal.
 */
class RagFilterAndCamelRetrieversOptInTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(TenantFilterSupplier.class, AugmentorHolder.class))
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.orders.uri", "direct:orders")
            .overrideConfigKey("quarkus.camel.langchain4j.rag.augmentors.camel.retrievers", "orders")
            .overrideConfigKey("quarkus.camel.langchain4j.rag.allow-unfiltered-retrievers", "true");

    @Test
    void augmentorIsRegistered() {
        AugmentorHolder holder = Arc.container().instance(AugmentorHolder.class).get();
        Assertions.assertNotNull(holder);
        Assertions.assertTrue(holder.hasAugmentor(), "the configured augmentor must be a resolvable bean");
    }

    @ApplicationScoped
    public static class TenantFilterSupplier implements RagRetrievalFilterSupplier {

        @Override
        public Filter filter(Query query, String augmentorName, String embeddingStoreName) {
            return null;
        }
    }

    @ApplicationScoped
    @Unremovable
    public static class AugmentorHolder {

        @Inject
        @Named("camel")
        RetrievalAugmentor augmentor;

        boolean hasAugmentor() {
            return augmentor != null;
        }
    }
}
