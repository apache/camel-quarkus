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
package org.apache.camel.quarkus.component.chaos;

import java.util.List;
import java.util.function.BiConsumer;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.smallrye.common.annotation.Blocking;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.CamelContext;
import org.apache.camel.component.chaos.ChaosManager;
import org.apache.camel.util.json.JsonArray;
import org.apache.camel.util.json.JsonObject;

/**
 * Dev UI service to change the chaos rules. It is registered only in dev mode. The rules and their report are read from
 * the Camel {@code chaos} dev console.
 */
@ApplicationScoped
public class CamelChaosDevUIService {
    /**
     * Adds rules separated by {@code ;}. Either all of them are added, or none when one is not valid.
     *
     * @param  rules The rules in their text form
     * @return       JSON String with the keys {@code ids} and {@code warnings}, or {@code error}
     */
    @Blocking
    public String addRules(String rules) {
        return withManager((manager, response) -> {
            List<String> ids = manager.addRules(rules);
            JsonArray warnings = new JsonArray();
            response.put("ids", new JsonArray(ids));
            response.put("warnings", warnings);
            for (String id : ids) {
                try {
                    warnings.addAll(manager.checkRule(id));
                } catch (Exception e) {
                    // The rule is active, so this must not be reported as a failure to add it
                    warnings.add("Rule " + id + " was added, but could not be checked: " + e.getMessage());
                }
            }
        });
    }

    /**
     * Gets the seed of the rules as text, as JavaScript cannot represent every 64-bit number.
     *
     * @return JSON String with the key {@code seed}, or {@code error}
     */
    @Blocking
    public String getSeed() {
        return withManager((manager, response) -> response.put("seed", String.valueOf(manager.report().getSeed())));
    }

    /**
     * Removes a rule.
     *
     * @param  id The id of the rule
     * @return    JSON String with the key {@code removed}, or {@code error}
     */
    @Blocking
    public String removeRule(String id) {
        return withManager((manager, response) -> response.put("removed", manager.removeRule(id)));
    }

    /**
     * Removes all rules. They stay in the report.
     *
     * @return JSON String with the key {@code removed}, or {@code error}
     */
    @Blocking
    public String clearRules() {
        return withManager((manager, response) -> response.put("removed", manager.clearRules()));
    }

    /**
     * Removes all rules and starts a new report.
     *
     * @return JSON String with the key {@code removed}, or {@code error}
     */
    @Blocking
    public String reset() {
        return withManager((manager, response) -> response.put("removed", manager.reset()));
    }

    private static String withManager(BiConsumer<ChaosManager, JsonObject> action) {
        JsonObject response = new JsonObject();
        try {
            // The container can be unavailable while a dev mode reload is in progress
            ArcContainer container = Arc.container();
            CamelContext context = container == null ? null : container.select(CamelContext.class).get();
            ChaosManager manager = context == null ? null : ChaosManager.get(context);
            if (manager == null) {
                boolean started = context != null && context.isStarted();
                response.put("error", started ? "Chaos is off" : "Chaos is not available, the application may be reloading");
            } else {
                action.accept(manager, response);
            }
        } catch (Exception e) {
            response.put("error", e.getMessage() != null ? e.getMessage() : e.getClass().getName());
        }
        return response.toJson();
    }
}
