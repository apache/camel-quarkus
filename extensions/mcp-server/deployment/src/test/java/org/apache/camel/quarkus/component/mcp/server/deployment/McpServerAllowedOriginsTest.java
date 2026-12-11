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

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Origin validation must not depend on the HTTP bind address. A non-loopback bind used to skip the
 * quarkus-mcp-server check entirely, so any Origin could call the MCP endpoint.
 */
class McpServerAllowedOriginsTest {

    private static final String INITIALIZE_REQUEST = "{\"jsonrpc\":\"2.0\",\"id\":1,"
            + "\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\","
            + "\"capabilities\":{},\"clientInfo\":{\"name\":\"camel-quarkus-origins-test\",\"version\":\"1\"}}}";

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .overrideConfigKey("quarkus.http.host", "0.0.0.0")
            // scheme and host case, and the default https port, are normalized
            .overrideConfigKey("quarkus.camel.mcp-server.allowed-origins",
                    "https://App.Example.com:443,http://localhost:*");

    @Test
    void disallowedOriginIsRejectedWhenBoundToAllInterfaces() {
        Response response = post("https://evil.example.com");

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.statusLine()).endsWith(" 403 Invalid origin");
    }

    @Test
    void configuredOriginIsAccepted() {
        assertThat(post("https://app.example.com").statusCode()).isEqualTo(200);
    }

    @Test
    void requestOriginIsNormalized() {
        assertThat(post("HTTPS://APP.EXAMPLE.COM:443").statusCode()).isEqualTo(200);
    }

    @Test
    void configuredWildcardPortIsAccepted() {
        assertThat(post("http://localhost:4321").statusCode()).isEqualTo(200);
    }

    @Test
    void originWithAnUnlistedPortIsRejected() {
        assertThat(post("https://app.example.com:8443").statusCode()).isEqualTo(403);
    }

    @Test
    void requestWithoutOriginIsAccepted() {
        assertThat(post(null).statusCode()).isEqualTo(200);
    }

    @Test
    void disallowedOriginIsRejectedOnSseEndpoint() {
        Response response = given().header("Origin", "https://other.example.com")
                .accept("text/event-stream")
                .get("/mcp/sse");

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.statusLine()).endsWith(" 403 Invalid origin");
    }

    @Test
    void nonMcpPathIsNotChecked() {
        assertThat(given().header("Origin", "https://evil.example.com")
                .get("/not-an-mcp-endpoint")
                .statusCode()).isEqualTo(404);
    }

    private static Response post(String origin) {
        var request = given()
                .contentType("application/json")
                .header("Accept", "application/json, text/event-stream")
                .body(INITIALIZE_REQUEST);
        if (origin != null) {
            request.header("Origin", origin);
        }
        return request.post("/mcp");
    }
}
