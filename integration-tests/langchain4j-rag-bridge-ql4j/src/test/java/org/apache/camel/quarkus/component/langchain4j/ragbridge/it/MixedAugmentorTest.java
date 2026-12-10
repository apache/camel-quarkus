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
package org.apache.camel.quarkus.component.langchain4j.ragbridge.it;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

/**
 * A produced augmentor over an embedding store and a Camel retriever. Retrieval must stay on the caller's thread:
 * {@link TestTenantFilterSupplier} is {@code @RequestScoped}, so its proxy fails inside the store retriever as soon as
 * LangChain4j moves retrieval to its own executor.
 *
 * <p>
 * No {@code @QuarkusIntegrationTest} counterpart exists: the retriever and augmentor configuration is
 * {@code BUILD_AND_RUN_TIME_FIXED}, and native binaries are pre-built with the default config, so this profile's
 * overrides would have no effect. Adding a mixed augmentor to the default configuration would replace the
 * auto-detected default augmentor other tests rely on.
 */
@QuarkusTest
@TestProfile(MixedAugmentorProfile.class)
class MixedAugmentorTest {

    @BeforeEach
    void emptyStore() {
        RestAssured.delete("/rag-bridge/seed-products").then().statusCode(200);
        RestAssured.post("/rag-bridge/tenant-filter/none").then().statusCode(200);
    }

    @Test
    void retrievesFromStoreAndCamelRoute() {
        seedProducts("alpha", "alpha-doc-1",
                "The ALPHA-ONLY policy: delayed orders can be cancelled for a full refund.");

        RestAssured.given()
                .contentType(ContentType.TEXT)
                .body("Is my order delayed?")
                .post("/rag-bridge/ask")
                .then()
                .statusCode(200)
                .body(allOf(
                        containsString("orderId: 1001"),
                        containsString("camel_retrieval_source: orders"),
                        containsString("ALPHA-ONLY"),
                        // the store item is tagged with the store name, so a mixed answer cites both sources
                        containsString("camel_retrieval_source: products"),
                        // the ingest document id is copied to the citation id, as for a Camel route item
                        containsString("camel_retrieval_document_id: alpha-doc-1")));
    }

    @Test
    void citesANonStringIngestDocumentId() {
        // another writer can store a number as the ingest id: copying it must not fail the retrieval
        RestAssured.given().contentType(ContentType.TEXT)
                .body("The ALPHA-NUMERIC policy: numeric document ids must be cited too.")
                .post("/rag-bridge/seed-products/alpha?numericDocumentId=42")
                .then().statusCode(200);

        RestAssured.given()
                .contentType(ContentType.TEXT)
                .body("Is my order delayed?")
                .post("/rag-bridge/ask")
                .then()
                .statusCode(200)
                .body(allOf(
                        containsString("ALPHA-NUMERIC"),
                        containsString("camel_retrieval_document_id: 42")));
    }

    @Test
    void requestScopedFilterIsActiveInMixedMode() {
        seedProducts("alpha", "alpha-doc-2", "The ALPHA-ONLY clause: tenants of type alpha may exceed the quota.");
        seedProducts("beta", "beta-doc-2", "The BETA-ONLY clause: tenants of type beta must not exceed the quota.");
        RestAssured.post("/rag-bridge/tenant-filter/alpha").then().statusCode(200);

        RestAssured.given()
                .contentType(ContentType.TEXT)
                .body("What does the clause say about the quota?")
                .post("/rag-bridge/ask")
                .then()
                .statusCode(200)
                .body(allOf(containsString("ALPHA-ONLY"), not(containsString("BETA-ONLY"))));

        RestAssured.get("/rag-bridge/filter/last-augmentor").then().statusCode(200).body(is("assistant"));
        RestAssured.get("/rag-bridge/filter/last-store").then().statusCode(200).body(is("products"));
    }

    private static void seedProducts(String tenant, String documentId, String text) {
        RestAssured.given().contentType(ContentType.TEXT).body(text)
                .post("/rag-bridge/seed-products/" + tenant + "?documentId=" + documentId)
                .then().statusCode(200);
    }
}
