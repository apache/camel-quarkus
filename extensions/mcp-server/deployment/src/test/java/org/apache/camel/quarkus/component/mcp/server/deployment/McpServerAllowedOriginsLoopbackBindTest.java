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
 * A configured non-loopback origin must be accepted even when the HTTP server binds to a loopback address.
 * quarkus-mcp-server's own DNS-rebinding check would otherwise refuse it.
 */
class McpServerAllowedOriginsLoopbackBindTest {

    private static final String INITIALIZE_REQUEST = "{\"jsonrpc\":\"2.0\",\"id\":1,"
            + "\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\","
            + "\"capabilities\":{},\"clientInfo\":{\"name\":\"camel-quarkus-origins-loopback-test\",\"version\":\"1\"}}}";

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .overrideConfigKey("quarkus.http.root-path", "/gateway")
            .overrideConfigKey("quarkus.camel.mcp-server.allowed-origins", "https://app.example.com")
            .overrideConfigKey("quarkus.mcp.server.other.http.root-path", "/other-mcp")
            .overrideConfigKey("quarkus.mcp.server.\"api.v1\".http.root-path", "/versioned-mcp");

    @Test
    void configuredNonLoopbackOriginIsAcceptedOnLoopbackBind() {
        assertThat(post("/mcp", "https://app.example.com").statusCode()).isEqualTo(200);
    }

    @Test
    void unlistedOriginIsRejectedOnLoopbackBind() {
        assertThat(post("/mcp", "https://evil.example.com").statusCode()).isEqualTo(403);
    }

    @Test
    void namedServerUsesTheSameAllowList() {
        assertThat(post("/other-mcp", "https://app.example.com").statusCode()).isEqualTo(200);
        assertThat(post("/other-mcp", "https://evil.example.com").statusCode()).isEqualTo(403);
    }

    @Test
    void namedServerWithDotUsesTheSameAllowList() {
        assertThat(post("/versioned-mcp", "https://app.example.com").statusCode()).isEqualTo(200);
        assertThat(post("/versioned-mcp", "https://other.example.com").statusCode()).isEqualTo(403);
    }

    private static Response post(String path, String origin) {
        return given()
                .basePath("")
                .contentType("application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("Origin", origin)
                .body(INITIALIZE_REQUEST)
                .post("/gateway" + path);
    }
}
