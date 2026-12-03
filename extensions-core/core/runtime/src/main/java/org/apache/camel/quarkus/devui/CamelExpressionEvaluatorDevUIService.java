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
package org.apache.camel.quarkus.devui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.smallrye.common.annotation.Blocking;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.CamelContext;
import org.apache.camel.catalog.RuntimeCamelCatalog;
import org.apache.camel.catalog.impl.AbstractCamelCatalog;
import org.apache.camel.console.DevConsole;
import org.apache.camel.console.DevConsoleRegistry;
import org.apache.camel.support.PluginHelper;
import org.apache.camel.util.CaseInsensitiveMap;
import org.apache.camel.util.json.JsonArray;
import org.apache.camel.util.json.JsonObject;
import org.apache.camel.util.json.Jsoner;

/**
 * Dev UI service backing the expression evaluator page. It wraps the Camel {@code eval-language} dev console.
 * <p>
 * Evaluating an expression runs code with full application privileges, so this service is registered only in dev mode.
 * It has no logger and never throws, since submitted expressions, inputs and results may contain secrets, and the
 * Dev UI JSON-RPC layer logs exceptions thrown by its methods.
 */
@ApplicationScoped
public class CamelExpressionEvaluatorDevUIService {
    static final String EVAL_LANGUAGE_CONSOLE_ID = "eval-language";

    private static volatile List<String> LANGUAGES = Collections.emptyList();

    static void setLanguages(List<String> languages) {
        LANGUAGES = List.copyOf(languages);
    }

    /**
     * Gets the languages available in the application.
     *
     * @return JSON String with the key {@code languages}
     */
    @Blocking
    public String getEvaluatorInfo() {
        JsonObject info = new JsonObject();
        info.put("languages", new JsonArray(LANGUAGES));
        return info.toJson();
    }

    /**
     * Gets the Simple language functions: the built-in ones from the Camel catalog, with their syntax and description, and
     * the names of the custom functions registered in the application.
     *
     * @return JSON String with the keys {@code functions} and {@code customFunctions}
     */
    @Blocking
    public String getSimpleFunctions() {
        JsonObject response = new JsonObject();
        JsonArray functions = new JsonArray();
        JsonArray customFunctions = new JsonArray();
        response.put("functions", functions);
        response.put("customFunctions", customFunctions);

        try {
            CamelContext camelContext = getCamelContext();
            if (camelContext == null) {
                return response.toJson();
            }

            RuntimeCamelCatalog catalog = camelContext.getCamelContextExtension()
                    .getContextPlugin(RuntimeCamelCatalog.class);
            // The language schemas are part of the full catalog implementation, not the RuntimeCamelCatalog interface
            String json = catalog instanceof AbstractCamelCatalog fullCatalog ? fullCatalog.languageJSonSchema("simple") : null;
            if (json != null && Jsoner.deserialize(json) instanceof JsonObject schema
                    && schema.get("functions") instanceof JsonObject catalogFunctions) {
                for (Map.Entry<String, Object> entry : catalogFunctions.entrySet()) {
                    if (entry.getValue() instanceof JsonObject function && !function.getBooleanOrDefault("deprecated", false)) {
                        JsonObject item = new JsonObject();
                        item.put("syntax", function.getStringOrDefault("prefix", "${") + entry.getKey()
                                + function.getStringOrDefault("suffix", "}"));
                        item.put("displayName", function.getString("displayName"));
                        item.put("group", function.getString("group"));
                        item.put("description", function.getString("description"));
                        item.put("javaType", function.getString("javaType"));
                        functions.add(item);
                    }
                }
            }

            List<String> custom = new ArrayList<>(
                    PluginHelper.getSimpleFunctionRegistry(camelContext).getCustomFunctionNames());
            Collections.sort(custom);
            customFunctions.addAll(custom);
        } catch (Exception e) {
            response.put("error", "Could not read the Simple functions: " + e.getMessage());
        }
        return response.toJson();
    }

    /**
     * Evaluates an expression or predicate against a sample message, using the Camel {@code eval-language} dev console.
     *
     * @param  language   The language name
     * @param  expression The expression or predicate text
     * @param  predicate  Whether to evaluate as a predicate
     * @param  body       Optional message body
     * @param  headers    Optional message headers
     * @param  variables  Optional exchange variables
     * @param  resultType Optional class name of the result type, passed to the language as in a route
     * @return            JSON String representation of the eval-language console response
     */
    @Blocking
    public String evaluateExpression(
            String language,
            String expression,
            boolean predicate,
            String body,
            Map<String, String> headers,
            Map<String, String> variables,
            String resultType) {
        try {
            if (expression == null || expression.isBlank()) {
                return failure("IllegalArgumentException", "The expression must not be blank");
            }

            DevConsole console = getEvalLanguageConsole();
            if (console == null) {
                return failure("IllegalStateException", "The Camel eval-language dev console is not available");
            }

            Map<String, Object> options = new HashMap<>();
            options.put("language", language);
            options.put("template", expression);
            options.put("predicate", predicate);
            if (body != null && !body.isEmpty()) {
                options.put("body", body);
            }
            if (headers != null && !headers.isEmpty()) {
                // Match how message headers behave in a route, where header names are case-insensitive
                options.put("headers", new CaseInsensitiveMap(headers));
            }
            if (variables != null && !variables.isEmpty()) {
                options.put("variables", new HashMap<>(variables));
            }
            if (resultType != null && !resultType.isBlank()) {
                options.put("resultType", resultType.strip());
            }

            Object result = console.call(DevConsole.MediaType.JSON, options);
            if (result instanceof JsonObject json) {
                return json.toJson();
            }
            return failure("IllegalStateException", "The Camel eval-language dev console returned no result");
        } catch (Exception e) {
            return failure(e.getClass().getName(), e.getMessage());
        }
    }

    private static CamelContext getCamelContext() {
        ArcContainer container = Arc.container();
        if (container == null) {
            // The app is likely performing a dev mode hot reload, thus the container may be temporarily unavailable
            return null;
        }
        return container.select(CamelContext.class).get();
    }

    private static DevConsole getEvalLanguageConsole() {
        CamelContext camelContext = getCamelContext();
        if (camelContext == null) {
            return null;
        }
        DevConsoleRegistry registry = camelContext.getCamelContextExtension().getContextPlugin(DevConsoleRegistry.class);
        if (registry == null) {
            return null;
        }
        return registry.getConsole(EVAL_LANGUAGE_CONSOLE_ID).orElse(null);
    }

    private static String failure(String type, String message) {
        JsonObject exception = new JsonObject();
        exception.put("type", type);
        exception.put("message", message);
        JsonObject response = new JsonObject();
        response.put("status", "failed");
        response.put("exception", exception);
        return response.toJson();
    }
}
