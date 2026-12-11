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
package org.apache.camel.quarkus.component.pgvector.it;

import java.util.Map;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import org.eclipse.microprofile.config.ConfigProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.output.Slf4jLogConsumer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

public class PgvectorTestResource implements QuarkusTestResourceLifecycleManager {

    private static final Logger LOG = LoggerFactory.getLogger(PgvectorTestResource.class);
    private static final String POSTGRES_USER = "postgres";
    private static final String POSTGRES_PASSWORD = "mysecretpassword";
    private static final String POSTGRES_DB = "postgres";
    private static final int POSTGRES_PORT = 5432;
    private static final String PGVECTOR_IMAGE = ConfigProvider.getConfig().getValue("pgvector.container.image",
            String.class);

    private GenericContainer<?> container;

    @Override
    @SuppressWarnings("resource")
    public Map<String, String> start() {
        container = new GenericContainer<>(DockerImageName.parse(PGVECTOR_IMAGE))
                .withExposedPorts(POSTGRES_PORT)
                .withEnv("POSTGRES_USER", POSTGRES_USER)
                .withEnv("POSTGRES_PASSWORD", POSTGRES_PASSWORD)
                .withEnv("POSTGRES_DB", POSTGRES_DB)
                .withLogConsumer(new Slf4jLogConsumer(LOG))
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2));
        container.start();

        return Map.of(
                "quarkus.datasource.jdbc.url",
                String.format("jdbc:postgresql://%s:%d/%s", container.getHost(), container.getMappedPort(POSTGRES_PORT),
                        POSTGRES_DB),
                "quarkus.datasource.username", POSTGRES_USER,
                "quarkus.datasource.password", POSTGRES_PASSWORD);
    }

    @Override
    public void stop() {
        if (container != null) {
            container.stop();
        }
    }
}
