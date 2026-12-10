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

import java.util.logging.Level;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runtime settings for a name no declared retriever matches are most likely a typo, so they are reported. */
class RetrieverUnknownConfigurationWarningTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withEmptyApplication()
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.kb.uri", "direct:kb")
            .overrideConfigKey("quarkus.camel.langchain4j.retriever.typo.timeout", "5s")
            .setLogRecordPredicate(record -> record.getLevel().equals(Level.WARNING)
                    && record.getMessage().contains("Ignoring the configuration of the Camel retrievers"))
            .assertLogRecords(records -> {
                assertTrue(records.stream().anyMatch(r -> String.valueOf(r.getParameters()[0]).contains("[typo]")),
                        () -> "expected a warning about the undeclared retriever 'typo', got " + records);
            });

    @Test
    void applicationStarts() {
        // Asserted by assertLogRecords above
    }
}
