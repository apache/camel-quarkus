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

import io.quarkus.test.QuarkusExtensionTest;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * With Easy RAG present, a configured augmentor marked default would compete with the default augmentor of Easy RAG,
 * so the build fails.
 */
class RagAugmentorEasyRagMarkedDefaultTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setForcedDependencies(List.of(EasyRag.DEPENDENCY))
            .overrideConfigKey("quarkus.langchain4j.easy-rag.path", "target")
            .overrideConfigKey("quarkus.langchain4j.easy-rag.ingestion-strategy", "OFF")
            .overrideConfigKey("quarkus.camel.langchain4j.rag.augmentors.products.embedding-store-name", "products")
            .overrideConfigKey("quarkus.camel.langchain4j.rag.augmentors.products.default", "true")
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(EasyRag.class, FakeEmbeddingModel.class, ProductsStoreProducer.class))
            .assertException(t -> {
                Throwable cause = t;
                while (cause != null) {
                    if (cause.getMessage() != null
                            && cause.getMessage().contains("Easy RAG provides the default RetrievalAugmentor")) {
                        return;
                    }
                    cause = cause.getCause();
                }
                fail("Unexpected build failure", t);
            });

    @Test
    void markedDefaultFailsTheBuild() {
        assertTrue(true);
    }
}
