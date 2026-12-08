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
package org.apache.camel.quarkus.component.langchain4j.ingest.deployment;

import java.util.concurrent.atomic.AtomicInteger;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Inject;
import org.apache.camel.CamelContext;
import org.apache.camel.quarkus.component.langchain4j.ingest.Ingest;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestPipeline;
import org.apache.camel.quarkus.component.langchain4j.ingest.Source;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * An {@code @Ingest} method on a {@code @Dependent} declaring bean runs once, on an instance
 * created for that call and destroyed afterwards, as a {@code @Dependent} bean must be.
 */
class IngestBuilderDependentBeanTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Pipelines.class, TestEmbeddingBeans.class));

    @Inject
    CamelContext context;

    @Test
    void methodRunsOnceAndTheDependentBeanIsDestroyed() {
        Assertions.assertEquals(1, Pipelines.invoked.get(), "the @Ingest method must run exactly once");
        Assertions.assertEquals(1, Pipelines.created.get(), "the declaring bean must be created for that one call");
        Assertions.assertEquals(1, Pipelines.destroyed.get(),
                "the @Dependent declaring bean must be destroyed after the call");
        Assertions.assertNotNull(context.getRoute("langchain4j-ingest-dependent-docs"),
                "the pipeline declared by the @Ingest method must start");
    }

    /** No scope annotation: {@code @Dependent}, the scope whose instances the invoker must destroy. */
    public static class Pipelines {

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

        @Ingest("dependent-docs")
        IngestPipeline docs() {
            invoked.incrementAndGet();
            return IngestPipeline.from(Source.file("target/dependent-docs"))
                    .embeddingStore("store")
                    .embeddingModel("model");
        }
    }
}
