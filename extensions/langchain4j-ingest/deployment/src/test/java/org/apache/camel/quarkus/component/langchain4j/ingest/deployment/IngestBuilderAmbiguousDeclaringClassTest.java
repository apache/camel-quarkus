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

import java.util.ArrayList;
import java.util.List;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.quarkus.component.langchain4j.ingest.Ingest;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestPipeline;
import org.apache.camel.quarkus.component.langchain4j.ingest.Source;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Methods declared on a superclass that also has a bean subclass make the {@code @Default} lookup ambiguous, so they
 * fail the build instead of the startup, with one error for the class however many methods it declares.
 */
class IngestBuilderAmbiguousDeclaringClassTest {

    static class BasePipelines {
        @Ingest("kb")
        IngestPipeline kb() {
            return IngestPipeline.from(Source.file("target/kb"));
        }

        @Ingest("kb-archive")
        IngestPipeline kbArchive() {
            return IngestPipeline.from(Source.file("target/kb-archive"));
        }
    }

    @ApplicationScoped
    static class SubPipelines extends BasePipelines {
    }

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(BasePipelines.class, SubPipelines.class))
            .assertException(t -> {
                ValidationTestSupport.assertFailure(t, "@Ingest method of " + BasePipelines.class.getName(),
                        "exactly one @Default", "2 resolve");
                List<Throwable> errors = new ArrayList<>();
                collect(t, errors);
                long count = errors.stream()
                        .filter(e -> e.getMessage() != null && e.getMessage().startsWith("@Ingest method of"))
                        .count();
                Assertions.assertEquals(1, count, "one error for the declaring class, not one per method: " + t);
            });

    private static void collect(Throwable t, List<Throwable> errors) {
        if (t == null || errors.contains(t)) {
            return;
        }
        errors.add(t);
        collect(t.getCause(), errors);
        for (Throwable suppressed : t.getSuppressed()) {
            collect(suppressed, errors);
        }
    }

    @Test
    void buildMustFail() {
        Assertions.fail("The build was expected to fail");
    }
}
