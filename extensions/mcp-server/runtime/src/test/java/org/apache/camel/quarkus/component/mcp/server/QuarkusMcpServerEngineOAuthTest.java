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
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuarkusMcpServerEngineOAuthTest {

    @Test
    void readsScopeAndScpAndUnwrapsJsonStringArrayValues() {
        Map<String, Object> claims = Map.of(
                "scope", QuarkusMcpServerJwtHelper.normalizeJsonClaim(new JsonValue("[\"orders.read\",\"orders.write\"]")),
                "scp", QuarkusMcpServerJwtHelper.normalizeJsonClaim(new JsonValue("\"orders.write inventory.read\"")));

        assertThat(QuarkusMcpServerJwtHelper.oauthScopes(claims))
                .containsExactly("orders.read", "orders.write", "inventory.read");
    }

    @Test
    void normalizesNestedJsonObjectsAndArraysToJavaCollections() {
        Object normalized = QuarkusMcpServerJwtHelper.normalizeJsonClaim(
                new JsonValue("{\"realm_access\":{\"roles\":[\"admin\",\"operator\"]},\"enabled\":true}"));

        assertThat(normalized).isInstanceOf(Map.class);
        Map<?, ?> claims = (Map<?, ?>) normalized;
        assertThat(claims.get("realm_access")).isInstanceOf(Map.class);
        Map<?, ?> realmAccess = (Map<?, ?>) claims.get("realm_access");
        assertThat(realmAccess.get("roles")).isInstanceOf(List.class);
        assertThat((Object) realmAccess.get("roles")).isEqualTo(List.of("admin", "operator"));
        assertThat(claims.get("enabled")).isEqualTo(true);
    }

    @Test
    void rejectsMalformedResourceTemplates() {
        assertThatThrownBy(() -> QuarkusMcpServerEngine.validateQuarkusResourceTemplate(
                "crm://customers/{id"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unclosed");

        assertThatThrownBy(() -> QuarkusMcpServerEngine.validateQuarkusResourceTemplate(
                "crm://customers/id}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unmatched");

        assertThatThrownBy(() -> QuarkusMcpServerEngine.validateQuarkusResourceTemplate(
                "crm://customers/{customer.id}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("variable names");

        assertThatThrownBy(() -> QuarkusMcpServerEngine.validateQuarkusResourceTemplate(
                "crm://api.example.com/customers/{id}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("regular-expression metacharacter");
    }

    /** Represents the JSON-P toString() contract without coupling the extension test to a JSON-P implementation. */
    private record JsonValue(String json) {
        @Override
        public String toString() {
            return json;
        }
    }
}
