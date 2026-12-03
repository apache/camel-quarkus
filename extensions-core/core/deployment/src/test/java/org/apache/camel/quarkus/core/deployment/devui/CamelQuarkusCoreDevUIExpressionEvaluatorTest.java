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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.quarkus.arc.Unremovable;
import io.quarkus.devui.tests.DevUIJsonRPCTest;
import io.quarkus.test.QuarkusDevModeTest;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CamelQuarkusCoreDevUIExpressionEvaluatorTest extends DevUIJsonRPCTest {
    @RegisterExtension
    static final QuarkusDevModeTest CONFIG = new QuarkusDevModeTest()
            .withApplicationRoot(jar -> jar
                    .addClass(Greeter.class)
                    .addAsResource(new StringAsset("greeting=Hello from config\n"), "application.properties"));

    public CamelQuarkusCoreDevUIExpressionEvaluatorTest() {
        super("org.apache.camel.quarkus.camel-quarkus-core");
    }

    @Test
    void evaluatorInfoListsLanguages() throws Exception {
        JsonObject info = (JsonObject) Json.decodeValue(executeJsonRPCMethod(String.class, "getEvaluatorInfo"));
        List<?> languages = info.getJsonArray("languages").getList();
        // bean comes from camel-bean, on the test classpath
        assertTrue(languages.containsAll(List.of("bean", "constant", "header", "simple")), languages::toString);
    }

    @Test
    void simpleExpressionWithMessage() throws Exception {
        JsonObject result = evaluate("simple", "${body} ${header.FOO} ${variable.bar}", false,
                "Hello", Map.of("foo", "header-value"), Map.of("bar", "variable-value"), "");
        assertSuccess("Hello header-value variable-value", result);
    }

    @Test
    void simplePredicate() throws Exception {
        assertSuccess("true", evaluate("simple", "${header.count} > 5", true, "", Map.of("count", "10"), Map.of(), ""));
        assertSuccess("false", evaluate("simple", "${header.count} > 5", true, "", Map.of("count", "1"), Map.of(), ""));
    }

    @Test
    void simpleSyntaxError() throws Exception {
        JsonObject result = evaluate("simple", "${unknownFunctionXyz}", false, "", Map.of(), Map.of(), "");
        assertEquals("failed", result.getString("status"), result::encode);
        JsonObject exception = result.getJsonObject("exception");
        assertTrue(exception.getString("type").endsWith("IllegalSyntaxException"), result::encode);
        assertTrue(exception.getString("message").contains("unknownFunctionXyz"), result::encode);
    }

    @Test
    void simpleEvaluationError() throws Exception {
        JsonObject result = evaluate("simple", "${bean:missingBean}", false, "", Map.of(), Map.of(), "");
        assertEquals("failed", result.getString("status"), result::encode);
        assertTrue(result.getJsonObject("exception").getString("message").contains("missingBean"), result::encode);
    }

    @Test
    void evaluationHasNoRouteContext() throws Exception {
        JsonObject routeId = evaluate("simple", "${routeId}", false, "", Map.of(), Map.of(), "");
        assertEquals("success", routeId.getString("status"), routeId::encode);
        assertFalse(routeId.containsKey("result"), routeId::encode);

        assertSuccess("camel-1", evaluate("simple", "${camelId}", false, "", Map.of(), Map.of(), ""));
    }

    @Test
    void simpleRunsWithApplicationPrivileges() throws Exception {
        assertSuccess("Hello World", evaluate("simple", "${bean:greeter?method=hello}", false,
                "World", Map.of(), Map.of(), ""));
        assertSuccess("WORLD", evaluate("simple", "${body.toUpperCase()}", false, "World", Map.of(), Map.of(), ""));
        assertSuccess("Hello from config", evaluate("simple", "{{greeting}}", false, "", Map.of(), Map.of(), ""));
    }

    @Test
    void otherLanguages() throws Exception {
        assertSuccess("fixed", evaluate("constant", "fixed", false, "", Map.of(), Map.of(), ""));
        assertSuccess("header-value", evaluate("header", "foo", false, "", Map.of("foo", "header-value"), Map.of(), ""));
    }

    @Test
    void resultTypeIsAccepted() throws Exception {
        assertSuccess("Hello", evaluate("simple", "${body}", false, "Hello", Map.of(), Map.of(), "java.lang.String"));
    }

    @Test
    void unknownLanguageFails() throws Exception {
        JsonObject result = evaluate("groovy", "anything", false, "", Map.of(), Map.of(), "");
        assertEquals("failed", result.getString("status"), result::encode);
        assertTrue(result.getJsonObject("exception").getString("type").endsWith("NoSuchLanguageException"), result::encode);
    }

    @Test
    void blankExpressionIsRejected() throws Exception {
        JsonObject result = evaluate("simple", " ", false, "", Map.of(), Map.of(), "");
        assertEquals("failed", result.getString("status"), result::encode);
    }

    @Test
    void evalLanguageConsoleIsNotReachableThroughGenericBridge() throws Exception {
        String result = executeJsonRPCMethod(String.class, "getConsoleJSON",
                Map.of("id", "eval-language", "options", Map.of("template", "${camelId}")));
        assertEquals("{}", result);
    }

    @Test
    void simpleFunctionsComeFromCatalog() throws Exception {
        JsonObject json = (JsonObject) Json.decodeValue(executeJsonRPCMethod(String.class, "getSimpleFunctions"));
        assertFalse(json.containsKey("error"), json::encode);
        JsonObject bodyAs = json.getJsonArray("functions").stream()
                .map(JsonObject.class::cast)
                .filter(fn -> "${bodyAs(type)}".equals(fn.getString("syntax")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("${bodyAs(type)} not found in " + json.encode()));
        assertEquals("core", bodyAs.getString("group"));
        assertFalse(bodyAs.getString("description").isBlank());
        assertTrue(json.getJsonArray("customFunctions").isEmpty(), json::encode);
    }

    private JsonObject evaluate(String language, String expression, boolean predicate, String body,
            Map<String, String> headers, Map<String, String> variables, String resultType) throws Exception {
        Map<String, Object> params = new HashMap<>();
        params.put("language", language);
        params.put("expression", expression);
        params.put("predicate", predicate);
        params.put("body", body);
        params.put("headers", headers);
        params.put("variables", variables);
        params.put("resultType", resultType);
        return (JsonObject) Json.decodeValue(executeJsonRPCMethod(String.class, "evaluateExpression", params));
    }

    private static void assertSuccess(String expected, JsonObject result) {
        assertEquals("success", result.getString("status"), result::encode);
        assertEquals(expected, result.getString("result"), result::encode);
    }

    @Named("greeter")
    @ApplicationScoped
    @Unremovable
    public static class Greeter {
        public String hello(String name) {
            return "Hello " + name;
        }
    }
}
