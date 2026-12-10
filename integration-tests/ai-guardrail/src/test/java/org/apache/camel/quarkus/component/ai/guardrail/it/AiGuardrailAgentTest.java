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
import org.junit.jupiter.api.Test;

import static org.apache.camel.quarkus.component.ai.guardrail.it.AiGuardrailRoutes.SUPPORT_AGENT;
import static org.hamcrest.Matchers.is;

/**
 * A {@code langchain4j-agent} route with {@code guardrailTags=support} (echo model). In native, the route only starts
 * if {@code AiGuardrailRegistry} can be loaded by name.
 */
@QuarkusTest
class AiGuardrailAgentTest {

    @Test
    void agentRouteRunsTheGuardrailRoutesOfItsTag() {
        RestAssured.given()
                .contentType(ContentType.TEXT)
                .body("the secret is 42")
                .post("/ai-guardrail/agent/{route}", SUPPORT_AGENT)
                .then()
                .statusCode(200)
                .body(is("Echo: the [redacted] is 42"));
    }
}
