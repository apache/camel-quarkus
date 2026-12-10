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
package org.apache.camel.quarkus.component.jasypt;

import io.quarkus.test.QuarkusDevModeTest;
import io.restassured.RestAssured;
import io.vertx.ext.web.Router;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.RouteBuilder;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.hamcrest.Matchers.is;

class JasyptDevModeReloadTest {
    private static final String APPLICATION_PROPERTIES = """
            quarkus.camel.jasypt.password=2s3cr3t
            camel.component.properties.location=classpath:secret.properties
            unused.secret=ENC(GKJfy64eBDzxUuQCfArd6OjnAaW/oM9e)
            """;

    // Encrypted values that only the Camel properties parser decrypts, not SmallRye Config
    private static final String SECRET_PROPERTIES = "greeting.secret=ENC(GKJfy64eBDzxUuQCfArd6OjnAaW/oM9e)";

    @RegisterExtension
    static final QuarkusDevModeTest TEST = new QuarkusDevModeTest()
            .withApplicationRoot(archive -> archive
                    .addClasses(JasyptRoutes.class, GreetingEndpoint.class)
                    .addAsResource(new StringAsset(APPLICATION_PROPERTIES), "application.properties")
                    .addAsResource(new StringAsset(SECRET_PROPERTIES), "secret.properties"));

    @Test
    void encryptorReconfiguredOnReload() {
        RestAssured.get("/greeting")
                .then()
                .statusCode(200)
                .body(is("Hello World"));

        TEST.modifyResourceFile("secret.properties",
                s -> "greeting.secret=ENC(zuBTq3grgGSF+G+u9tgsGpBuIEpA1VRPOsnepyBgh+g=)");
        TEST.modifyResourceFile("application.properties", s -> s.replace("2s3cr3t", "n3wS3cr3t"));

        RestAssured.get("/greeting")
                .then()
                .statusCode(200)
                .body(is("Hello Camel Quarkus"));
    }

    public static final class JasyptRoutes extends RouteBuilder {
        @Override
        public void configure() {
            from("direct:greeting")
                    .transform().simple("{{greeting.secret}}");
        }
    }

    @ApplicationScoped
    public static class GreetingEndpoint {
        @Inject
        ProducerTemplate producerTemplate;

        void routes(@Observes Router router) {
            router.get("/greeting")
                    .blockingHandler(rc -> rc.end(producerTemplate.requestBody("direct:greeting", null, String.class)));
        }
    }
}
