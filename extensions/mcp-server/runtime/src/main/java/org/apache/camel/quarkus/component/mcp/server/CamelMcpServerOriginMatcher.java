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

import org.apache.camel.component.mcp.server.McpServerOrigins;

/**
 * Applies the MCP server Origin allow-list semantics shared with Camel Main.
 *
 * <p>
 * A missing Origin header is accepted for non-browser MCP clients. A missing
 * configuration defaults to loopback origins only. A configured list replaces
 * those defaults. Entries are parsed and normalized by camel-mcp-server-api.
 */
final class CamelMcpServerOriginMatcher {

    private static final List<String> DEFAULT_ALLOWED_ORIGINS = List.of(
            "http://localhost:*", "https://localhost:*",
            "http://127.0.0.1:*", "https://127.0.0.1:*",
            "http://[::1]:*", "https://[::1]:*");

    private final List<String> allowedOrigins;

    CamelMcpServerOriginMatcher(String configuredAllowedOrigins) {
        List<String> parsed = McpServerOrigins.parseAllowedOrigins(configuredAllowedOrigins);
        this.allowedOrigins = parsed == null ? DEFAULT_ALLOWED_ORIGINS : List.copyOf(parsed);
    }

    boolean isAllowed(String origin) {
        if (origin == null || origin.isBlank()) {
            return true;
        }

        String normalizedOrigin = McpServerOrigins.normalizeOrigin(origin);
        for (String allowedOrigin : allowedOrigins) {
            if (matches(allowedOrigin, normalizedOrigin)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matches(String allowedOrigin, String actualOrigin) {
        if (allowedOrigin.equals(actualOrigin)) {
            return true;
        }
        if (!allowedOrigin.endsWith(":*")) {
            return false;
        }

        // Match both an origin with no explicit port and one with a valid port,
        // following DefaultServerTransportSecurityValidator used by Camel Main.
        String originWithoutWildcardPort = allowedOrigin.substring(0, allowedOrigin.length() - 2);
        if (originWithoutWildcardPort.equals(actualOrigin)) {
            return true;
        }

        String portPrefix = originWithoutWildcardPort + ":";
        if (!actualOrigin.startsWith(portPrefix)) {
            return false;
        }
        return isValidPort(actualOrigin.substring(portPrefix.length()));
    }

    private static boolean isValidPort(String value) {
        if (value.isEmpty() || value.length() > 5) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        try {
            int port = Integer.parseInt(value);
            return port >= 1 && port <= 65535;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
