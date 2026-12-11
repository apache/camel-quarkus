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
package org.apache.camel.quarkus.component.kamelet.deployment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KameletProcessorTest {
    @TempDir
    Path kameletsDir;

    @BeforeEach
    void createKamelets() throws IOException {
        Files.writeString(kameletsDir.resolve("greeting.kamelet.yaml"), "");
        Files.writeString(kameletsDir.resolve("aws-s3-source.kamelet.yaml"), "");
        Files.writeString(kameletsDir.resolve("aws-sqs-sink.kamelet.yaml"), "");
        Files.createDirectories(kameletsDir.resolve("nested"));
        Files.writeString(kameletsDir.resolve("nested/nested.kamelet.yaml"), "");
        Files.writeString(kameletsDir.resolve("readme.txt"), "");
    }

    @Test
    void defaultIdentifierMatchesAllKamelets() {
        assertEquals(
                Set.of("greeting.kamelet.yaml", "aws-s3-source.kamelet.yaml", "aws-sqs-sink.kamelet.yaml"),
                fileNames(KameletProcessor.findFileKamelets(kameletsDir, Set.of("*.kamelet.yaml"))));
    }

    @Test
    void explicitIdentifierMatchesOnlyThatKamelet() {
        assertEquals(
                Set.of("greeting.kamelet.yaml"),
                fileNames(KameletProcessor.findFileKamelets(kameletsDir, Set.of("greeting.kamelet.yaml"))));
    }

    @Test
    void globIdentifierMatchesKamelets() {
        assertEquals(
                Set.of("aws-s3-source.kamelet.yaml", "aws-sqs-sink.kamelet.yaml"),
                fileNames(KameletProcessor.findFileKamelets(kameletsDir, Set.of("aws-*.kamelet.yaml"))));
    }

    @Test
    void fileLocationMatchesThatKamelet() {
        Path kamelet = kameletsDir.resolve("greeting.kamelet.yaml");
        assertEquals(
                Set.of("greeting.kamelet.yaml"),
                fileNames(KameletProcessor.findFileKamelets(kamelet, Set.of("*.kamelet.yaml"))));
        assertTrue(KameletProcessor.findFileKamelets(kamelet, Set.of("aws-*.kamelet.yaml")).isEmpty());
    }

    @Test
    void invalidIdentifierNamesTheIdentifier() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> KameletProcessor.findFileKamelets(kameletsDir, Set.of("my[kamelet.kamelet.yaml")));
        assertTrue(e.getMessage().endsWith(": my[kamelet"), e.getMessage());
    }

    @Test
    void missingDirectoryMatchesNothing() {
        assertTrue(KameletProcessor.findFileKamelets(kameletsDir.resolve("missing"), Set.of("*.kamelet.yaml")).isEmpty());
    }

    private static Set<String> fileNames(List<String> kameletResources) {
        assertTrue(kameletResources.stream().allMatch(resource -> resource.startsWith("file:")));
        return Set.copyOf(kameletResources.stream()
                .map(resource -> Path.of(resource.substring("file:".length())).getFileName().toString())
                .toList());
    }
}
