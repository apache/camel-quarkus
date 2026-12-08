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
package org.apache.camel.quarkus.component.mcp.server.it;

import java.util.Map;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the Origin policy against the running Quarkus HTTP server and MCP endpoints. */
@QuarkusTest
@TestProfile(McpServerOriginAllowListTest.CustomOrigins.class)
class McpServerOriginAllowListTest {

    private static final String INITIALIZE_REQUEST = "{\"jsonrpc\":\"2.0\",\"id\":1,"
            + "\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\","
            + "\"capabilities\":{},\"clientInfo\":{\"name\":\"origin-allow-list-test\",\"version\":\"1\"}}}";

    private static final String UNTRUSTED_ORIGIN = "https://untrusted.example.com";

    @Test
    void configuredOriginIsAcceptedAfterCaseAndDefaultPortNormalization() {
        assertThat(postInitialize("/mcp", "HTTPS://APP.EXAMPLE.COM:443")).isEqualTo(200);
    }

    @Test
    void exactConfiguredOriginIsAccepted() {
        assertThat(postInitialize("/mcp", "http://localhost:3000")).isEqualTo(200);
    }

    @Test
    void wildcardPortAcceptsAnExplicitPort() {
        assertThat(postInitialize("/mcp", "https://localhost:6274")).isEqualTo(200);
    }

    @Test
    void wildcardPortAlsoAcceptsThePortlessOrigin() {
        assertThat(postInitialize("/mcp", "https://localhost")).isEqualTo(200);
    }

    @Test
    void configuredListReplacesLoopbackDefaults() {
        assertThat(postInitialize("/mcp", "http://localhost:6274")).isEqualTo(403);
        assertThat(postInitialize("/mcp", "http://127.0.0.1:6274")).isEqualTo(403);
    }

    @Test
    void unlistedExternalOriginIsRejected() {
        assertThat(postInitialize("/mcp", UNTRUSTED_ORIGIN)).isEqualTo(403);
    }

    @Test
    void malformedOriginIsRejected() {
        assertThat(postInitialize("/mcp", "https://app.example.com/path")).isEqualTo(403);
        assertThat(postInitialize("/mcp", "not-an-origin")).isEqualTo(403);
        assertThat(postInitialize("/mcp", "*")).isEqualTo(403);
        assertThat(postInitialize("/mcp", "null")).isEqualTo(403);
    }

    @Test
    void requestWithoutOriginHeaderIsAccepted() {
        assertThat(postInitialize("/mcp", null)).isEqualTo(200);
    }

    @Test
    void streamableHttpSseAndMessageEndpointsAreAllProtected() {
        assertThat(get("/mcp/sse", UNTRUSTED_ORIGIN)).isEqualTo(403);
        assertThat(get("/mcp/messages/test-session", UNTRUSTED_ORIGIN)).isEqualTo(403);
        assertThat(delete("/mcp", UNTRUSTED_ORIGIN)).isEqualTo(403);
    }

    @Test
    void namedMcpServerEndpointIsProtected() {
        assertThat(postInitialize("/other-mcp", UNTRUSTED_ORIGIN)).isEqualTo(403);
        assertThat(postInitialize("/other-mcp", "https://app.example.com")).isEqualTo(200);
    }

    @Test
    void originFilterDoesNotRejectUnrelatedApplicationPaths() {
        int status = get("/not-an-mcp-endpoint", UNTRUSTED_ORIGIN);
        assertThat(status).isNotEqualTo(403);
    }

    @Test
    void endpointMatchingUsesPathBoundaries() {
        int status = get("/mcp-not-an-endpoint", UNTRUSTED_ORIGIN);
        assertThat(status).isNotEqualTo(403);
    }

    private static int postInitialize(String path, String origin) {
        var request = RestAssured.given()
                .header("Accept", "application/json, text/event-stream")
                .contentType("application/json")
                .body(INITIALIZE_REQUEST);
        if (origin != null) {
            request.header("Origin", origin);
        }
        return request.post(path).statusCode();
    }

    private static int get(String path, String origin) {
        return RestAssured.given()
                .header("Origin", origin)
                .when()
                .get(path)
                .statusCode();
    }

    private static int delete(String path, String origin) {
        return RestAssured.given()
                .header("Origin", origin)
                .when()
                .delete(path)
                .statusCode();
    }

    public static class CustomOrigins implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.http.host", "0.0.0.0",
                    "quarkus.camel.mcp-server.allowed-origins",
                    "https://App.Example.com:443/,http://localhost:3000,https://localhost:*",
                    // Camel Quarkus owns Origin validation on all MCP paths. Disable the
                    // separate Quarkiverse loopback-only check so it cannot overrule the list.
                    "quarkus.mcp.server.http.dns-rebinding-check.enabled", "false",
                    "quarkus.mcp.server.other.http.dns-rebinding-check.enabled", "false");
        }
    }
}
