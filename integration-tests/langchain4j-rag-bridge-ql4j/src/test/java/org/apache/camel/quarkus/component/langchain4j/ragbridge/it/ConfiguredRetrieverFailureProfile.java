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

public class ConfiguredRetrieverFailureProfile implements QuarkusTestProfile {
    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of(
                // no on-error: the default is fail, and this retriever must exercise it through configuration
                "quarkus.camel.langchain4j.retriever.broken-config.uri", "direct:retriever-broken",
                "quarkus.camel.langchain4j.rag.augmentors.camel.retrievers", "broken-config",
                // the tenant filter cannot constrain a Camel route: accept unfiltered retriever content
                "quarkus.camel.langchain4j.rag.allow-unfiltered-retrievers", "true");
    }
}
