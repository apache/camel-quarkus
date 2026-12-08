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
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.apache.camel.CamelContext;
import org.apache.camel.quarkus.component.langchain4j.ingest.Ingest;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestPipeline;
import org.apache.camel.quarkus.component.langchain4j.ingest.Source;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * An {@code @Ingest} method on an abstract class runs on its only concrete bean subclass, as it did with the
 * reflective call.
 */
class IngestBuilderAbstractDeclaringClassTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(BasePipelines.class, Pipelines.class, TestEmbeddingBeans.class));

    @Inject
    CamelContext context;

    @Test
    void methodRunsOnTheConcreteSubclass() {
        Assertions.assertEquals(1, BasePipelines.invoked.get(), "the @Ingest method must run exactly once");
        Assertions.assertNotNull(context.getRoute("langchain4j-ingest-abstract-docs"),
                "the pipeline declared by the @Ingest method must start");
    }

    public abstract static class BasePipelines {

        static final AtomicInteger invoked = new AtomicInteger();

        @Ingest("abstract-docs")
        IngestPipeline docs() {
            invoked.incrementAndGet();
            return IngestPipeline.from(Source.file("target/abstract-docs"))
                    .embeddingStore("store")
                    .embeddingModel("model");
        }
    }

    @ApplicationScoped
    public static class Pipelines extends BasePipelines {
    }
}
