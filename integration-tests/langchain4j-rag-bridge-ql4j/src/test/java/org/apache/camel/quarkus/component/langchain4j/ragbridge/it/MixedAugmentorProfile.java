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

import java.util.Map;

import io.quarkus.test.junit.QuarkusTestProfile;

public class MixedAugmentorProfile implements QuarkusTestProfile {
    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of(
                "quarkus.camel.langchain4j.retriever.orders.uri", "direct:retriever-orders",
                "quarkus.camel.langchain4j.retriever.orders.document-id-key", "orderId",
                // an embedding store and a Camel retriever behind the same augmentor, the only one so the default
                "quarkus.camel.langchain4j.rag.augmentors.assistant.embedding-store-name", "products",
                "quarkus.camel.langchain4j.rag.augmentors.assistant.retrievers", "orders",
                // the store is filtered, the Camel route cannot be: accept that its content is unfiltered
                "quarkus.camel.langchain4j.rag.allow-unfiltered-retrievers", "true");
    }
}
