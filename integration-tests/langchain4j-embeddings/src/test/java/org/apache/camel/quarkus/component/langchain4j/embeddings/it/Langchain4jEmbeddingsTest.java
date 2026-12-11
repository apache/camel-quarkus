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
package org.apache.camel.quarkus.component.langchain4j.embeddings.it;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.Matchers.is;

@QuarkusTest
@QuarkusTestResource(OllamaTestResource.class)
class Langchain4jEmbeddingsTest {

    @ParameterizedTest
    @ValueSource(strings = { "all-minilm-l6-v2", "bge-small-en-v15-q", "ollama-provider" })
    void createTextEmbeddings(String model) {
        RestAssured.given()
                .body("Hello World")
                .post("/langchain4j-embeddings/create/" + model)
                .then()
                .statusCode(200)
                .body(
                        "vectorLength", is(384),
                        "inputTokenLength", is(2));
    }

}
