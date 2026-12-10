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

import org.apache.camel.builder.RouteBuilder;

import static org.apache.camel.component.ai.guardrail.AiGuardrailConstants.MESSAGE;
import static org.apache.camel.component.ai.guardrail.AiGuardrailConstants.OUTCOME;
import static org.apache.camel.component.ai.guardrail.AiGuardrailConstants.OUTCOME_FAILURE;
import static org.apache.camel.component.ai.guardrail.AiGuardrailConstants.OUTCOME_REPROMPT;
import static org.apache.camel.component.ai.guardrail.AiGuardrailConstants.OUTCOME_REWRITE;
import static org.apache.camel.component.ai.guardrail.AiGuardrailConstants.OUTCOME_SUCCESS;
import static org.apache.camel.component.ai.guardrail.AiGuardrailConstants.REPROMPT;
import static org.apache.camel.quarkus.component.ai.guardrail.it.GuardrailTags.OLLAMA;
import static org.apache.camel.quarkus.component.ai.guardrail.it.GuardrailTags.SUPPORT;

/**
 * The guardrail routes. Each route decides on the text by setting the {@code OUTCOME} header (and {@code MESSAGE} for a
 * failure); a rewrite replaces the body.
 */
public class AiGuardrailRoutes extends RouteBuilder {

    static final String SSN_REJECTED = "SSN is not allowed";
    static final String ANSWER_REJECTED = "Answer rejected";
    static final String FORBIDDEN_PROMPT_REJECTED = "Forbidden prompt";
    static final String SHORTER_ANSWER = "Answer in one sentence";

    /** Direct route of the {@code langchain4j-agent} guarded by the {@code support} routes. */
    public static final String SUPPORT_AGENT = "support-agent";

    @Override
    public void configure() {
        // input: an SSN is rejected, a password is masked, "no-outcome" sets no outcome, anything else passes
        from("ai-guardrail:reject-ssn-or-mask-password?type=input&tags=" + SUPPORT)
                .choice()
                .when(body().regex("(?s).*\\b\\d{3}-\\d{2}-\\d{4}\\b.*"))
                .setHeader(OUTCOME, constant(OUTCOME_FAILURE))
                .setHeader(MESSAGE, constant(SSN_REJECTED))
                .when(body().contains("password"))
                .transform(body().regexReplaceAll("password", "[removed]"))
                .setHeader(OUTCOME, constant(OUTCOME_REWRITE))
                .when(body().contains("no-outcome"))
                // sets no outcome: fatal, the route has no implicitSuccess
                .log("no outcome")
                .otherwise()
                .setHeader(OUTCOME, constant(OUTCOME_SUCCESS))
                .end();

        // output: a secret in the answer is redacted, an answer containing "reject" is rejected,
        // an answer containing "too long" asks the model again (reprompt)
        from("ai-guardrail:redact-secret-or-reject?type=output&tags=" + SUPPORT)
                .choice()
                .when(body().contains("secret"))
                .transform(body().regexReplaceAll("secret", "[redacted]"))
                .setHeader(OUTCOME, constant(OUTCOME_REWRITE))
                .when(body().contains("reject"))
                .setHeader(OUTCOME, constant(OUTCOME_FAILURE))
                .setHeader(MESSAGE, constant(ANSWER_REJECTED))
                .when(body().contains("too long"))
                .setHeader(OUTCOME, constant(OUTCOME_REPROMPT))
                .setHeader(REPROMPT, constant(SHORTER_ANSWER))
                .otherwise()
                .setHeader(OUTCOME, constant(OUTCOME_SUCCESS))
                .end();

        // for OllamaAiService, input: a question containing "forbidden" never reaches the model
        from("ai-guardrail:reject-forbidden?type=input&tags=" + OLLAMA)
                .choice()
                .when(body().contains("forbidden"))
                .setHeader(OUTCOME, constant(OUTCOME_FAILURE))
                .setHeader(MESSAGE, constant(FORBIDDEN_PROMPT_REJECTED))
                .otherwise()
                .setHeader(OUTCOME, constant(OUTCOME_SUCCESS))
                .end();

        // for OllamaAiService, output: "Paris" in the answer is masked as "[city]"
        from("ai-guardrail:mask-city?type=output&tags=" + OLLAMA)
                .choice()
                .when(body().regex("(?is).*paris.*"))
                .transform(body().regexReplaceAll("(?i)paris", "[city]"))
                .setHeader(OUTCOME, constant(OUTCOME_REWRITE))
                .otherwise()
                .setHeader(OUTCOME, constant(OUTCOME_SUCCESS))
                .end();

        // langchain4j-agent with the echo model, guarded by the support routes
        from("direct:" + SUPPORT_AGENT)
                .to("langchain4j-agent:support?agentConfiguration=#" + SupportAgentConfiguration.NAME
                        + "&guardrailTags=" + SUPPORT);
    }
}
