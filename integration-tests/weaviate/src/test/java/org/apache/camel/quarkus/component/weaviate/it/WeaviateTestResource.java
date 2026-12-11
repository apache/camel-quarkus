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
package org.apache.camel.quarkus.component.weaviate.it;

import java.time.Duration;
import java.util.Collections;
import java.util.Map;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import org.apache.camel.quarkus.test.mock.backend.MockBackendUtils;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.logging.Logger;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.weaviate.WeaviateContainer;

public class WeaviateTestResource implements QuarkusTestResourceLifecycleManager {

    private static final Logger LOG = Logger.getLogger(WeaviateTestResource.class);
    private static final int GRPC_PORT = 50051;

    private static final DockerImageName WEAVIATE_IMAGE = DockerImageName
            .parse(ConfigProvider.getConfig().getValue("weaviate.container.image", String.class))
            .asCompatibleSubstituteFor("semitechnologies/weaviate");

    private final WeaviateContainer container = new WeaviateContainer(WEAVIATE_IMAGE)
            .withEnv("GCE_METADATA_HOST", "127.0.0.1")
            .withEnv("DISABLE_TELEMETRY", "true")
            .withStartupTimeout(Duration.ofMinutes(3L));

    @Override
    public Map<String, String> start() {
        if (isRealBackendEnabled()) {
            MockBackendUtils.logRealBackendUsed();
            return Collections.emptyMap();
        }

        if (!MockBackendUtils.startMockBackend()) {
            LOG.warnf("Mock backend is disabled but %s and/or %s are not set, falling back to the Weaviate container",
                    WeaviateResource.WEAVIATE_API_KEY_ENV, WeaviateResource.WEAVIATE_HOST_ENV);
        }
        MockBackendUtils.logMockBackendUsed();
        container.start();

        return Map.of(
                WeaviateResource.WEAVIATE_CONTAINER_ADDRESS, container.getHttpHostAddress(),
                WeaviateResource.WEAVIATE_CONTAINER_GRPC_HOST, container.getHost(),
                WeaviateResource.WEAVIATE_CONTAINER_GRPC_PORT, String.valueOf(container.getMappedPort(GRPC_PORT)));
    }

    @Override
    public void stop() {
        if (container.isRunning()) {
            container.stop();
        }
    }

    /**
     * The real backend is used only when the mock backend is disabled and the real API credentials are provided.
     * Otherwise, the test falls back to the mock backend (container).
     */
    private static boolean isRealBackendEnabled() {
        Config config = ConfigProvider.getConfig();
        return !MockBackendUtils.startMockBackend()
                && config.getOptionalValue(WeaviateResource.WEAVIATE_API_KEY_ENV, String.class).isPresent()
                && config.getOptionalValue(WeaviateResource.WEAVIATE_HOST_ENV, String.class).isPresent();
    }
}
