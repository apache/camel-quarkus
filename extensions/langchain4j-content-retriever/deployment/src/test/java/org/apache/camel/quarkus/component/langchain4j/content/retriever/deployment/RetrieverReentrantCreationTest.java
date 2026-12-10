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

import dev.langchain4j.rag.content.retriever.ContentRetriever;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.Retriever;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.RetrieverSpec;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A {@code @Retriever} declaring bean can inject another retriever by name. Retrievers are created in name order, so
 * creating {@code aa} instantiates its bean, which requests {@code zz} while {@code CamelRetrievers} is still creating
 * {@code aa}: the nested request must create {@code zz} on demand.
 */
class RetrieverReentrantCreationTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(AaRetrievers.class))
            // zz sorts after aa, so aa is created first and injects zz from within its own creation
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.zz.uri", "direct:zz");

    @Test
    void injectedRetrieverIsCreatedOnDemand() {
        ContentRetriever aa = Arc.container().instance(ContentRetriever.class, NamedLiteral.of("aa")).get();
        ContentRetriever zz = Arc.container().instance(ContentRetriever.class, NamedLiteral.of("zz")).get();
        Assertions.assertNotNull(aa, "the @Retriever retriever must be created");
        Assertions.assertNotNull(zz, "the retriever injected into its declaring bean must be created on demand");
    }

    @ApplicationScoped
    public static class AaRetrievers {

        @Inject
        @Named("zz")
        ContentRetriever zz;

        @Retriever("aa")
        RetrieverSpec aa() {
            return RetrieverSpec.endpoint("direct:aa");
        }
    }
}
