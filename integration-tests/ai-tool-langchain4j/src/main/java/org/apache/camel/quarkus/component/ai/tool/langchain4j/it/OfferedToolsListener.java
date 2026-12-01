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
package org.apache.camel.quarkus.component.ai.tool.langchain4j.it;

import java.util.stream.Collectors;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelRequestContext;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Records the names of the tools offered to the Ollama chat model in the last request.
 */
@ApplicationScoped
public class OfferedToolsListener implements ChatModelListener {

    private volatile String lastOfferedTools = "";

    @Override
    public void onRequest(ChatModelRequestContext requestContext) {
        lastOfferedTools = requestContext.chatRequest().toolSpecifications().stream()
                .map(ToolSpecification::name)
                .sorted()
                .collect(Collectors.joining(","));
    }

    public String getLastOfferedTools() {
        return lastOfferedTools;
    }
}
