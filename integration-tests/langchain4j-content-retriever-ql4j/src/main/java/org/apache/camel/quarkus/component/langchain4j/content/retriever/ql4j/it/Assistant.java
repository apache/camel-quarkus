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
package org.apache.camel.quarkus.component.langchain4j.content.retriever.ql4j.it;

import java.util.function.Supplier;
import java.util.stream.Collectors;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.invocation.InvocationParameters;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * A Quarkus LangChain4j AI service retrieving from the declared Camel retrievers through
 * {@link CamelRetrieverAugmentor}.
 * The model echoes the augmented prompt, so the tests can assert what retrieval contributed.
 */
@ApplicationScoped
@RegisterAiService(chatLanguageModelSupplier = Assistant.EchoChatModelSupplier.class, chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class, retrievalAugmentor = CamelRetrieverAugmentor.class)
public interface Assistant {

    String chat(@dev.langchain4j.service.UserMessage String question, InvocationParameters parameters);

    class EchoChatModelSupplier implements Supplier<ChatModel> {
        @Override
        public ChatModel get() {
            return new ChatModel() {
                @Override
                public ChatResponse doChat(ChatRequest chatRequest) {
                    String allContent = chatRequest.messages().stream()
                            .filter(m -> m instanceof UserMessage)
                            .map(ChatMessage::toString)
                            .collect(Collectors.joining("\n"));
                    return ChatResponse.builder()
                            .aiMessage(new AiMessage(allContent))
                            .build();
                }
            };
        }
    }
}
