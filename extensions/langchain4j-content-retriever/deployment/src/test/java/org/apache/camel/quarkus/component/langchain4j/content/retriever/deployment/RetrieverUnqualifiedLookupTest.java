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
package org.apache.camel.quarkus.component.langchain4j.content.retriever.deployment;

import dev.langchain4j.rag.content.retriever.ContentRetriever;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.inject.literal.NamedLiteral;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The {@code @CamelRetrieverName} qualifier suppresses the implicit {@code @Default}, so several retrievers never make
 * an unqualified {@code ContentRetriever} lookup ambiguous: each is reachable by name only.
 */
class RetrieverUnqualifiedLookupTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withEmptyApplication()
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.orders.uri", "direct:orders")
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.kb.uri", "direct:kb");

    @Test
    void retrieversAreNamedOnlyBeans() {
        Assertions.assertNull(Arc.container().instance(ContentRetriever.class).get(),
                "retriever beans must not serve the unqualified ContentRetriever lookup");
        Assertions.assertNotNull(Arc.container().instance(ContentRetriever.class, NamedLiteral.of("orders")).get());
        Assertions.assertNotNull(Arc.container().instance(ContentRetriever.class, NamedLiteral.of("kb")).get());
    }
}
