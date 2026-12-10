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

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.rag.DefaultRetrievalAugmentor;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.rag.content.injector.DefaultContentInjector;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.router.LanguageModelQueryRouter;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import static org.apache.camel.component.langchain4j.core.rag.CamelContentRetrieverConstants.METADATA_DOCUMENT_ID;
import static org.apache.camel.component.langchain4j.core.rag.CamelContentRetrieverConstants.METADATA_SOURCE;

/**
 * Wires the declared retrievers into a Quarkus LangChain4j AI service, as a hand-wired augmentor does.
 */
@ApplicationScoped
public class CamelRetrieverAugmentor implements Supplier<RetrievalAugmentor> {

    @Inject
    @Named("orders")
    ContentRetriever orders;

    @Inject
    @Named("kb")
    ContentRetriever kb;

    private RetrievalAugmentor augmentor;

    @PostConstruct
    void build() {
        // an LLM router, so the native IT also covers the LanguageModelQueryRouter runtime initialization
        augmentor = DefaultRetrievalAugmentor.builder()
                .queryRouter(LanguageModelQueryRouter.builder()
                        .chatModel(new AllSourcesRouterModel())
                        .retrieverToDescription(Map.of(
                                orders, "The customer's recent orders",
                                kb, "Support articles about orders and refunds"))
                        .build())
                .contentInjector(DefaultContentInjector.builder()
                        .metadataKeysToInclude(List.of(METADATA_SOURCE, METADATA_DOCUMENT_ID))
                        .build())
                .build();
    }

    @Override
    public RetrievalAugmentor get() {
        return augmentor;
    }

    // returns every source id the router offered, so every retriever contributes as with the DefaultQueryRouter
    static class AllSourcesRouterModel implements ChatModel {
        @Override
        public ChatResponse doChat(ChatRequest chatRequest) {
            UserMessage prompt = (UserMessage) chatRequest.messages().get(chatRequest.messages().size() - 1);
            // the router numbers the options "1: description", one per line
            String ids = prompt.singleText().lines()
                    .map(String::trim)
                    .filter(line -> line.matches("\\d+:.*"))
                    .map(line -> line.substring(0, line.indexOf(':')))
                    .collect(Collectors.joining(","));
            return ChatResponse.builder().aiMessage(AiMessage.from(ids)).build();
        }
    }
}
