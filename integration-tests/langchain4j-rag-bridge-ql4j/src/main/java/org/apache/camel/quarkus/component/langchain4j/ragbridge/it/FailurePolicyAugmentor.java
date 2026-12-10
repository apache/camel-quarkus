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
package org.apache.camel.quarkus.component.langchain4j.ragbridge.it;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import dev.langchain4j.rag.DefaultRetrievalAugmentor;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.rag.content.injector.DefaultContentInjector;
import dev.langchain4j.rag.query.router.DefaultQueryRouter;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.apache.camel.CamelContext;
import org.apache.camel.component.langchain4j.core.rag.CamelContentRetriever;
import org.apache.camel.component.langchain4j.core.rag.OnError;

import static org.apache.camel.component.langchain4j.core.rag.CamelContentRetrieverConstants.METADATA_SOURCE;

/**
 * Sources whose {@code on-error} policy is {@code empty}: a slow system times out and a broken one throws, and neither
 * costs the answer.
 */
@ApplicationScoped
public class FailurePolicyAugmentor implements Supplier<RetrievalAugmentor> {

    @Inject
    CamelContext camelContext;

    private RetrievalAugmentor augmentor;

    @PostConstruct
    void build() throws Exception {
        CamelContentRetriever slow = new CamelContentRetriever(camelContext, "slow", "direct:retriever-slow")
                .setTimeout(Duration.ofMillis(100))
                .setOnError(OnError.EMPTY);
        CamelContentRetriever broken = new CamelContentRetriever(camelContext, "broken", "direct:retriever-broken")
                .setOnError(OnError.EMPTY);
        camelContext.addService(slow);
        camelContext.addService(broken);
        augmentor = DefaultRetrievalAugmentor.builder()
                .queryRouter(new DefaultQueryRouter(slow, broken))
                .contentInjector(DefaultContentInjector.builder()
                        .metadataKeysToInclude(List.of(METADATA_SOURCE))
                        .build())
                .build();
    }

    @Override
    public RetrievalAugmentor get() {
        return augmentor;
    }
}
