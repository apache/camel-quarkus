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
package org.apache.camel.quarkus.core.deployment.devui;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import io.quarkus.devui.tests.DevUIJsonRPCTest;
import io.quarkus.test.QuarkusDevModeTest;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.apache.camel.builder.RouteBuilder;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CamelQuarkusCoreDevUITraceTest extends DevUIJsonRPCTest {
    @RegisterExtension
    static final QuarkusDevModeTest CONFIG = new QuarkusDevModeTest()
            .withApplicationRoot(jar -> jar
                    .addClass(TracedRoute.class)
                    .addAsResource(new StringAsset("camel.trace.bodyMaxChars=20"), "application.properties"));

    public CamelQuarkusCoreDevUITraceTest() {
        super("org.apache.camel.quarkus.camel-quarkus-core");
    }

    @Test
    void traceCanBeToggledAndDumped() throws Exception {
        // Dev mode puts the tracer on standby, so it can be turned on at runtime
        JsonObject status = trace(Map.of());
        assertTrue(status.getBoolean("standby"));
        assertFalse(status.getBoolean("enabled"));
        assertEquals(20, status.getInteger("bodyMaxChars"));

        // Values other than true and false are stripped, so they do not change the state
        assertFalse(trace(Map.of("enabled", "maybe")).getBoolean("enabled"));

        assertTrue(trace(Map.of("enabled", "true")).getBoolean("enabled"));
        try {
            List<JsonObject> events = await().atMost(Duration.ofSeconds(10)).until(
                    () -> traces(trace(Map.of("dump", "true"))),
                    traces -> traces.stream().anyMatch(event -> event.getBoolean("last")));

            assertTrue(events.stream().allMatch(event -> "traced".equals(event.getString("routeId"))));
            JsonObject message = events.stream()
                    .map(event -> event.getJsonObject("message"))
                    .filter(m -> m.getJsonObject("body").getString("value", "").startsWith("01234567890123456789"))
                    .findFirst()
                    .orElseThrow();
            assertTrue(message.getJsonObject("body").getString("value").contains("Body clipped after 20 chars"));
            assertTrue(containsKey(message.getJsonArray("headers"), "greeting"));
            assertTrue(containsKey(message.getJsonArray("exchangeVariables"), "colour"));
        } finally {
            assertFalse(trace(Map.of("enabled", "false")).getBoolean("enabled"));
        }
    }

    @Test
    void messageHistoryIsCapturedWithTracingOnStandby() {
        JsonObject history = await().atMost(Duration.ofSeconds(10)).until(
                () -> console("message-history", Map.of()),
                json -> json.getJsonArray("traces") != null && !json.getJsonArray("traces").isEmpty());

        assertEquals("camel-1", history.getString("name"));
        List<JsonObject> events = traces(history);
        assertTrue(events.stream().allMatch(event -> "traced".equals(event.getString("routeId"))));
        assertTrue(events.stream().anyMatch(event -> event.getBoolean("last")));
    }

    private JsonObject trace(Map<String, Object> options) throws Exception {
        return console("trace", options);
    }

    private JsonObject console(String id, Map<String, Object> options) throws Exception {
        String result = super.executeJsonRPCMethod(String.class, "getConsoleJSON", Map.of("id", id, "options", options));
        return (JsonObject) Json.decodeValue(result);
    }

    private static List<JsonObject> traces(JsonObject console) {
        JsonArray traces = console.getJsonArray("traces");
        if (traces == null) {
            return List.of();
        }
        return traces.stream().map(JsonObject.class::cast).toList();
    }

    private static boolean containsKey(JsonArray entries, String key) {
        return entries != null && entries.stream()
                .map(JsonObject.class::cast)
                .anyMatch(entry -> key.equals(entry.getString("key")));
    }

    public static class TracedRoute extends RouteBuilder {
        // Longer than camel.trace.bodyMaxChars, so the tracer clips it
        static final String BODY = "0123456789".repeat(10);

        @Override
        public void configure() {
            from("timer:trace?period=200")
                    .routeId("traced")
                    .setHeader("greeting", constant("hello"))
                    .setVariable("colour", constant("blue"))
                    .setBody(constant(BODY)).id("body")
                    .log("${body}");
        }
    }
}
