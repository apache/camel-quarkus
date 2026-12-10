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

import dev.langchain4j.model.chat.ChatModel;
import io.smallrye.common.annotation.Identifier;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import org.apache.camel.component.langchain4j.agent.api.AgentConfiguration;

/**
 * The agent of the {@code langchain4j-agent} routes guarded by the {@code retry} route: the Ollama chat model, no
 * memory. In the tests the model is scripted by WireMock stubs (see {@code OllamaTestResource}).
 */
@ApplicationScoped
public class RetryAgentConfiguration {

    public static final String NAME = "retryAgentConfiguration";

    @Produces
    @Identifier(NAME)
    AgentConfiguration retryAgentConfiguration(ChatModel chatModel) {
        return new AgentConfiguration().withChatModel(chatModel);
    }
}
