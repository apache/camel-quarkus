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
package org.apache.camel.quarkus.component.langchain4j.content.retriever.ql4j.it;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

/**
 * A Quarkus LangChain4j AI service retrieves from the declared Camel retrievers, declared in configuration and with
 * {@code @Retriever}, and the augmented prompt carries the invocation parameters and the source metadata.
 */
@QuarkusTest
class Langchain4jContentRetrieverQl4jTest {

    @Test
    void aiServiceRetrievesThroughTheCamelRetrievers() {
        RestAssured.given()
                .queryParam("customerId", "c-42")
                .body("Is my order delayed?")
                .post("/content-retriever-ql4j/chat")
                .then()
                .statusCode(200)
                .body(allOf(
                        containsString("customer: c-42"),
                        containsString("camel_retrieval_source: orders"),
                        containsString("camel_retrieval_document_id: 1001"),
                        containsString("KB article 2 for 'Is my order delayed?'"),
                        containsString("camel_retrieval_source: kb"),
                        // the @Retriever spec caps this source at two items
                        not(containsString("KB article 3"))));
    }

    @Test
    void bridgeAugmentorRetrievesThroughTheCamelRetrievers() {
        RestAssured.given()
                .queryParam("customerId", "c-42")
                .body("Is my order delayed?")
                .post("/content-retriever-ql4j/chat-bridge")
                .then()
                .statusCode(200)
                .body(allOf(
                        containsString("customer: c-42"),
                        containsString("camel_retrieval_source: orders"),
                        containsString("camel_retrieval_document_id: 1001"),
                        containsString("KB article 2 for 'Is my order delayed?'"),
                        containsString("camel_retrieval_source: kb")));
    }
}
