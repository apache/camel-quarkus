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
package org.apache.camel.quarkus.component.rest.openapi.deployment;

import java.nio.file.Files;
import java.nio.file.Path;

import io.quarkus.bootstrap.prebuild.CodeGenException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CamelQuarkusSwaggerCodegenProviderTest {

    @ParameterizedTest
    @ValueSource(strings = { "openapi/test-spec.json", "/openapi/test-spec.json", "classpath:openapi/test-spec.json" })
    void resolveClasspathLocation(String location) throws Exception {
        String resolved = CamelQuarkusSwaggerCodegenProvider.resolveLocation(location);
        assertTrue(Files.isRegularFile(Path.of(resolved)), resolved);
        assertTrue(resolved.endsWith("test-spec.json"), resolved);
    }

    @Test
    void resolveClasspathLocationInJar() throws Exception {
        String resolved = CamelQuarkusSwaggerCodegenProvider.resolveLocation("org/apache/camel/CamelContext.class");
        assertTrue(resolved.startsWith("jar:file:"), resolved);
    }

    @Test
    void resolveFileLocation(@TempDir Path tempDir) throws Exception {
        Path spec = Files.writeString(tempDir.resolve("spec.yaml"), "openapi: 3.0.3");
        assertEquals(spec.toAbsolutePath().toString(),
                CamelQuarkusSwaggerCodegenProvider.resolveLocation(spec.toUri().toString()));
    }

    @Test
    void resolveRemoteLocation() throws Exception {
        String location = "https://example.com/openapi.json";
        assertEquals(location, CamelQuarkusSwaggerCodegenProvider.resolveLocation(location));
    }

    @ParameterizedTest
    @CsvSource({
            "https://example.com/openapi.json,https://example.com/openapi.json",
            "https://user:secret@example.com/openapi.json?token=secret#part,https://example.com/openapi.json",
            "jar:https://user:secret@example.com/specs.jar!/openapi.json,jar:https://example.com/specs.jar!/openapi.json",
            "openapi/test-spec.json,openapi/test-spec.json" })
    void redactLocation(String location, String expected) {
        assertEquals(expected, CamelQuarkusSwaggerCodegenProvider.redact(location));
    }

    @Test
    void invalidLocationMessageIsRedacted() {
        CodeGenException e = assertThrows(CodeGenException.class,
                () -> CamelQuarkusSwaggerCodegenProvider.resolveLocation("https://example.com/open api.json?token=secret"));
        assertFalse(e.getMessage().contains("secret"), e.getMessage());
        assertNull(e.getCause());
    }

    @ParameterizedTest
    @ValueSource(strings = { "openapi/missing.json", "classpath:openapi/missing.json", "file:///missing/openapi.json" })
    void missingLocationFails(String location) {
        CodeGenException e = assertThrows(CodeGenException.class,
                () -> CamelQuarkusSwaggerCodegenProvider.resolveLocation(location));
        assertTrue(e.getMessage().contains(location), e.getMessage());
    }
}
