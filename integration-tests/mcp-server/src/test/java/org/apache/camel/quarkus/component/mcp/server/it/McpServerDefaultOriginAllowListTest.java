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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the loopback-only defaults using the live Quarkus HTTP server. */
@QuarkusTest
@TestProfile(McpServerDefaultOriginAllowListTest.DefaultOrigins.class)
class McpServerDefaultOriginAllowListTest {

    private static final String INITIALIZE_REQUEST = "{\"jsonrpc\":\"2.0\",\"id\":1,"
            + "\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\","
            + "\"capabilities\":{},\"clientInfo\":{\"name\":\"default-origin-test\",\"version\":\"1\"}}}";

    @ParameterizedTest
    @ValueSource(strings = {
            "http://localhost:6274",
            "https://localhost:6274",
            "http://127.0.0.1:6274",
            "https://127.0.0.1:6274",
            "http://[::1]:6274",
            "https://[::1]:6274",
            "http://localhost",
            "https://[::1]"
    })
    void loopbackOriginsAreAllowedByDefault(String origin) {
        assertThat(postInitialize(origin)).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://example.com",
            "http://192.168.1.10:6274",
            "https://127.0.0.2:6274",
            "https://localhost.example.com",
            "file://localhost",
            "null"
    })
    void nonLoopbackOriginsAreRejectedByDefault(String origin) {
        assertThat(postInitialize(origin)).isEqualTo(403);
    }

    @Test
    void missingOriginHeaderIsAllowedForNonBrowserClients() {
        assertThat(postInitialize(null)).isEqualTo(200);
    }

    private static int postInitialize(String origin) {
        var request = RestAssured.given()
                .header("Accept", "application/json, text/event-stream")
                .contentType("application/json")
                .body(INITIALIZE_REQUEST);
        if (origin != null) {
            request.header("Origin", origin);
        }
        return request.post("/mcp").statusCode();
    }

    public static class DefaultOrigins implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.http.host", "0.0.0.0",
                    "quarkus.camel.mcp-server.allowed-origins", "",
                    // Let the Camel Quarkus filter be the single Origin policy under test.
                    "quarkus.mcp.server.http.dns-rebinding-check.enabled", "false",
                    "quarkus.mcp.server.other.http.dns-rebinding-check.enabled", "false");
        }
    }
}
