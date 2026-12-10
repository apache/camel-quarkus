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
package org.apache.camel.quarkus.component.langchain4j.ragbridge.it;

import dev.langchain4j.invocation.InvocationParameters;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.RestAssured;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A retriever declared in configuration without {@code on-error} uses the default {@code fail}: a broken route fails
 * the AI service call instead of degrading the answer. The strict-policy test builds its retriever by hand, so this is
 * the only test that pins the configuration default.
 */
@QuarkusTest
@TestProfile(ConfiguredRetrieverFailureProfile.class)
class ConfiguredRetrieverFailureTest {

    @Inject
    ConfiguredRetrieverAiService aiService;

    @Test
    void configuredRetrieverFailsByDefault() {
        RestAssured.given()
                .queryParam("customerId", "c-42")
                .body("Is it late?")
                .post("/content-retriever/configured-chat")
                .then()
                .statusCode(500);
    }

    @Test
    void failureNamesTheRetrieverAndTheRouteCause() {
        InvocationParameters parameters = new InvocationParameters();
        parameters.put("customerId", "c-42");

        // REST would answer a bare 500; the thrown exception says which source failed and why
        Throwable thrown = assertThrows(Throwable.class, () -> aiService.chat("Is it late?", parameters));
        assertFailureMentions(thrown, "Content source 'broken-config' failed", "carrier down");
    }

    /** Asserts that the message of some cause in the chain contains each fragment. */
    private static void assertFailureMentions(Throwable throwable, String... fragments) {
        StringBuilder messages = new StringBuilder();
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            messages.append(cause.getMessage()).append('\n');
            if (cause.getCause() == cause) {
                break;
            }
        }
        for (String fragment : fragments) {
            assertTrue(messages.toString().contains(fragment),
                    "No cause message contains '" + fragment + "'; got: " + messages);
        }
    }
}
