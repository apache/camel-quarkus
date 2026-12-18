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
package org.apache.camel.quarkus.component.ssh.it;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

/**
 * Runs the native application with its own {@code user.home}, containing an SSH config file that maps
 * {@link #HOST_CONFIG_ALIAS} to localhost.
 */
public class UserHomeTestResource implements QuarkusTestResourceLifecycleManager {
    static final String HOST_CONFIG_ALIAS = "ssh-config-alias";
    static final Path USER_HOME = Path.of("target", "ssh-user-home").toAbsolutePath();

    @Override
    public Map<String, String> start() {
        try {
            if (Files.exists(USER_HOME)) {
                try (Stream<Path> paths = Files.walk(USER_HOME)) {
                    paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
                }
            }
            Path sshDir = Files.createDirectories(USER_HOME.resolve(".ssh"));
            Files.writeString(sshDir.resolve("config"), String.format("""
                    Host %s
                        HostName localhost
                    """, HOST_CONFIG_ALIAS));
            return Map.of("user.home", USER_HOME.toString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void stop() {
    }
}
