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

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import io.quarkiverse.mcp.server.test.McpAssured;
import io.quarkiverse.mcp.server.test.McpAssured.McpStreamableTestClient;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.DisabledOnIntegrationTest;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.RestAssured;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises a real Keycloak/OIDC identity through MCP and into a Camel tool route. */
@QuarkusTest
@QuarkusTestResource(value = McpServerKeycloakTestResource.class, restrictToAnnotatedClass = true)
@TestProfile(McpServerOAuthTest.AllowedOriginsProfile.class)
class McpServerOAuthTest {

    private static final String INITIALIZE_REQUEST = "{\"jsonrpc\":\"2.0\",\"id\":1,"
            + "\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\","
            + "\"capabilities\":{},\"clientInfo\":{\"name\":\"camel-quarkus-keycloak-test\",\"version\":\"1\"}}}";

    @Test
    void anonymousMcpRequestIsRejected() {
        postInitialize(null, 401, false);
    }

    @Test
    void invalidBearerTokenIsRejected() {
        postInitialize("not-a-valid-keycloak-token", 401, false);
    }

    @Test
    void expiredKeycloakIssuedTokenIsRejected() throws Exception {
        int originalLifespan = setAccessTokenLifespan(1);
        try {
            String token = accessToken();
            // Allow for whole-second exp timestamps and clock granularity.
            Thread.sleep(2500);
            postInitialize(token, 401, false);
        } finally {
            setAccessTokenLifespan(originalLifespan);
        }
    }

    @Test
    void tokenSignedByAnUntrustedKeyIsRejected() throws Exception {
        String token = jwtSignedByUntrustedKey();
        postInitialize(token, 401, false);
    }

    @Test
    void tokenFromAnotherRealmIssuerIsRejected() {
        String token = accessToken(
                "mcp-untrusted", "mcp-test-client", "mcp-test-secret", "alice", "alice-password");
        postInitialize(token, 401, false);
    }

    @Test
    void tokenWithWrongAudienceIsRejected() {
        String token = accessToken(
                "mcp", "mcp-other-client", "mcp-other-secret", "alice", "alice-password");
        postInitialize(token, 401, false);
    }

    @Test
    void roleRestrictedToolAllowsOperatorAndRejectsOrdinaryUser() {
        McpStreamableTestClient operator = authenticatedClient(accessToken());
        try {
            operator.when()
                    .toolsCall("operator_only", Map.of(), response -> {
                        assertThat(response.isError()).isFalse();
                        assertThat(textOf(response)).isEqualTo("authorized");
                    })
                    .thenAssertResults();
        } finally {
            operator.disconnect();
        }

        McpStreamableTestClient ordinaryUser = authenticatedClient(
                accessToken("mcp", "mcp-test-client", "mcp-test-secret", "bob", "bob-password"));
        try {
            ordinaryUser.when()
                    .toolsCall("operator_only", Map.of(), response -> {
                        assertThat(response.isError()).isTrue();
                        assertThat(textOf(response)).isEqualTo("Tool execution failed");
                    })
                    .thenAssertResults();
        } finally {
            ordinaryUser.disconnect();
        }
    }

    @Test
    @DisabledOnIntegrationTest("Native integration tests run the application in a separate process")
    void bearerTokenIsNotWrittenToApplicationLogs() {
        String token = accessToken();
        StringBuilder captured = new StringBuilder();
        Logger rootLogger = Logger.getLogger("");
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record == null) {
                    return;
                }

                captured.append(record.getMessage()).append(' ');

                Object[] parameters = record.getParameters();
                if (parameters != null) {
                    for (Object parameter : parameters) {
                        captured.append(String.valueOf(parameter)).append(' ');
                    }
                }

                Throwable thrown = record.getThrown();
                if (thrown != null) {
                    captured.append(thrown).append(' ');
                    if (thrown.getMessage() != null) {
                        captured.append(thrown.getMessage()).append(' ');
                    }
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };

        McpStreamableTestClient client = null;
        rootLogger.addHandler(handler);
        try {
            client = authenticatedClient(token);
            client.when()
                    .toolsCall("whooauth", Map.of(), response -> {
                        assertThat(response.isError()).isFalse();
                        assertThat(textOf(response)).contains("alice").doesNotContain(token);
                    })
                    .thenAssertResults();
        } finally {
            try {
                if (client != null) {
                    client.disconnect();
                }
            } finally {
                rootLogger.removeHandler(handler);
            }
        }

        assertThat(captured.toString()).doesNotContain(token);
    }

    @Test
    void protectedResourceMetadataIsPublished() {
        String issuer = keycloakIssuer();
        String metadata = RestAssured.get("/.well-known/oauth-protected-resource")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        assertThat(metadata).contains("authorization_servers").contains(issuer);
    }

    // This exercises the Camel Quarkus Origin allow-list before the Quarkiverse MCP endpoint handler.
    @Test
    void untrustedOriginIsRejectedEvenWithValidBearerToken() {
        postInitialize(accessToken(), 403, true);
    }

    @Test
    void configuredExternalOriginIsAcceptedWithValidBearerToken() {
        String token = accessToken();
        var response = RestAssured.given()
                .header("Accept", "application/json, text/event-stream")
                .contentType("application/json")
                .header("Authorization", "Bearer " + token)
                .header("Origin", "https://trusted.example.com")
                .body(INITIALIZE_REQUEST)
                .post("/mcp");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.asString()).doesNotContain(token);
    }

    @Test
    void validKeycloakBearerTokenPropagatesIdentityIntoCamelMcpRequests() {
        String token = accessToken();
        McpStreamableTestClient client = authenticatedClient(token);

        try {
            client.when()
                    .toolsCall("whoami", Map.of(), response -> {
                        String content = textOf(response);
                        assertThat(content).startsWith("alice|alice|").contains("mcp-operator");
                    })
                    .toolsCall("whooauth", Map.of(), response -> {
                        String[] context = textOf(response).split("\\|", -1);
                        assertThat(context).hasSize(5);
                        assertThat(context[0]).isNotBlank();
                        assertThat(context[1]).contains("profile").doesNotContain("\"");
                        assertThat(context[2]).isEqualTo("alice");
                        assertThat(context[3]).isEqualTo("false"); // raw_token must not enter exchange properties
                        assertThat(context[4]).isEqualTo("true"); // JSON-P realm_access is exposed as a Java Map
                    })
                    .resourcesRead("camel:///oauth/identity", response -> {
                        assertThat(response.contents()).hasSize(1);
                        assertThat(response.contents().get(0).asText().text())
                                .startsWith("alice|alice|").contains("mcp-operator");
                    })
                    .resourcesRead("crm://oauth-callers/42", response -> {
                        String content = response.contents().get(0).asText().text();
                        assertThat(content).startsWith("alice|alice|")
                                .contains("mcp-operator").endsWith("|42");
                    })
                    .promptsGet("oauth_identity", Map.of(), response -> {
                        assertThat(response.messages()).hasSize(1);
                        assertThat(response.messages().get(0).content().asText().text())
                                .startsWith("alice|alice|").contains("mcp-operator");
                    })
                    .thenAssertResults();
        } finally {
            client.disconnect();
        }
    }

    public static class AllowedOriginsProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.http.host", "0.0.0.0",
                    "quarkus.camel.mcp-server.allowed-origins", "https://trusted.example.com",
                    "quarkus.mcp.server.http.dns-rebinding-check.enabled", "false");
        }
    }

    private static String keycloakIssuer() {
        String issuer = System.getProperty(McpServerKeycloakTestResource.ISSUER_PROPERTY);
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalStateException("Keycloak issuer system property was not set by the test resource");
        }
        return issuer;
    }

    private static String accessToken() {
        return accessToken("mcp", "mcp-test-client", "mcp-test-secret", "alice", "alice-password");
    }

    private static String accessToken(
            String realm, String clientId, String clientSecret, String username, String password) {
        return RestAssured.given()
                .contentType("application/x-www-form-urlencoded")
                .formParam("grant_type", "password")
                .formParam("client_id", clientId)
                .formParam("client_secret", clientSecret)
                .formParam("username", username)
                .formParam("password", password)
                .post(keycloakBaseUrl() + "/realms/" + realm + "/protocol/openid-connect/token")
                .then()
                .statusCode(200)
                .extract()
                .path("access_token");
    }

    private static McpStreamableTestClient authenticatedClient(String token) {
        int port = ConfigProvider.getConfig().getValue("quarkus.http.test-port", Integer.class);
        return McpAssured.newStreamableClient()
                .setBaseUri(URI.create("http://localhost:%d".formatted(port)))
                .setBearerToken(token)
                .build()
                .connect();
    }

    private static String keycloakBaseUrl() {
        String url = System.getProperty(McpServerKeycloakTestResource.SERVER_URL_PROPERTY);
        if (url == null || url.isBlank()) {
            throw new IllegalStateException("Keycloak server URL property was not set");
        }
        return url;
    }

    private static String adminAccessToken() {
        return RestAssured.given()
                .contentType("application/x-www-form-urlencoded")
                .formParam("grant_type", "password")
                .formParam("client_id", "admin-cli")
                .formParam("username", "admin")
                .formParam("password", "admin")
                .post(keycloakBaseUrl() + "/realms/master/protocol/openid-connect/token")
                .then()
                .statusCode(200)
                .extract()
                .path("access_token");
    }

    @SuppressWarnings("unchecked")
    private static int setAccessTokenLifespan(int seconds) {
        String adminToken = adminAccessToken();
        Map<String, Object> realm = new LinkedHashMap<>(
                RestAssured.given()
                        .auth().oauth2(adminToken)
                        .get(keycloakBaseUrl() + "/admin/realms/mcp")
                        .then()
                        .statusCode(200)
                        .extract()
                        .as(Map.class));

        int previous = ((Number) realm.get("accessTokenLifespan")).intValue();
        realm.put("accessTokenLifespan", seconds);

        RestAssured.given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(realm)
                .put(keycloakBaseUrl() + "/admin/realms/mcp")
                .then()
                .statusCode(204);
        return previous;
    }

    private static String jwtSignedByUntrustedKey() throws Exception {
        long now = System.currentTimeMillis() / 1000;
        String header = base64Url(
                "{\"alg\":\"RS256\",\"typ\":\"JWT\",\"kid\":\"not-a-keycloak-key\"}");
        String payload = base64Url(
                "{\"iss\":\"" + keycloakIssuer() + "\","
                        + "\"aud\":\"mcp-test-client\","
                        + "\"sub\":\"forged-subject\","
                        + "\"preferred_username\":\"forged\","
                        + "\"iat\":" + now + ","
                        + "\"exp\":" + (now + 120) + ","
                        + "\"scope\":\"profile\"}");

        String signingInput = header + "." + payload;
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var pair = generator.generateKeyPair();

        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(pair.getPrivate());
        signer.update(signingInput.getBytes(StandardCharsets.US_ASCII));

        return signingInput + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
    }

    private static String base64Url(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static void postInitialize(String token, int expectedStatus, boolean untrustedOrigin) {
        var request = RestAssured.given()
                .header("Accept", "application/json, text/event-stream")
                .contentType("application/json")
                .body(INITIALIZE_REQUEST);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (untrustedOrigin) {
            // Keep Host bound to the real localhost destination; only Origin is hostile.
            request.header("Origin", "http://evil.example.com");
        }
        var response = request.post("/mcp");
        assertThat(response.statusCode()).isEqualTo(expectedStatus);
        if (token != null) {
            assertThat(response.asString()).doesNotContain(token);
        }
        if (untrustedOrigin) {
            assertThat(response.asString()).isEqualTo("Origin not allowed");
        }
    }

    private static String textOf(ToolResponse response) {
        return response.content().stream()
                .filter(TextContent.class::isInstance)
                .map(content -> ((TextContent) content).text())
                .collect(Collectors.joining());
    }
}
