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

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

import io.quarkus.runtime.Startup;
import io.quarkus.vertx.web.RouteFilter;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Enforces the Camel MCP Origin allow-list before a Quarkiverse MCP HTTP route
 * reads the request body or dispatches an MCP operation.
 *
 * <p>
 * The filter covers each configured server's streamable HTTP endpoint, legacy
 * SSE endpoint, and SSE message endpoint. Endpoint paths are taken from the
 * public MicroProfile Config view rather than from Quarkiverse implementation
 * fields, so no reflective access to Quarkiverse internals is required.
 */
@Startup
@ApplicationScoped
public class CamelMcpServerOriginFilter {

    private static final Logger LOG = Logger.getLogger(CamelMcpServerOriginFilter.class);

    private static final String DEFAULT_MCP_ROOT_PATH = "/mcp";
    private static final String DEFAULT_ROOT_PATH_PROPERTY = "quarkus.mcp.server.http.root-path";
    private static final String ROOT_PATH_PROPERTY_PREFIX = "quarkus.mcp.server.";
    private static final String ROOT_PATH_PROPERTY_SUFFIX = ".http.root-path";
    private static final String HTTP_ENABLED_PROPERTY_SUFFIX = ".http.enabled";
    private static final String DEFAULT_HTTP_ENABLED_PROPERTY = "quarkus.mcp.server.http.enabled";
    private static final String HTTP_ROOT_PATH_PROPERTY = "quarkus.http.root-path";

    /*
     * Top-level Quarkiverse MCP Server configuration groups that may also be
     * configured for a named server. Keep this list aligned with the
     * Quarkiverse MCP Server configuration reference.
     */
    private static final Set<String> SERVER_CONFIG_GROUPS = Set.of(
            "client-logging",
            "dev-mode",
            "discover",
            "elicitation",
            "http",
            "metrics",
            "prompts",
            "resource-templates",
            "resources",
            "roots",
            "sampling",
            "schema-generator",
            "server-info",
            "stdio",
            "tasks",
            "tools",
            "tracing",
            "traffic-logging",
            "websocket");

    /*
     * Per-server settings that are scalar properties rather than configuration
     * groups. Their default-server form has no preceding server-name segment.
     */
    private static final Set<String> SERVER_CONFIG_PROPERTIES = Set.of(
            "auto-ping-interval",
            "connection-idle-timeout",
            "response-server-info",
            "supported-protocol-versions");

    private final CamelMcpServerOriginMatcher originMatcher;
    private final Set<String> mcpRootPaths;

    @Inject
    public CamelMcpServerOriginFilter(
            @ConfigProperty(name = "quarkus.camel.mcp-server.allowed-origins") Optional<String> configuredAllowedOrigins) {
        this.originMatcher = new CamelMcpServerOriginMatcher(configuredAllowedOrigins.orElse(null));
        this.mcpRootPaths = resolveMcpRootPaths(ConfigProvider.getConfig());
    }

    /**
     * A high priority makes Origin validation happen before the MCP transport's
     * request handler and body handler.
     */
    @RouteFilter(1000)
    public void checkOrigin(RoutingContext context) {
        String requestPath = normalizePath(context.normalizedPath());
        if (!isMcpEndpointPath(requestPath)) {
            context.next();
            return;
        }

        String origin = context.request().getHeader("Origin");
        if (originMatcher.isAllowed(origin)) {
            context.next();
            return;
        }

        // Do not echo attacker-controlled Origin values into a response body or
        // log. A fixed message is sufficient for callers and safe for all clients.
        LOG.debug("Rejected MCP request because its Origin is not allowed");
        context.response()
                .setStatusCode(403)
                .putHeader("Content-Type", "text/plain")
                .end("Origin not allowed");
    }

    private boolean isMcpEndpointPath(String requestPath) {
        for (String rootPath : mcpRootPaths) {
            if (rootPath.equals(requestPath)) {
                return true;
            }

            if (appendPath(rootPath, "sse").equals(requestPath)) {
                return true;
            }

            String messagesPrefix = appendPath(rootPath, "messages") + "/";
            if (requestPath.startsWith(messagesPrefix)) {
                String messageId = requestPath.substring(messagesPrefix.length());
                if (!messageId.isEmpty() && messageId.indexOf('/') < 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Set<String> resolveMcpRootPaths(Config config) {
        String httpRootPath = config.getOptionalValue(HTTP_ROOT_PATH_PROPERTY, String.class).orElse("/");
        Set<String> configuredRootPaths = new LinkedHashSet<>();

        if (isHttpTransportEnabled(config, DEFAULT_HTTP_ENABLED_PROPERTY)) {
            configuredRootPaths.add(config.getOptionalValue(DEFAULT_ROOT_PATH_PROPERTY, String.class)
                    .orElse(DEFAULT_MCP_ROOT_PATH));
        }

        // Named servers can be configured through properties other than HTTP,
        // for example tracing or traffic logging. Discover their names from all
        // documented per-server property groups and scalar properties. This is
        // important because a named server may use the default /mcp root path
        // without explicitly setting its HTTP root-path or enabled properties.
        Set<String> namedServers = new LinkedHashSet<>();
        for (String propertyName : config.getPropertyNames()) {
            String serverName = extractNamedServerName(propertyName);
            if (serverName != null) {
                namedServers.add(serverName);
            }
        }

        for (String serverName : namedServers) {
            String enabledProperty = ROOT_PATH_PROPERTY_PREFIX + serverName + HTTP_ENABLED_PROPERTY_SUFFIX;
            if (isHttpTransportEnabled(config, enabledProperty)) {
                String rootPathProperty = ROOT_PATH_PROPERTY_PREFIX + serverName + ROOT_PATH_PROPERTY_SUFFIX;
                String rootPath = config.getOptionalValue(rootPathProperty, String.class)
                        .filter(value -> !value.isBlank())
                        .orElse(DEFAULT_MCP_ROOT_PATH);
                configuredRootPaths.add(rootPath);
            }
        }

        Set<String> resolvedPaths = new LinkedHashSet<>();
        for (String configuredRootPath : configuredRootPaths) {
            resolvedPaths.add(joinHttpRootPath(httpRootPath, configuredRootPath));
        }
        return Set.copyOf(resolvedPaths);
    }

    /**
     * Extracts a named MCP server from a documented per-server configuration
     * property.
     *
     * <p>
     * Default-server properties start directly with a configuration group,
     * whereas named-server properties have the server name before that group.
     * For example, {@code quarkus.mcp.server.tracing.enabled} belongs to the
     * default server, while {@code quarkus.mcp.server.other.tracing.enabled}
     * belongs to the named server {@code other}.
     *
     * <p>
     * Quoted server names are supported, including names containing dots.
     *
     * @return the server name, or {@code null} when the property is not a
     *         recognized per-server property
     */
    static String extractNamedServerName(String propertyName) {
        if (propertyName == null || !propertyName.startsWith(ROOT_PATH_PROPERTY_PREFIX)) {
            return null;
        }

        String propertyPath = propertyName.substring(ROOT_PATH_PROPERTY_PREFIX.length());
        int serverNameEnd = Integer.MAX_VALUE;

        // A group must be preceded by the server-name segment. This prevents
        // default-server properties such as "http.root-path" from being
        // mistaken for a named server.
        for (String configGroup : SERVER_CONFIG_GROUPS) {
            String marker = "." + configGroup + ".";
            int groupStart = propertyPath.indexOf(marker);
            if (groupStart > 0 && groupStart < serverNameEnd) {
                serverNameEnd = groupStart;
            }
        }

        // Named-server scalar properties have no following group segment.
        for (String configProperty : SERVER_CONFIG_PROPERTIES) {
            String suffix = "." + configProperty;
            if (propertyPath.endsWith(suffix)) {
                int propertyStart = propertyPath.length() - suffix.length();
                if (propertyStart > 0 && propertyStart < serverNameEnd) {
                    serverNameEnd = propertyStart;
                }
            }
        }

        if (serverNameEnd == Integer.MAX_VALUE) {
            return null;
        }

        String serverName = propertyPath.substring(0, serverNameEnd);

        // Config property names may retain quoted or escaped-quoted map keys.
        if (serverName.startsWith("\\\"") && serverName.endsWith("\\\"")) {
            // An escaped quote consists of two characters: backslash and quote.
            if (serverName.length() <= 4) {
                return null;
            }
            serverName = serverName.substring(2, serverName.length() - 2);
        } else if (serverName.length() >= 2
                && serverName.startsWith("\"")
                && serverName.endsWith("\"")) {
            serverName = serverName.substring(1, serverName.length() - 1);
        }

        return serverName.isBlank() ? null : serverName;
    }

    private static boolean isHttpTransportEnabled(Config config, String propertyName) {
        return config.getOptionalValue(propertyName, Boolean.class).orElse(true);
    }

    private static String joinHttpRootPath(String httpRootPath, String mcpRootPath) {
        String httpRoot = normalizePath(httpRootPath);
        String mcpRoot = normalizePath(mcpRootPath);
        if ("/".equals(httpRoot)) {
            return mcpRoot;
        }
        if ("/".equals(mcpRoot)) {
            return httpRoot;
        }
        return httpRoot + mcpRoot;
    }

    private static String appendPath(String rootPath, String segment) {
        return "/".equals(rootPath) ? "/" + segment : rootPath + "/" + segment;
    }

    private static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        String normalized = path.trim();
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        while (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
