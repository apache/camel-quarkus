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
package org.apache.camel.quarkus.component.langchain4j.embeddingstore.deployment;

import java.util.Arrays;

import dev.langchain4j.rag.query.Query;
import dev.langchain4j.store.embedding.filter.Filter;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.RagRetrievalFilterSupplier;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A store filter cannot constrain a Camel route, so an augmentor that references Camel retrievers retrieves them
 * unfiltered. The filter is an access control, so the build fails rather than let the isolation silently stop at the
 * store; {@code RagFilterAndCamelRetrieversOptInTest} covers the explicit opt-in.
 */
class RagFilterAndCamelRetrieversTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(TenantFilterSupplier.class))
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.orders.uri", "direct:orders")
            .overrideConfigKey("quarkus.camel.langchain4j.rag.augmentors.camel.retrievers", "orders")
            .assertException(t -> assertFailure(t, "filters embedding-store retrieval only", "[camel]",
                    "allow-unfiltered-retrievers=true"));

    @Test
    void buildMustFail() {
        Assertions.fail("The build was expected to fail");
    }

    /** Asserts that some cause in the chain carries a message containing every fragment. */
    private static void assertFailure(Throwable throwable, String... fragments) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && Arrays.stream(fragments).allMatch(message::contains)) {
                return;
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        throw new AssertionError(
                "No cause message contains all of " + Arrays.toString(fragments) + "; got: " + throwable, throwable);
    }

    @ApplicationScoped
    public static class TenantFilterSupplier implements RagRetrievalFilterSupplier {

        @Override
        public Filter filter(Query query, String augmentorName, String embeddingStoreName) {
            return null;
        }
    }
}
