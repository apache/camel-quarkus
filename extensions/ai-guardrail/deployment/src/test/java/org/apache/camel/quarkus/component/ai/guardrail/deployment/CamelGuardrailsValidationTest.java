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
package org.apache.camel.quarkus.component.ai.guardrail.deployment;

import java.util.List;

import dev.langchain4j.service.guardrail.InputGuardrails;
import io.quarkiverse.langchain4j.RegisterAiService;
import io.quarkus.test.QuarkusExtensionTest;
import org.apache.camel.quarkus.component.ai.guardrail.CamelGuardrails;
import org.apache.camel.quarkus.component.ai.guardrail.CamelInputGuardrail;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Each invalid use of {@code @CamelGuardrails} fails the build with its own error.
 */
class CamelGuardrailsValidationTest {

    @RegisterExtension
    static final QuarkusExtensionTest TEST = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(BlankTag.class, CommaTag.class, NotAiService.class,
                    NoCamelGuardrail.class, NoCamelGuardrails.class, Chat.class, UnguardedParentMethod.class,
                    EchoModel.class))
            .assertException(t -> {
                String messages = messages(t);
                for (String expected : List.of(
                        BlankTag.class.getName() + " has no tag",
                        CommaTag.class.getName() + " has a comma in its tag",
                        NotAiService.class.getName() + " has no effect: it only applies to",
                        NoCamelGuardrail.class.getName() + " has no effect: add",
                        NoCamelGuardrails.class.getName() + " without @CamelGuardrails",
                        "Method chat of " + Chat.class.getName() + " runs without the @InputGuardrails of the AI service "
                                + UnguardedParentMethod.class.getName())) {
                    assertTrue(messages.contains(expected), "Missing '" + expected + "' in: " + messages);
                }
            });

    @Test
    void buildFails() {
        fail("The build must fail");
    }

    private static String messages(Throwable t) {
        StringBuilder messages = new StringBuilder();
        for (Throwable cause = t; cause != null; cause = cause.getCause()) {
            messages.append(cause.getMessage()).append('\n');
            for (Throwable suppressed : cause.getSuppressed()) {
                messages.append(suppressed.getMessage()).append('\n');
            }
        }
        return messages.toString();
    }

    @RegisterAiService(chatLanguageModelSupplier = EchoModel.class)
    @CamelGuardrails(" ")
    @InputGuardrails(CamelInputGuardrail.class)
    public interface BlankTag {
        String chat(String question);
    }

    /** Camel splits the tags of a route on commas, so no route could match it. */
    @RegisterAiService(chatLanguageModelSupplier = EchoModel.class)
    @CamelGuardrails("support,no-routes")
    @InputGuardrails(CamelInputGuardrail.class)
    public interface CommaTag {
        String chat(String question);
    }

    @CamelGuardrails("support")
    public interface NotAiService {
        String chat(String question);
    }

    @RegisterAiService(chatLanguageModelSupplier = EchoModel.class)
    @CamelGuardrails("support")
    public interface NoCamelGuardrail {
        String chat(String question);
    }

    /** Every call would be rejected. */
    @RegisterAiService(chatLanguageModelSupplier = EchoModel.class)
    public interface NoCamelGuardrails {
        @InputGuardrails(CamelInputGuardrail.class)
        String chat(String question);
    }

    public interface Chat {
        String chat(String question);
    }

    /** Quarkus LangChain4j would run {@link Chat#chat} without the class-level guardrails of the AI service. */
    @RegisterAiService(chatLanguageModelSupplier = EchoModel.class)
    @CamelGuardrails("support")
    @InputGuardrails(CamelInputGuardrail.class)
    public interface UnguardedParentMethod extends Chat {
    }
}
