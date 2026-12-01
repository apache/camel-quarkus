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
package org.apache.camel.quarkus.component.langchain4j.content.retriever.deployment;

import java.util.List;

import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A retriever is a {@code @Named} bean; a user bean with the same name makes the lookup ambiguous, which ArC answers
 * with "unavailable" and the RAG bridge would report as a missing extension.
 */
class RetrieverBeanNameClashTest {

    @ApplicationScoped
    @Named("kb")
    public static class UserKbRetriever implements ContentRetriever {
        @Override
        public List<Content> retrieve(Query query) {
            return List.of();
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(UserKbRetriever.class))
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.kb.uri", "direct:kb")
            .assertException(t -> ValidationTestSupport.assertFailure(t, "collides with the Camel retriever 'kb'",
                    "Rename the bean or the retriever"));

    @Test
    void buildMustFail() {
        Assertions.fail("The build was expected to fail");
    }
}
