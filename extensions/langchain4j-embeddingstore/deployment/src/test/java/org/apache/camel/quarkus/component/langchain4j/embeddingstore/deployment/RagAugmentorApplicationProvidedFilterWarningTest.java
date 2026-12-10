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

import dev.langchain4j.rag.AugmentationRequest;
import dev.langchain4j.rag.AugmentationResult;
import dev.langchain4j.rag.RetrievalAugmentor;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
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
 * With an application-provided RetrievalAugmentor, configured augmentors are produced next to it, and a retrieval
 * filter warns that the default augmentor is not filtered.
 */
class RagAugmentorApplicationProvidedFilterWarningTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .overrideConfigKey("quarkus.camel.langchain4j.rag.augmentors.products.embedding-store-name", "products")
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(FakeEmbeddingModel.class, ProductsStoreProducer.class, NoFilterSupplier.class,
                            ApplicationRetrievalAugmentor.class))
            .setLogRecordPredicate(r -> r.getLevel().equals(Level.WARNING)
                    && r.getMessage().contains("RagRetrievalFilterSupplier"))
            .assertLogRecords(records -> {
                assertEquals(1, records.size(), "a single filter warning is expected");
                LogRecord record = records.get(0);
                assertTrue(record.getMessage().contains("are NOT filtered"), record.getMessage());
                assertTrue(List.of(record.getParameters())
                        .contains("the application already provides a RetrievalAugmentor bean"),
                        List.of(record.getParameters()).toString());
            });

    @Inject
    Instance<RetrievalAugmentor> defaultAugmentor;

    @Inject
    @Named("products")
    Instance<RetrievalAugmentor> productsAugmentor;

    @Test
    void applicationAugmentorKeepsTheDefault() {
        assertTrue(defaultAugmentor.isResolvable(), "the unqualified RetrievalAugmentor lookup must resolve");
        assertEquals(ApplicationRetrievalAugmentor.class, ClientProxy.unwrap(defaultAugmentor.get()).getClass());
        assertTrue(productsAugmentor.isResolvable(), "the configured augmentor must be produced");
    }

    @ApplicationScoped
    public static class ApplicationRetrievalAugmentor implements RetrievalAugmentor {
        @Override
        public AugmentationResult augment(AugmentationRequest augmentationRequest) {
            throw new UnsupportedOperationException();
        }
    }
}
