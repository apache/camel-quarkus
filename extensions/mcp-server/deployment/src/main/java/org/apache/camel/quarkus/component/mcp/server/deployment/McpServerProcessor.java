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
package org.apache.camel.quarkus.component.mcp.server.deployment;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import io.quarkiverse.mcp.server.McpServer;
import io.quarkiverse.mcp.server.http.runtime.config.McpHttpServerBuildTimeConfig;
import io.quarkiverse.mcp.server.http.runtime.config.McpHttpServersBuildTimeConfig;
import io.quarkus.arc.deployment.AdditionalBeanBuildItem;
import io.quarkus.bootstrap.classloading.QuarkusClassLoader;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.RunTimeConfigurationDefaultBuildItem;
import io.quarkus.vertx.http.deployment.FilterBuildItem;
import io.quarkus.vertx.http.deployment.HttpRootPathBuildItem;
import io.quarkus.vertx.http.runtime.security.SecurityHandlerPriorities;
import org.apache.camel.quarkus.component.mcp.server.CamelMcpServerConfig;
import org.apache.camel.quarkus.component.mcp.server.CamelMcpServerRecorder;
import org.apache.camel.quarkus.component.mcp.server.QuarkusMcpServerEngineFactory;
import org.apache.camel.quarkus.core.deployment.spi.RuntimeCamelContextCustomizerBuildItem;

class McpServerProcessor {

    private static final String FEATURE = "camel-mcp-server";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep(onlyIf = McpServerEnabled.class)
    AdditionalBeanBuildItem mcpServerEngineFactory() {
        return AdditionalBeanBuildItem.unremovableOf(QuarkusMcpServerEngineFactory.class);
    }

    @BuildStep(onlyIf = McpServerEnabled.class)
    @Record(ExecutionTime.RUNTIME_INIT)
    RuntimeCamelContextCustomizerBuildItem mcpServerBridge(CamelMcpServerRecorder recorder, CamelMcpServerConfig config) {
        boolean microProfileJwtAvailable = QuarkusClassLoader.isClassPresentAtRuntime(
                "org.eclipse.microprofile.jwt.JsonWebToken");
        return new RuntimeCamelContextCustomizerBuildItem(
                recorder.createContextCustomizer(config.tags().orElse(null), microProfileJwtAvailable));
    }

    @BuildStep(onlyIf = McpServerEnabled.class)
    @Record(ExecutionTime.RUNTIME_INIT)
    void mcpServerOriginFilter(CamelMcpServerRecorder recorder,
            McpHttpServersBuildTimeConfig mcpConfig, HttpRootPathBuildItem httpRootPath,
            BuildProducer<FilterBuildItem> filters) {
        List<String> mcpPaths = new ArrayList<>();
        for (McpHttpServerBuildTimeConfig server : mcpConfig.servers().values()) {
            if (server.http().enabled()) {
                mcpPaths.add(httpRootPath.relativePath(server.http().rootPath()));
            }
        }
        filters.produce(new FilterBuildItem(
                recorder.createOriginFilter(mcpPaths),
                SecurityHandlerPriorities.CORS));
    }

    @BuildStep(onlyIf = McpServerEnabled.class)
    void disableQuarkusMcpDnsRebindingCheck(McpHttpServersBuildTimeConfig mcpConfig,
            BuildProducer<RunTimeConfigurationDefaultBuildItem> runtimeDefaults) {
        // The Camel extension owns Origin validation: its allow-list is enforced whatever the bind address,
        // while quarkus-mcp-server only checks a localhost bind and knows no allowed-origins option.
        for (String serverName : mcpConfig.servers().keySet()) {
            String key = McpServer.DEFAULT.equals(serverName)
                    ? "quarkus.mcp.server.http.dns-rebinding-check.enabled"
                    : "quarkus.mcp.server." + serverName + ".http.dns-rebinding-check.enabled";
            runtimeDefaults.produce(new RunTimeConfigurationDefaultBuildItem(key, "false"));
        }
    }

    static final class McpServerEnabled implements BooleanSupplier {
        CamelMcpServerConfig config;

        @Override
        public boolean getAsBoolean() {
            return config.enabled();
        }
    }
}
