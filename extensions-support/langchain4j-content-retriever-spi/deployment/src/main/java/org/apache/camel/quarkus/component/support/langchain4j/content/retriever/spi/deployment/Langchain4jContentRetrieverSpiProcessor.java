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
package org.apache.camel.quarkus.component.support.langchain4j.content.retriever.spi.deployment;

import java.util.stream.Stream;

import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.nativeimage.RuntimeInitializedClassBuildItem;

/**
 * Native runtime initialization shared by the extensions that consume this SPI, so any of them can reach these classes
 * without the other.
 */
class Langchain4jContentRetrieverSpiProcessor {

    // Classes whose static DEFAULT_PROMPT_TEMPLATE goes through the Quarkus LangChain4j (Qute)
    // PromptTemplateFactory, which cannot run during native build-time class initialization
    // (SRCFG00027: no mapping for io.quarkus.qute.runtime.QuteRuntimeConfig). LanguageModelQueryRouter
    // is reachable from applications that configure an LLM router, as the content retriever usage
    // example does, and from the RAG bridge integration tests; the transformers are the same failure
    // for applications that use one. Quarkus LangChain4j 2.0.0 defers only DefaultContentInjector; the rest
    // is fixed in quarkiverse/quarkus-langchain4j#3349 (issue #3348) but not released yet. Remove this
    // step once quarkiverse-langchain4j.version moves to a release that contains it.
    @BuildStep
    void runtimeInitializedRagClasses(BuildProducer<RuntimeInitializedClassBuildItem> runtimeInitialized) {
        Stream.of(
                "dev.langchain4j.rag.query.router.LanguageModelQueryRouter",
                "dev.langchain4j.rag.query.transformer.CompressingQueryTransformer",
                "dev.langchain4j.rag.query.transformer.ExpandingQueryTransformer")
                .map(RuntimeInitializedClassBuildItem::new)
                .forEach(runtimeInitialized::produce);
    }
}
