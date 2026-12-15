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
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.inject.literal.NamedLiteral;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.Retriever;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.RetrieverSpec;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A {@code @Retriever} method on a {@code @Dependent} declaring bean runs once, on an instance created for that call
 * and destroyed afterwards, as a {@code @Dependent} bean must be.
 */
class RetrieverDependentDeclaringBeanTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Retrievers.class));

    @Test
    void methodRunsOnceAndTheDependentBeanIsDestroyed() {
        Assertions.assertEquals(1, Retrievers.invoked.get(), "the @Retriever method must run exactly once");
        Assertions.assertEquals(1, Retrievers.created.get(), "the declaring bean must be created for that one call");
        Assertions.assertEquals(1, Retrievers.destroyed.get(),
                "the @Dependent declaring bean must be destroyed after the call");
        Assertions.assertNotNull(Arc.container().instance(ContentRetriever.class, NamedLiteral.of("dependent")).get(),
                "the retriever declared by the @Retriever method must be created");
    }

    /** No scope annotation: {@code @Dependent}, the scope whose instances the invoker must destroy. */
    public static class Retrievers {

        static final AtomicInteger invoked = new AtomicInteger();
        static final AtomicInteger created = new AtomicInteger();
        static final AtomicInteger destroyed = new AtomicInteger();

        @PostConstruct
        void created() {
            created.incrementAndGet();
        }

        @PreDestroy
        void destroyed() {
            destroyed.incrementAndGet();
        }

        @Retriever("dependent")
        RetrieverSpec dependent() {
            invoked.incrementAndGet();
            return RetrieverSpec.endpoint("direct:dependent");
        }
    }
}
