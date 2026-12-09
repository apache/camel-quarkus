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
import java.util.logging.Level;
import java.util.logging.LogRecord;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.AugmentationRequest;
import dev.langchain4j.rag.AugmentationResult;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.rag.query.Metadata;
import dev.langchain4j.store.embedding.EmbeddingStore;
import io.quarkiverse.langchain4j.EmbeddingStoreName;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * With Easy RAG present, configured augmentors are produced next to the default augmentor of Easy RAG, and a
 * retrieval filter warns that the default augmentor is not filtered.
 */
class RagAugmentorEasyRagTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setForcedDependencies(List.of(EasyRag.DEPENDENCY))
            .overrideConfigKey("quarkus.langchain4j.easy-rag.path", "target")
            .overrideConfigKey("quarkus.langchain4j.easy-rag.ingestion-strategy", "OFF")
            .overrideConfigKey("quarkus.camel.langchain4j.rag.augmentors.products.embedding-store-name", "products")
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(EasyRag.class, FakeEmbeddingModel.class, ProductsStoreProducer.class,
                            NoFilterSupplier.class))
            .setLogRecordPredicate(r -> r.getLevel().equals(Level.WARNING)
                    && r.getMessage().contains("RagRetrievalFilterSupplier"))
            .assertLogRecords(records -> {
                assertEquals(1, records.size(), "a single filter warning is expected");
                LogRecord record = records.get(0);
                assertTrue(record.getMessage().contains("are NOT filtered"), record.getMessage());
                assertTrue(List.of(record.getParameters()).contains("Easy RAG provides the default RetrievalAugmentor"),
                        List.of(record.getParameters()).toString());
            });

    @Inject
    Instance<RetrievalAugmentor> defaultAugmentor;

    @Inject
    @Named("products")
    Instance<RetrievalAugmentor> productsAugmentor;

    @Inject
    @EmbeddingStoreName("products")
    EmbeddingStore<TextSegment> productsStore;

    @Inject
    EmbeddingModel model;

    @Test
    void easyRagKeepsTheDefault() {
        assertTrue(defaultAugmentor.isResolvable(), "the unqualified RetrievalAugmentor lookup must resolve");
        // Easy RAG is added per test, so it is not on the test compile classpath
        assertEquals("io.quarkiverse.langchain4j.easyrag.runtime.EasyRetrievalAugmentor",
                ClientProxy.unwrap(defaultAugmentor.get()).getClass().getName());
    }

    @Test
    void configuredAugmentorIsProduced() {
        assertTrue(productsAugmentor.isResolvable(), "the configured augmentor must be produced");

        String text = "The warranty period is twenty four months.";
        productsStore.add(model.embed(text).content(), TextSegment.from(text));

        UserMessage question = UserMessage.from(text);
        AugmentationResult result = productsAugmentor.get()
                .augment(new AugmentationRequest(question, Metadata.from(question, "test", List.of())));
        assertEquals(1, result.contents().size(), "the augmentor must retrieve from the configured store");
        assertEquals(text, result.contents().get(0).textSegment().text());

        AugmentationResult easyRagResult = defaultAugmentor.get()
                .augment(new AugmentationRequest(question, Metadata.from(question, "test", List.of())));
        assertTrue(easyRagResult.contents().isEmpty(), "Easy RAG must not read from the configured store");
    }
}
