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
package org.apache.camel.quarkus.component.ai.guardrail;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.langchain4j.guardrail.GuardrailRequestParams;
import dev.langchain4j.invocation.InvocationContext;

/**
 * The {@link CamelGuardrails} tag of each AI service interface, recorded at build time.
 */
final class CamelGuardrailTags {

    static final Map<String, String> TAGS = new ConcurrentHashMap<>();

    private CamelGuardrailTags() {
    }

    /**
     * The tag of the AI service of the call, or {@code null}. Resolved from the request, not from the calling thread.
     */
    static String tag(GuardrailRequestParams params) {
        InvocationContext context = params != null ? params.invocationContext() : null;
        return context != null && context.interfaceName() != null ? TAGS.get(context.interfaceName()) : null;
    }

    static String noTagMessage(GuardrailRequestParams params) {
        InvocationContext context = params != null ? params.invocationContext() : null;
        return "No @CamelGuardrails tag for the AI service " + (context != null ? context.interfaceName() : null);
    }
}
