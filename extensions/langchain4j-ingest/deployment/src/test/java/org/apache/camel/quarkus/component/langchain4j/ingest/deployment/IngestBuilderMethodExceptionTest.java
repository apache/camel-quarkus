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

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.quarkus.component.langchain4j.ingest.Ingest;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestPipeline;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * An exception thrown by the {@code @Ingest} method is reported as a failed invocation naming the
 * method and the pipeline, with that exception as the cause.
 */
class IngestBuilderMethodExceptionTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Pipelines.class, TestEmbeddingBeans.class))
            .assertException(t -> {
                IllegalStateException failed = null;
                for (Throwable cause = t; cause != null && failed == null; cause = cause.getCause()) {
                    if (cause instanceof IllegalStateException e && e.getMessage() != null
                            && e.getMessage().startsWith("Failed to invoke")) {
                        failed = e;
                    }
                }
                Assertions.assertNotNull(failed, "no failed invocation in " + t);
                Assertions.assertTrue(failed.getMessage().contains("Pipelines#docs for pipeline 'failing-docs'"),
                        failed.getMessage());
                Assertions.assertInstanceOf(UnsupportedOperationException.class, failed.getCause(),
                        "the exception the method threw must be the cause");
                Assertions.assertEquals("method failed", failed.getCause().getMessage());
            });

    @Test
    void startMustFail() {
        Assertions.fail("The application start was expected to fail");
    }

    @ApplicationScoped
    public static class Pipelines {

        @Ingest("failing-docs")
        IngestPipeline docs() {
            throw new UnsupportedOperationException("method failed");
        }
    }
}
