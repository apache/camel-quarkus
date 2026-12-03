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
package org.apache.camel.quarkus.component.chaos.it;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;

@QuarkusTest
class ChaosTest {

    @Test
    void ruleLifecycle() {
        assertSendSucceeds();

        String id = RestAssured.given()
                .contentType(ContentType.TEXT)
                .body("endpoint=direct:target error exception=java.net.ConnectException message=\"target down\"")
                .post("/chaos/rules")
                .then()
                .statusCode(200)
                .extract().asString();
        try {
            RestAssured.get("/chaos/send")
                    .then()
                    .statusCode(500)
                    .body(is("java.net.ConnectException: target down"));

            RestAssured.given()
                    .accept(ContentType.JSON)
                    .get("/q/camel/dev-console/chaos")
                    .then()
                    .statusCode(200)
                    .body("chaos.enabled", is(true),
                            "chaos.rules.id", hasItem(id));
        } finally {
            RestAssured.delete("/chaos/rules/" + id)
                    .then()
                    .statusCode(204);
        }

        assertSendSucceeds();
    }

    private static void assertSendSucceeds() {
        RestAssured.get("/chaos/send")
                .then()
                .statusCode(200)
                .body(is("OK"));
    }
}
