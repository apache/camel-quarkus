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

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.PostConstruct;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.Retriever;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.RetrieverSpec;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A {@code @Dependent} declaring bean is created by the lookup, before the {@code @Retriever} method is called: a
 * failure to create it propagates as is, not as a failed invocation of the method.
 */
class RetrieverDeclaringBeanCreationFailureTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Retrievers.class))
            .assertException(t -> {
                for (Throwable cause = t; cause != null; cause = cause.getCause()) {
                    Assertions.assertFalse(cause.getMessage() != null && cause.getMessage().startsWith("Failed to invoke"),
                            "a failure to create the declaring bean must not be reported as a failed invocation: " + t);
                }
                ValidationTestSupport.assertFailure(t, "bean creation failed");
            });

    @Test
    void startMustFail() {
        Assertions.fail("The application start was expected to fail");
    }

    /** No scope annotation: {@code @Dependent}, created by the lookup rather than during the call. */
    public static class Retrievers {

        @PostConstruct
        void init() {
            throw new UnsupportedOperationException("bean creation failed");
        }

        @Retriever("kb")
        RetrieverSpec kb() {
            return RetrieverSpec.endpoint("direct:kb");
        }
    }
}
