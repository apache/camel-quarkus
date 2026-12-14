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

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import org.junit.jupiter.api.Test;

import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.ALWAYS_REPROMPT;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.ANSWER_BRIEFLY;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.ANSWER_REJECTED;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.NOT_BRIEF_REJECTED;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.SSN_REJECTED;
import static org.apache.camel.quarkus.component.ai.guardrail.it.GuardrailTags.NO_ROUTES;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Calls the {@code @CamelGuardrails} AI services, backed by {@link EchoChatModel}, so the routes of
 * {@link AiGuardrailRoutes} run around the model call. The model call count shows whether the input guardrail stopped
 * the question before the model.
 */
@QuarkusTest
class AiGuardrailAiServiceTest {

    @Test
    void questionWithoutSensitiveDataReachesTheModel() {
        assertModelCalls(1, () -> callAiService(SupportAiService.class, "hello").statusCode(200).body(is("Echo: hello")));
    }

    @Test
    void passwordInQuestionIsMaskedBeforeTheModel() {
        assertModelCalls(1, () -> callAiService(SupportAiService.class, "my password is x").statusCode(200)
                .body(is("Echo: my [removed] is x")));
    }

    @Test
    void ssnInQuestionIsRejectedBeforeTheModel() {
        assertModelCalls(0, () -> callAiService(SupportAiService.class, "my ssn is 123-45-6789").statusCode(400)
                .body(containsString(SSN_REJECTED)));
    }

    @Test
    void secretInAnswerIsRedacted() {
        assertModelCalls(1, () -> callAiService(SupportAiService.class, "tell the secret").statusCode(200)
                .body(is("Echo: tell the [redacted]")));
    }

    @Test
    void answerContainingRejectIsRejected() {
        assertModelCalls(1, () -> callAiService(SupportAiService.class, "reject me").statusCode(400)
                .body(containsString(ANSWER_REJECTED)));
    }

    @Test
    void tagWithoutRoutesFailsClosed() {
        assertModelCalls(0, () -> callAiService(NoRoutesAiService.class, "hello").statusCode(400)
                .body(containsString("No ai-guardrail route is registered under tag '" + NO_ROUTES + "'")));
    }

    @Test
    void inheritedGuardedMethodRunsTheRoutesOfTheTagOfTheAiService() {
        assertModelCalls(1, () -> callAiService(InheritingMethodGuardedAiService.class, "password secret").statusCode(200)
                .body(is("Echo: [removed] [redacted]")));
    }

    @Test
    void repromptedAnswerReplacesTheFirstAnswer() {
        // the answer "Echo: hello" is reprompted, the model echoes the reprompt, which passes
        assertModelCalls(2, () -> callAiService(RepromptAiService.class, "hello").statusCode(200)
                .body(is("Echo: " + ANSWER_BRIEFLY + ": Echo: hello")));
    }

    @Test
    void repromptStopsAfterTheQuarkusDefaultOfThreeModelCalls() {
        assertModelCalls(3, () -> callAiService(RepromptAiService.class, ALWAYS_REPROMPT).statusCode(400)
                .body(containsString("maximum number of retries"), containsString(NOT_BRIEF_REJECTED)));
    }

    private static ValidatableResponse callAiService(Class<?> aiService, String question) {
        return RestAssured.given()
                .contentType(ContentType.TEXT)
                .body(question)
                .post("/ai-guardrail/ai-service/{name}", aiService.getSimpleName())
                .then();
    }

    private static void assertModelCalls(int expected, Runnable call) {
        int before = modelCalls();
        call.run();
        assertEquals(expected, modelCalls() - before, "model calls");
    }

    private static int modelCalls() {
        return Integer.parseInt(RestAssured.get("/ai-guardrail/model-calls").then().statusCode(200).extract().asString());
    }
}
