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

import dev.langchain4j.invocation.InvocationParameters;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Without an explicit augmentor, this AI service uses the {@code RetrievalAugmentor} the RAG bridge produces from
 * {@code quarkus.camel.langchain4j.rag.augmentors.bridge.retrievers}: the configuration-only path, covered natively.
 */
@ApplicationScoped
@RegisterAiService(chatLanguageModelSupplier = Assistant.EchoChatModelSupplier.class, chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface BridgeAssistant {

    String chat(@dev.langchain4j.service.UserMessage String question, InvocationParameters parameters);
}
