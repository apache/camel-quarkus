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

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.Retriever;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.RetrieverSpec;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A method declared on a superclass that also has a bean subclass makes the {@code @Default} lookup ambiguous, so it
 * fails the build instead of the startup.
 */
class RetrieverAmbiguousDeclaringClassTest {

    static class BaseRetrievers {
        @Retriever("kb")
        RetrieverSpec kb() {
            return RetrieverSpec.endpoint("direct:kb");
        }
    }

    @ApplicationScoped
    static class SubRetrievers extends BaseRetrievers {
    }

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(BaseRetrievers.class, SubRetrievers.class))
            .assertException(t -> ValidationTestSupport.assertFailure(t, "exactly one @Default", "2 resolve"));

    @Test
    void buildMustFail() {
        Assertions.fail("The build was expected to fail");
    }
}
