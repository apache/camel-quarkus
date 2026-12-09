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

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.apache.camel.CamelContext;
import org.apache.camel.component.langchain4j.core.guardrails.CamelRouteOutputGuardrail;

/**
 * Runs the {@code ai-guardrail} routes of type {@code output} under the {@link CamelGuardrails} tag of the AI service.
 * Use it with {@code @OutputGuardrails(CamelOutputGuardrail.class)}. Fails closed (fatal) when the AI service has no
 * tag.
 */
@Singleton
public class CamelOutputGuardrail implements OutputGuardrail {

    private final Map<String, CamelRouteOutputGuardrail> guardrails = new ConcurrentHashMap<>();

    private final CamelContext camelContext;

    /**
     * No public no-arg constructor: it keeps this bean out of the synthetic guardrail beans that
     * camel-quarkus-support-langchain4j-ql4j registers for guardrails with a public no-arg constructor.
     */
    @Inject
    CamelOutputGuardrail(CamelContext camelContext) {
        this.camelContext = camelContext;
    }

    @Override
    public OutputGuardrailResult validate(OutputGuardrailRequest request) {
        String tag = CamelGuardrailTags.tag(request.requestParams());
        if (tag == null) {
            return fatal(CamelGuardrailTags.noTagMessage(request.requestParams()));
        }
        return guardrails.computeIfAbsent(tag, t -> new CamelRouteOutputGuardrail(camelContext, List.of(t)))
                .validate(request);
    }
}
