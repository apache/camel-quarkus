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

import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.component.langchain4j.core.rag.OnError;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.Retriever;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.RetrieverSpec;

/**
 * A retriever declared in Java, the twin of {@code quarkus.camel.langchain4j.retriever.<name>.*}.
 */
@ApplicationScoped
public class BuilderRetrievers {

    @Retriever("kb-builder")
    RetrieverSpec kb() {
        return RetrieverSpec.endpoint("direct:retriever-kb")
                .timeout(Duration.ofSeconds(5))
                .onError(OnError.EMPTY);
    }
}
