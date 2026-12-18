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
package org.apache.camel.quarkus.component.mina.sftp.it;

import java.nio.file.Files;
import java.nio.file.Path;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusIntegrationTest
@QuarkusTestResource(value = UserHomeTestResource.class, restrictToAnnotatedClass = true)
class MinaSftpIT extends MinaSftpTest {

    // Native only: the default known_hosts location must follow the runtime user.home, not the one of the image build
    @Test
    void testUserKnownHostsFile() {
        RestAssured.given()
                .contentType(ContentType.TEXT)
                .body("User known_hosts test")
                .post("/mina-sftp/knownHosts/autoCreate/known-hosts.txt")
                .then()
                .statusCode(201);

        Path knownHosts = UserHomeTestResource.USER_HOME.resolve(".ssh/known_hosts");
        assertTrue(Files.isRegularFile(knownHosts), knownHosts + " was not created");

        RestAssured.get("/mina-sftp/knownHosts/strict/known-hosts.txt")
                .then()
                .statusCode(200)
                .body(is("User known_hosts test"));

        RestAssured.delete("/mina-sftp/delete/known-hosts.txt")
                .then()
                .statusCode(204);
    }
}
