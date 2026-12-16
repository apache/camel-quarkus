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

import java.util.concurrent.atomic.AtomicInteger;

import dev.langchain4j.rag.content.retriever.ContentRetriever;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.literal.NamedLiteral;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.Retriever;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.RetrieverSpec;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * An enabled alternative subclass of the declaring class, as a test {@code @Mock} is, wins the {@code @Default}
 * lookup: the {@code @Retriever} method runs on it, so its override applies.
 */
class RetrieverAlternativeDeclaringBeanTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Retrievers.class, AlternativeRetrievers.class));

    @Test
    void methodRunsOnTheAlternative() {
        Assertions.assertEquals(1, AlternativeRetrievers.invoked.get(), "the alternative's override must run");
        Assertions.assertEquals(0, Retrievers.invoked.get(), "the declaring class's method must not run");
        Assertions.assertNotNull(Arc.container().instance(ContentRetriever.class, NamedLiteral.of("kb")).get(),
                "the retriever declared by the @Retriever method must be created");
    }

    @ApplicationScoped
    public static class Retrievers {

        static final AtomicInteger invoked = new AtomicInteger();

        @Retriever("kb")
        RetrieverSpec kb() {
            invoked.incrementAndGet();
            return RetrieverSpec.endpoint("direct:kb");
        }
    }

    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class AlternativeRetrievers extends Retrievers {

        static final AtomicInteger invoked = new AtomicInteger();

        @Override
        RetrieverSpec kb() {
            invoked.incrementAndGet();
            return RetrieverSpec.endpoint("direct:kb");
        }
    }
}
