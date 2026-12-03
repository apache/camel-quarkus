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
package org.apache.camel.quarkus.component.chaos.deployment.devui;

import java.util.Map;

import io.quarkus.devui.tests.DevUIJsonRPCTest;
import io.quarkus.test.QuarkusDevModeTest;
import io.vertx.core.json.JsonObject;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChaosDevUITest extends DevUIJsonRPCTest {
    // JavaScript rounds this number
    static final String SEED = "9007199254740993";

    @RegisterExtension
    static final QuarkusDevModeTest CONFIG = new QuarkusDevModeTest()
            .withApplicationRoot(archive -> archive.addAsResource(
                    new StringAsset("camel.chaos.seed=" + SEED + "\n"), "application.properties"));

    ChaosDevUITest() {
        super("org.apache.camel.quarkus.camel-quarkus-chaos");
    }

    @AfterEach
    void clear() throws Exception {
        call("clearRules", Map.of());
    }

    @Test
    void addAndRemoveRule() throws Exception {
        JsonObject added = call("addRules", Map.of("rules", "endpoint=direct:none error"));
        assertFalse(added.containsKey("error"), added::encode);
        // No endpoint matches the rule
        assertFalse(added.getJsonArray("warnings").isEmpty(), added::encode);
        String id = added.getJsonArray("ids").getString(0);

        assertTrue(call("removeRule", Map.of("id", id)).getBoolean("removed"));
        assertFalse(call("removeRule", Map.of("id", id)).getBoolean("removed"));
    }

    @Test
    void clearRules() throws Exception {
        call("addRules", Map.of("rules", "endpoint=direct:a error; endpoint=direct:b error"));
        assertEquals(2, call("clearRules", Map.of()).getInteger("removed"));
    }

    @Test
    void seedIsText() throws Exception {
        assertEquals(SEED, call("getSeed", Map.of()).getValue("seed"));
    }

    @Test
    void reset() throws Exception {
        call("addRules", Map.of("rules", "endpoint=direct:a error"));
        assertEquals(1, call("reset", Map.of()).getInteger("removed"));
        assertEquals(0, call("reset", Map.of()).getInteger("removed"));
    }

    @Test
    void invalidRuleIsRejected() throws Exception {
        JsonObject result = call("addRules", Map.of("rules", "endpoint=direct:a error exception=com.example.Missing"));
        assertTrue(result.getString("error").contains("com.example.Missing"), result::encode);
    }

    private JsonObject call(String method, Map<String, Object> params) throws Exception {
        return new JsonObject(executeJsonRPCMethod(String.class, method, params));
    }
}
