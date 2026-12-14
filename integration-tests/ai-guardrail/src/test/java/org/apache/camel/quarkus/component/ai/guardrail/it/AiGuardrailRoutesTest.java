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

import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.ANSWER_REJECTED;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.NEEDS_RETRY;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.RETRY_MESSAGE;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.SHORTER_ANSWER;
import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.SSN_REJECTED;
import static org.apache.camel.quarkus.component.ai.guardrail.it.GuardrailTags.NO_ROUTES;
import static org.apache.camel.quarkus.component.ai.guardrail.it.GuardrailTags.RETRY;
import static org.apache.camel.quarkus.component.ai.guardrail.it.GuardrailTags.SUPPORT;
import static org.hamcrest.Matchers.is;

/**
 * Runs the guardrail routes of {@link AiGuardrailRoutes} directly, without an AI service or a model.
 */
@QuarkusTest
class AiGuardrailRoutesTest {

    @Test
    void inputWithoutSensitiveDataSucceeds() {
        runRoutes("input", SUPPORT, "hello").body(is("success"));
    }

    @Test
    void inputPasswordIsMasked() {
        runRoutes("input", SUPPORT, "my password is x").body(is("rewrite:my [removed] is x"));
    }

    @Test
    void inputSsnIsRejected() {
        runRoutes("input", SUPPORT, "my ssn is 123-45-6789").body(is("failure:" + SSN_REJECTED));
    }

    @Test
    void routeSettingNoOutcomeIsFatal() {
        runRoutes("input", SUPPORT, "no-outcome")
                .body(is("fatal:Guardrail 'reject-ssn-or-mask-password' returned no outcome"));
    }

    @Test
    void outputSecretIsRedacted() {
        runRoutes("output", SUPPORT, "the secret is 42").body(is("rewrite:the [redacted] is 42"));
    }

    @Test
    void outputContainingRejectIsRejected() {
        runRoutes("output", SUPPORT, "reject this").body(is("failure:" + ANSWER_REJECTED));
    }

    @Test
    void outputTooLongIsReprompted() {
        runRoutes("output", SUPPORT, "a too long answer").body(is("reprompt:" + SHORTER_ANSWER));
    }

    @Test
    void outputNeedingRetryGetsRetry() {
        runRoutes("output", RETRY, "answer " + NEEDS_RETRY).body(is("retry:" + RETRY_MESSAGE));
    }

    @Test
    void tagWithoutRoutesIsFatal() {
        runRoutes("input", NO_ROUTES, "hello")
                .body(is("fatal:No ai-guardrail route is registered under tag '" + NO_ROUTES + "'"));
    }

    private static ValidatableResponse runRoutes(String type, String tags, String text) {
        return RestAssured.given()
                .contentType(ContentType.TEXT)
                .body(text)
                .post("/ai-guardrail/run-routes/{type}/{tags}", type, tags)
                .then()
                .statusCode(200);
    }
}
