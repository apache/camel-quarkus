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

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Qualifier;
import org.apache.camel.quarkus.component.langchain4j.ingest.Ingest;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestPipeline;
import org.apache.camel.quarkus.component.langchain4j.ingest.Source;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The only {@code @Default} bean of the declaring class comes from a producer: the ArC invoker of an {@code @Ingest}
 * method needs a class bean, so the build fails.
 */
class IngestBuilderProducedDeclaringBeanTest {

    @Qualifier
    @Retention(RetentionPolicy.RUNTIME)
    @interface Custom {
    }

    @ApplicationScoped
    @Custom
    public static class Pipelines {
        @Ingest("produced-docs")
        IngestPipeline docs() {
            return IngestPipeline.from(Source.file("target/produced-docs"));
        }
    }

    @ApplicationScoped
    public static class PipelinesProducer {
        @Produces
        Pipelines pipelines() {
            return new Pipelines();
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Pipelines.class, PipelinesProducer.class, Custom.class))
            .assertException(t -> ValidationTestSupport.assertFailure(t, "must be declared on a class bean",
                    PipelinesProducer.class.getName()));

    @Test
    void buildMustFail() {
        Assertions.fail("The build was expected to fail");
    }
}
