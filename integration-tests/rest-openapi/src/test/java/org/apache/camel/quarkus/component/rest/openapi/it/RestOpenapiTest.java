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
package org.apache.camel.quarkus.component.rest.openapi.it;

import java.io.File;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.OffsetDateTime;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.apache.camel.quarkus.component.rest.openapi.it.model.Camel;
import org.apache.camel.quarkus.component.rest.openapi.it.model.Vegetable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;

@QuarkusTest
class RestOpenapiTest {

    private static final String OUTPUT_DIRECTORY = "target";
    private static final String OPENAPI_FILE = "openapi.json";

    @BeforeAll
    public static void createOpenApiJsonFile() throws Exception {
        RestOpenApiBean bean = new RestOpenApiBean();
        String openApiContents = bean.getOpenApiJson();
        Files.createDirectories(Paths.get(OUTPUT_DIRECTORY));
        Files.writeString(Paths.get(OUTPUT_DIRECTORY, OPENAPI_FILE), openApiContents, StandardCharsets.UTF_8);
    }

    @AfterAll
    public static void deleteOpenApiJsonFile() {
        File openApiFile = new File(OUTPUT_DIRECTORY, OPENAPI_FILE);
        openApiFile.delete();
    }

    @Test
    public void testInvokeApiEndpoint() {
        invokeApiEndpoint("/rest-openapi/fruits/list/json");
    }

    @Test
    public void testInvokeYamlApiEndpoint() {
        invokeApiEndpoint("/rest-openapi/fruits/list/yaml");
    }

    @Test
    public void testInvokeFileApiEndpoint() {
        invokeApiEndpoint("/rest-openapi/fruits/list/file");
    }

    @Test
    public void testInvokeBeanApiEndpoint() {
        invokeApiEndpoint("/rest-openapi/fruits/list/bean");
    }

    @Test
    public void testInvokeClasspathApiEndpoint() {
        invokeApiEndpoint("/rest-openapi/fruits/list/classpath");
    }

    @Test
    public void testInvokeApiEndpointWithRequestValidationEnabled() {
        // Empty request body
        RestAssured.given()
                .queryParam("port", RestAssured.port)
                .contentType(ContentType.JSON)
                .post("/rest-openapi/fruits/add")
                .then()
                .statusCode(500)
                .body(is("A request body is required but none found."));

        // Valid request
        RestAssured.given()
                .queryParam("port", RestAssured.port)
                .contentType(ContentType.JSON)
                .body("{\"name\": \"Orange\",\"description\":\"Tasty fruit\"}")
                .post("/rest-openapi/fruits/add")
                .then()
                .statusCode(200)
                .body(is("Fruit created"));
    }

    private void invokeApiEndpoint(String path) {
        RestAssured.given()
                .queryParam("port", RestAssured.port)
                .get(path)
                .then()
                .contentType(ContentType.JSON)
                .statusCode(200)
                .body("description", containsInAnyOrder("Winter fruit", "Tropical fruit"), "name",
                        containsInAnyOrder("Apple", "Pineapple"));
    }

    @Test
    public void testGetPet() {
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();

        RestAssured.given()
                .contentType(ContentType.JSON)
                .get("/api/v3/pet/123")
                .then()
                .statusCode(200)
                .body("id", is(123), "name", is("Test"), "status", is("available"));
    }

    @Test
    void withXmlModelUsesXmlAnnotations() {
        // The root element name comes from the generated @JacksonXmlRootElement, the default would be Pet
        RestAssured.get("/rest-openapi/pet/xml")
                .then()
                .statusCode(200)
                .body(startsWith("<pet>"), containsString("<name>Test</name>"));
    }

    @Test
    public void testGetCamel() {
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();

        RestAssured.given()
                .get("/api/v1/camel")
                .then()
                .statusCode(200)
                .body(is("\"smart camel\""));
    }

    @Test
    public void testDateQueryParameterDefaultValue() {
        // swagger-parser decodes the "format: date" default into a java.util.Date, and Camel sets
        // its toString() value as the query parameter header when the request does not set it
        RestAssured.given()
                .get("/api/v1/camel/since")
                .then()
                .statusCode(200)
                .body(allOf(containsString("Jan 01"), containsString("2024")));

        // The default is only applied when the request does not set the query parameter
        RestAssured.given()
                .queryParam("since", "2025-06-01")
                .get("/api/v1/camel/since")
                .then()
                .statusCode(200)
                .body(containsString("2025-06-01"));
    }

    @Test
    void typeMappingConfigurationGeneratesClassWithExpectedTypes() throws Exception {
        Class<Camel> camelClass = Camel.class;
        assertEquals(BigDecimal.class, camelClass.getDeclaredField("rating").getType());
        assertEquals(OffsetDateTime.class, camelClass.getDeclaredField("birthDate").getType());
    }

    @Test
    void modelsGeneratedForEachCodegenLocation() throws Exception {
        // vegetables.json is the second entry of quarkus.camel.openapi.codegen.locations
        assertEquals(String.class, Vegetable.class.getDeclaredField("name").getType());
    }
}
