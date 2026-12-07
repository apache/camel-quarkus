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

import java.security.Principal;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.vertx.core.json.Json;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.eclipse.microprofile.jwt.JsonWebToken;

/**
 * Isolates the optional MicroProfile JWT API from the MCP engine.
 *
 * <p>
 * This class is invoked only when the deployment processor detects
 * {@code JsonWebToken} on the application runtime classpath. It propagates
 * validated claims, never the synthetic {@code raw_token} claim.
 */
final class QuarkusMcpServerJwtHelper {

    private QuarkusMcpServerJwtHelper() {
    }

    static OAuthIdentity fromPrincipal(Principal principal) {
        if (!(principal instanceof JsonWebToken jwt)) {
            return null;
        }

        Map<String, Object> claims = new LinkedHashMap<>();
        Set<String> claimNames = jwt.getClaimNames();

        if (claimNames != null) {
            for (String claimName : claimNames) {
                if (claimName != null && !"raw_token".equals(claimName)) {
                    claims.put(claimName, normalizeJsonClaim(jwt.getClaim(claimName)));
                }
            }
        }

        List<String> scopes = oauthScopes(claims);
        return new OAuthIdentity(
                jwt.getSubject(),
                scopes.isEmpty() ? null : scopes,
                claims.isEmpty() ? null : claims);
    }

    static List<String> oauthScopes(Map<String, Object> claims) {
        Set<String> scopes = new LinkedHashSet<>();
        addScopes(scopes, claims.get("scope"));
        addScopes(scopes, claims.get("scp"));
        return List.copyOf(scopes);
    }

    private static void addScopes(Set<String> scopes, Object claim) {
        if (claim instanceof String scopeString && !scopeString.isBlank()) {
            Arrays.stream(scopeString.trim().split("\\s+"))
                    .filter(scope -> !scope.isBlank())
                    .forEach(scopes::add);
        } else if (claim instanceof Collection<?> values) {
            values.forEach(value -> addScopes(scopes, value));
        }
    }

    /**
     * Converts JSON-P values through their JSON representation and normalizes
     * the decoded Vert.x JSON values into ordinary Java maps and lists.
     */
    static Object normalizeJsonClaim(Object value) {
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof JsonObject object) {
            return normalizeJsonClaim(object.getMap());
        }
        if (value instanceof JsonArray array) {
            return normalizeJsonClaim(array.getList());
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> normalized = new LinkedHashMap<>();
            map.forEach((key, entryValue) -> {
                if (key instanceof String name) {
                    normalized.put(name, normalizeJsonClaim(entryValue));
                }
            });
            return normalized;
        }
        if (value instanceof Collection<?> values) {
            return values.stream().map(QuarkusMcpServerJwtHelper::normalizeJsonClaim).toList();
        }

        try {
            return normalizeJsonClaim(Json.decodeValue(value.toString()));
        } catch (RuntimeException e) {
            // Preserve provider-specific objects, without logging claim contents.
            return value;
        }
    }

    record OAuthIdentity(String subject, List<String> scopes, Map<String, Object> claims) {
    }
}
