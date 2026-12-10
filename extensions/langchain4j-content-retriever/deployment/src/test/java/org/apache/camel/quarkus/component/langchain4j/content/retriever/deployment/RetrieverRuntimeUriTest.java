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
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.literal.NamedLiteral;
import org.apache.camel.builder.RouteBuilder;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The {@code uri} declares the retriever at build time but is read at runtime, so a runtime override selects another
 * endpoint without rebuilding, and a credential it carries stays out of the built artifact.
 */
class RetrieverRuntimeUriTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Routes.class))
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.kb.uri", "direct:build")
            .overrideRuntimeConfigKey("quarkus.camel.langchain4j.retriever.kb.uri", "direct:runtime");

    @Test
    void uriIsReadAtRuntime() {
        ContentRetriever kb = Arc.container().instance(ContentRetriever.class, NamedLiteral.of("kb")).get();
        List<Content> contents = kb.retrieve(Query.from("question"));
        Assertions.assertEquals(1, contents.size());
        Assertions.assertEquals("runtime", contents.get(0).textSegment().text(),
                "the retriever must use the runtime uri, not the one present at build time");
    }

    @ApplicationScoped
    public static class Routes extends RouteBuilder {

        @Override
        public void configure() {
            from("direct:build").setBody(constant("build"));
            from("direct:runtime").setBody(constant("runtime"));
        }
    }
}
