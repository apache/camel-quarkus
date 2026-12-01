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
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A value Camel rejects fails the startup, but its message names only the value; the extension adds the retriever and
 * the property prefix, so with several retrievers the misconfigured one is identifiable.
 */
class RetrieverInvalidSettingTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withEmptyApplication()
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.kb.uri", "direct:kb")
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.kb.concurrency", "0")
            .assertException(t -> ValidationTestSupport.assertFailure(t,
                    "Camel retriever 'kb'",
                    "quarkus.camel.langchain4j.retriever.kb.*",
                    "concurrency must be >= 1: 0"));

    @Test
    void startMustFail() {
        Assertions.fail("The application start was expected to fail");
    }
}
