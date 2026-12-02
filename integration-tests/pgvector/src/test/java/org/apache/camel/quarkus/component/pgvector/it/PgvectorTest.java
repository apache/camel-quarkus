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
package org.apache.camel.quarkus.component.pgvector.it;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.is;

@QuarkusTest
@QuarkusTestResource(PgvectorTestResource.class)
class PgvectorTest {

    @BeforeEach
    void setUp() {
        RestAssured.post("/pgvector/table").then().statusCode(200);
    }

    @AfterEach
    void tearDown() {
        RestAssured.delete("/pgvector/table").then().statusCode(200);
    }

    @Test
    void similaritySearch() {
        upsert("x", "1,0,0", "x axis", "{\"category\":\"axis\"}");
        upsert("y", "0,1,0", "y axis", "{\"category\":\"axis\"}");
        upsert("near-x", "0.9,0.1,0", "almost x axis", "{\"category\":\"other\"}");

        // Records are ordered by distance to the query vector
        RestAssured.given()
                .queryParam("vector", "1,0,0")
                .queryParam("topK", 3)
                .get("/pgvector/search")
                .then()
                .statusCode(200)
                .body(is("x,near-x,y"));

        // topK limits the number of results
        RestAssured.given()
                .queryParam("vector", "0,1,0")
                .queryParam("topK", 1)
                .get("/pgvector/search")
                .then()
                .statusCode(200)
                .body(is("y"));
    }

    @Test
    void createIndex() {
        RestAssured.post("/pgvector/index").then().statusCode(200);

        upsert("x", "1,0,0", "x axis", "{}");

        RestAssured.given()
                .queryParam("vector", "1,0,0")
                .get("/pgvector/search")
                .then()
                .statusCode(200)
                .body(is("x"));
    }

    @Test
    void upsertUpdatesExistingRecord() {
        upsert("a", "1,0,0", "first", "{}");
        upsert("b", "0,1,0", "second", "{}");

        // Move "a" to the z axis so that it becomes the closest record to the z axis
        // query
        upsert("a", "0,0,1", "first updated", "{}");

        RestAssured.given()
                .queryParam("vector", "0,0,1")
                .queryParam("topK", 1)
                .get("/pgvector/search")
                .then()
                .statusCode(200)
                .body(is("a"));
    }

    @Test
    void delete() {
        upsert("x", "1,0,0", "x axis", "{}");
        upsert("y", "0,1,0", "y axis", "{}");

        RestAssured.delete("/pgvector/record/x").then().statusCode(200);

        RestAssured.given()
                .queryParam("vector", "1,0,0")
                .get("/pgvector/search")
                .then()
                .statusCode(200)
                .body(is("y"));
    }

    @Test
    void parameterizedFilter() {
        upsert("x", "1,0,0", "x axis", "{\"category\":\"axis\"}");
        upsert("near-x", "0.9,0.1,0", "almost x axis", "{\"category\":\"other\"}");

        RestAssured.given()
                .queryParam("vector", "1,0,0")
                .queryParam("category", "other")
                .get("/pgvector/search")
                .then()
                .statusCode(200)
                .body(is("near-x"));
    }

    @Test
    void embeddingsDataTypeTransformer() {
        embeddings("x", "1,0,0", "x axis", "axis");
        embeddings("near-x", "0.9,0.1,0", "almost x axis", "other");

        // The record id and vector were written by the transformer
        RestAssured.given()
                .queryParam("vector", "1,0,0")
                .queryParam("topK", 2)
                .get("/pgvector/search")
                .then()
                .statusCode(200)
                .body(is("x,near-x"));

        // The TextSegment metadata was converted to JSON and can be used in a filter
        RestAssured.given()
                .queryParam("vector", "1,0,0")
                .queryParam("category", "other")
                .get("/pgvector/search")
                .then()
                .statusCode(200)
                .body(is("near-x"));

        // The TextSegment text was stored as the record text content
        RestAssured.given()
                .queryParam("vector", "1,0,0")
                .queryParam("topK", 2)
                .get("/pgvector/rag")
                .then()
                .statusCode(200)
                .body(is("x axis,almost x axis"));
    }

    @Test
    void ragDataTypeTransformer() {
        upsert("x", "1,0,0", "x axis", "{}");
        upsert("y", "0,1,0", "y axis", "{}");
        upsert("near-x", "0.9,0.1,0", "almost x axis", "{}");

        // Search results are converted to a list of text contents ordered by distance
        RestAssured.given()
                .queryParam("vector", "1,0,0")
                .queryParam("topK", 3)
                .get("/pgvector/rag")
                .then()
                .statusCode(200)
                .body(is("x axis,almost x axis,y axis"));
    }

    private static void upsert(String id, String vector, String text, String metadata) {
        RestAssured.given()
                .queryParam("vector", vector)
                .queryParam("text", text)
                .queryParam("metadata", metadata)
                .post("/pgvector/record/" + id)
                .then()
                .statusCode(200);
    }

    private static void embeddings(String id, String vector, String text, String category) {
        RestAssured.given()
                .queryParam("vector", vector)
                .queryParam("text", text)
                .queryParam("category", category)
                .post("/pgvector/embeddings/" + id)
                .then()
                .statusCode(200);
    }
}
