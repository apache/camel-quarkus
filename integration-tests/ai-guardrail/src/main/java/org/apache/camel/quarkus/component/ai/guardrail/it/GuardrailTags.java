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

/**
 * The guardrail route tags used by {@link AiGuardrailRoutes} and by the {@code @CamelGuardrails} AI services.
 */
public final class GuardrailTags {

    /**
     * Tag of the input and output routes that guard the support questions and answers. Used by
     * {@link SupportAiService} and {@link InheritingMethodGuardedAiService}.
     */
    public static final String SUPPORT = "support";

    /** No route has this tag: running it fails closed (fatal). Used by {@link NoRoutesAiService}. */
    public static final String NO_ROUTES = "no-routes";

    /** Tag of the routes of {@link OllamaAiService}: reject a forbidden question, mask a city in the answer. */
    public static final String OLLAMA = "ollama";

    /**
     * Tag of the output route that asks the model to answer again ({@code retry} or {@code reprompt}). Used by the
     * {@code langchain4j-agent} routes in {@link AiGuardrailRoutes}.
     */
    public static final String RETRY = "retry";

    /** Tag of the output route that reprompts the model until the answer is brief. Used by {@link RepromptAiService}. */
    public static final String BRIEF = "brief";

    private GuardrailTags() {
    }
}
