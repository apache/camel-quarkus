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
import io.quarkus.arc.BeanCreator;
import io.quarkus.arc.SyntheticCreationalContext;
import io.quarkus.arc.deployment.SyntheticBeanBuildItem;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A {@code ContentRetriever} another extension registers synthetically is invisible to bean discovery, so the clash
 * check must run again once synthetic beans exist; otherwise the ambiguity surfaces only on the first AI service call.
 */
class RetrieverSyntheticBeanNameClashTest {

    public static class SyntheticKbRetriever implements ContentRetriever {
        @Override
        public List<Content> retrieve(Query query) {
            return List.of();
        }
    }

    public static class SyntheticKbRetrieverCreator implements BeanCreator<SyntheticKbRetriever> {
        @Override
        public SyntheticKbRetriever create(SyntheticCreationalContext<SyntheticKbRetriever> context) {
            return new SyntheticKbRetriever();
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .addBuildChainCustomizer(builder -> builder.addBuildStep(context -> context.produce(
                    SyntheticBeanBuildItem.configure(SyntheticKbRetriever.class)
                            .types(ContentRetriever.class)
                            .scope(ApplicationScoped.class)
                            .addQualifier().annotation(Named.class).addValue("value", "kb").done()
                            .unremovable()
                            .creator(SyntheticKbRetrieverCreator.class)
                            .done()))
                    .produces(SyntheticBeanBuildItem.class)
                    .build())
            .withApplicationRoot(jar -> jar.addClasses(SyntheticKbRetriever.class, SyntheticKbRetrieverCreator.class))
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.kb.uri", "direct:kb")
            .assertException(t -> ValidationTestSupport.assertFailure(t, "collides with the Camel retriever 'kb'",
                    "Rename the bean or the retriever"));

    @Test
    void buildMustFail() {
        Assertions.fail("The build was expected to fail");
    }
}
