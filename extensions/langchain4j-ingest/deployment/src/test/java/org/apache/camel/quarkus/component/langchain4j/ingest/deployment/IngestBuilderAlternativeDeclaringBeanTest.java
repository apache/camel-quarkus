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
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import org.apache.camel.CamelContext;
import org.apache.camel.quarkus.component.langchain4j.ingest.Ingest;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestPipeline;
import org.apache.camel.quarkus.component.langchain4j.ingest.Source;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * An enabled alternative subclass of the declaring class, as a test {@code @Mock} is, wins the {@code @Default}
 * lookup: the {@code @Ingest} method runs on it, so its override applies.
 */
class IngestBuilderAlternativeDeclaringBeanTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Pipelines.class, AlternativePipelines.class,
                    TestEmbeddingBeans.class));

    @Inject
    CamelContext context;

    @Test
    void methodRunsOnTheAlternative() {
        Assertions.assertEquals(1, AlternativePipelines.invoked.get(), "the alternative's override must run");
        Assertions.assertEquals(0, Pipelines.invoked.get(), "the declaring class's method must not run");
        Assertions.assertNotNull(context.getRoute("langchain4j-ingest-alternative-docs"),
                "the pipeline declared by the @Ingest method must start");
    }

    @ApplicationScoped
    public static class Pipelines {

        static final AtomicInteger invoked = new AtomicInteger();

        @Ingest("alternative-docs")
        IngestPipeline docs() {
            invoked.incrementAndGet();
            return IngestPipeline.from(Source.file("target/alternative-docs"))
                    .embeddingStore("store")
                    .embeddingModel("model");
        }
    }

    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class AlternativePipelines extends Pipelines {

        static final AtomicInteger invoked = new AtomicInteger();

        @Override
        IngestPipeline docs() {
            invoked.incrementAndGet();
            return IngestPipeline.from(Source.file("target/alternative-docs"))
                    .embeddingStore("store")
                    .embeddingModel("model");
        }
    }
}
