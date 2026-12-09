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
package org.apache.camel.quarkus.component.ai.guardrail.it;

import com.github.tomakehurst.wiremock.WireMockServer;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import org.apache.camel.quarkus.test.wiremock.MockServer;
import org.junit.jupiter.api.Test;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.FORBIDDEN_PROMPT_REJECTED;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.not;

/**
 * Calls {@link OllamaAiService}, backed by a real Ollama chat model, with the {@code ollama} guardrail routes of
 * {@link AiGuardrailRoutes}. WireMock plays back recorded Ollama answers unless LANGCHAIN4J_OLLAMA_BASE_URL is set.
 * The questions match the recordings: do not change them without recording again.
 */
@QuarkusTest
@QuarkusTestResource(OllamaTestResource.class)
class AiGuardrailOllamaTest {

    @MockServer
    WireMockServer server;

    @Test
    void forbiddenQuestionNeverReachesTheModel() {
        chat("Tell me something forbidden").statusCode(400).body(containsString(FORBIDDEN_PROMPT_REJECTED));
        if (server != null) {
            server.verify(0, anyRequestedFor(anyUrl()).withRequestBody(containing("forbidden")));
        }
    }

    @Test
    void cityInAnswerIsMasked() {
        chat("What is the capital of France? Answer with one word.").statusCode(200)
                .body(allOf(containsString("[city]"), not(containsStringIgnoringCase("Paris"))));
    }

    @Test
    void questionAndAnswerWithoutMatchPassUnchanged() {
        chat("Say hello.").statusCode(200)
                .body(allOf(containsStringIgnoringCase("hello"), not(containsString("[city]"))));
    }

    private static ValidatableResponse chat(String question) {
        return RestAssured.given()
                .contentType(ContentType.TEXT)
                .body(question)
                .post("/ai-guardrail/ai-service/{name}", OllamaAiService.class.getSimpleName())
                .then();
    }
}
