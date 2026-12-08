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
package org.apache.camel.quarkus.component.mcp.server;

import java.util.List;
import java.util.regex.Pattern;

import io.quarkus.arc.Arc;
import io.quarkus.runtime.RuntimeValue;
import io.quarkus.runtime.annotations.Recorder;
import io.vertx.core.Handler;
import io.vertx.core.http.HttpHeaders;
import io.vertx.ext.web.RoutingContext;
import org.apache.camel.CamelContext;
import org.apache.camel.RuntimeCamelException;
import org.apache.camel.component.mcp.server.McpServerBridge;
import org.apache.camel.component.mcp.server.McpServerConfiguration;
import org.apache.camel.component.mcp.server.McpServerEngine;
import org.apache.camel.component.mcp.server.McpServerOrigins;
import org.apache.camel.spi.CamelContextCustomizer;

@Recorder
public class CamelMcpServerRecorder {

    private static final List<String> DEFAULT_ALLOWED_ORIGINS = List.of(
            "http://localhost:*", "https://localhost:*",
            "http://127.0.0.1:*", "https://127.0.0.1:*",
            "http://[::1]:*", "https://[::1]:*");

    // A server mounted on / must not apply its Origin policy to unrelated application routes.
    private static final Pattern ROOT_MCP_CHILD_PATH = Pattern.compile("/(?:sse|messages/[^/]+)/?");
    private static final Pattern WILDCARD_ORIGIN_PORT = Pattern.compile("[0-9]{1,5}");

    private final RuntimeValue<CamelMcpServerRunTimeConfig> runtimeConfig;

    public CamelMcpServerRecorder(RuntimeValue<CamelMcpServerRunTimeConfig> runtimeConfig) {
        this.runtimeConfig = runtimeConfig;
    }

    public Handler<RoutingContext> createOriginFilter(List<String> mcpPaths) {
        List<String> allowed = McpServerOrigins.parseAllowedOrigins(runtimeConfig.getValue().allowedOrigins().orElse(null));
        if (allowed == null) {
            allowed = McpServerOrigins.parseAllowedOrigins(String.join(",", DEFAULT_ALLOWED_ORIGINS));
        }
        List<String> origins = List.copyOf(allowed);
        List<String> paths = List.copyOf(mcpPaths);

        return ctx -> {
            // Match the path Vert.x uses to select the route.
            if (!isMcpPath(ctx.normalizedPath(), paths)) {
                ctx.next();
                return;
            }
            List<String> requestOrigins = ctx.request().headers().getAll(HttpHeaders.ORIGIN);
            if (requestOrigins.isEmpty() || requestOrigins.stream().allMatch(origin -> isAllowed(origin, origins))) {
                ctx.next();
                return;
            }
            ctx.response()
                    .setStatusCode(403)
                    .setStatusMessage("Invalid origin")
                    .end();
        };
    }

    static boolean isMcpPath(String path, List<String> mcpPaths) {
        for (String mcpPath : mcpPaths) {
            String base = mcpPath.endsWith("/") && mcpPath.length() > 1
                    ? mcpPath.substring(0, mcpPath.length() - 1)
                    : mcpPath;
            if (path.equals(base)) {
                return true;
            }
            if ("/".equals(base) ? ROOT_MCP_CHILD_PATH.matcher(path).matches() : path.startsWith(base + "/")) {
                return true;
            }
        }
        return false;
    }

    static boolean isAllowed(String origin, List<String> allowedOrigins) {
        String normalized = McpServerOrigins.normalizeOrigin(origin);
        for (String allowed : allowedOrigins) {
            if (allowed.endsWith(":*")) {
                String withoutPort = allowed.substring(0, allowed.length() - 2);
                if (normalized.equals(withoutPort)) {
                    return true;
                }
                if (normalized.startsWith(withoutPort + ":")) {
                    // normalizeOrigin returns the original value when it cannot parse the header.
                    String port = normalized.substring(withoutPort.length() + 1);
                    if (WILDCARD_ORIGIN_PORT.matcher(port).matches() && Integer.parseInt(port) <= 65535) {
                        return true;
                    }
                }
            } else if (allowed.equals(normalized)) {
                return true;
            }
        }
        return false;
    }

    public RuntimeValue<CamelContextCustomizer> createContextCustomizer(
            String tags, boolean microProfileJwtAvailable) {
        return new RuntimeValue<>(new CamelContextCustomizer() {
            @Override
            public void configure(CamelContext camelContext) {
                QuarkusMcpServerEngine engine = Arc.container().instance(QuarkusMcpServerEngineFactory.class).get()
                        .createEngine(microProfileJwtAvailable);

                McpServerConfiguration configuration = new McpServerConfiguration();
                configuration.setTags(tags);
                configuration.setToolTimeout(runtimeConfig.getValue().toolTimeout());
                configuration.setResourceTimeout(runtimeConfig.getValue().resourceTimeout());
                configuration.setPromptTimeout(runtimeConfig.getValue().promptTimeout());
                McpServerBridge bridge = new McpServerBridge(configuration);
                try {
                    // the bridge resolves the engine registry-first
                    camelContext.getRegistry().bind("quarkusCamelMcpServerEngine", McpServerEngine.class, engine);
                    camelContext.addService(bridge);
                } catch (Exception e) {
                    throw RuntimeCamelException.wrapRuntimeCamelException(e);
                }
            }
        });
    }
}
