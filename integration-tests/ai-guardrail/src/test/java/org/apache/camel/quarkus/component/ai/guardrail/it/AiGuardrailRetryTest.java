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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ValidatableResponse;
import org.apache.camel.quarkus.test.wiremock.MockServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;

import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.REPROMPT_TEXT;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.RETRY_AGENT;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.RETRY_AGENT_MAX_2;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * An output guardrail route ({@code retry} tag) sends the answer back to the model with {@code retry} or
 * {@code reprompt}, through a {@code langchain4j-agent} route. The Ollama answers are scripted by the WireMock stubs of
 * {@code mappings/ai-guardrail-retry}, loaded by {@link OllamaTestResource}: the questions and answers must match them.
 */
@QuarkusTest
@DisabledIfEnvironmentVariable(named = OllamaTestResource.OLLAMA_ENV_URL, matches = ".+", disabledReason = "Scripted stubs only")
class AiGuardrailRetryTest {

    /** First answer needs a reprompt, the second passes. */
    static final String REPROMPT_QUESTION = "Reprompt scenario: say something.";
    /** First answer needs a retry, the second passes. */
    static final String RETRY_QUESTION = "Retry scenario: say something.";
    /** Every answer needs a retry. */
    static final String LIMIT_QUESTION = "Retry limit scenario: say something.";

    @MockServer
    WireMockServer server;

    @BeforeEach
    void resetScenarios() {
        server.resetScenarios();
    }

    @Test
    void repromptCallsTheModelAgainWithTheRepromptText() {
        chat(RETRY_AGENT, REPROMPT_QUESTION).statusCode(200).body(equalTo("Second answer, after the reprompt."));

        // 2 model calls, the 2nd one with the reprompt text as a user message
        assertEquals(List.of(List.of(REPROMPT_QUESTION), List.of(REPROMPT_QUESTION, REPROMPT_TEXT)),
                userMessagesOfModelCalls(REPROMPT_QUESTION));
    }

    @Test
    void retryCallsTheModelAgainWithTheSameMessages() {
        chat(RETRY_AGENT, RETRY_QUESTION).statusCode(200).body(equalTo("Second answer, after the retry."));

        // 2 model calls, the 2nd one with no extra user message
        assertEquals(List.of(List.of(RETRY_QUESTION), List.of(RETRY_QUESTION)), userMessagesOfModelCalls(RETRY_QUESTION));
    }

    @Test
    void guardrailMaxRetriesLimitsTheModelCalls() {
        chat(RETRY_AGENT_MAX_2, LIMIT_QUESTION).statusCode(500).body(startsWith("OutputGuardrailException"));

        // guardrailMaxRetries=2 counts the first check: exactly 2 model calls
        assertEquals(2, userMessagesOfModelCalls(LIMIT_QUESTION).size());
    }

    private static ValidatableResponse chat(String route, String question) {
        return RestAssured.given()
                .contentType(ContentType.TEXT)
                .body(question)
                .post("/ai-guardrail/agent/{route}", route)
                .then();
    }

    /** The user messages of each Ollama call for the question, in call order. */
    private List<List<String>> userMessagesOfModelCalls(String question) {
        // WireMock returns the newest first
        List<ServeEvent> events = new ArrayList<>(server.getAllServeEvents());
        Collections.reverse(events);
        return events.stream()
                .map(ServeEvent::getRequest)
                .map(request -> JsonPath.from(request.getBodyAsString())
                        .<String> getList("messages.findAll { it.role == 'user' }.content"))
                .filter(messages -> messages.contains(question))
                .toList();
    }
}
