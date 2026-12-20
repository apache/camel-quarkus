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
package org.apache.camel.quarkus.jolokia;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class JolokiaAutoStartDisabledTest {
    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withEmptyApplication()
            .overrideConfigKey("quarkus.camel.jolokia.server.host", "127.0.0.1")
            .overrideConfigKey("quarkus.camel.jolokia.server.auto-start", "false");

    @Inject
    CamelQuarkusJolokiaServer server;

    @Test
    void autoStartDisabledDoesNotBindPortAndAllowsStoppingBeforeStarting() throws IOException {
        try (ServerSocket socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress("127.0.0.1", 8778));
        }

        assertDoesNotThrow(server::stop);

        server.start();
        try {
            RestAssured.port = 8778;
            RestAssured.get("/jolokia/")
                    .then()
                    .statusCode(200);
        } finally {
            server.stop();
        }
    }
}
