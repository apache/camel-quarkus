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

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * With Easy RAG present, no augmentor is auto-detected even when a {@code Supplier<RetrievalAugmentor>} bean makes
 * Easy RAG skip its own augmentor.
 */
class RagAugmentorEasyRagSupplierBeanNoConfigTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setForcedDependencies(List.of(EasyRag.DEPENDENCY))
            .overrideConfigKey("quarkus.langchain4j.easy-rag.path", "target")
            .overrideConfigKey("quarkus.langchain4j.easy-rag.ingestion-strategy", "OFF")
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(EasyRag.class, FakeEmbeddingModel.class, RetrievalAugmentorSupplierBean.class,
                            DefaultStoreProducer.class));

    @Inject
    Instance<EmbeddingStore<TextSegment>> defaultStore;

    @Inject
    Instance<RetrievalAugmentor> defaultAugmentor;

    @Test
    void noAugmentorIsAutoDetected() {
        assertTrue(defaultStore.isResolvable(), "the default EmbeddingStore must resolve");
        assertTrue(defaultAugmentor.isUnsatisfied(), "no RetrievalAugmentor must be produced");
    }

    @ApplicationScoped
    public static class DefaultStoreProducer {
        @Produces
        @ApplicationScoped
        EmbeddingStore<TextSegment> defaultStore() {
            return new InMemoryEmbeddingStore<>();
        }
    }
}
