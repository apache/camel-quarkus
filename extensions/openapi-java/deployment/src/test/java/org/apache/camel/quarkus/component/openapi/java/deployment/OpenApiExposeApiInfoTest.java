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
package org.apache.camel.quarkus.component.openapi.java.deployment;

import java.util.List;

import io.quarkus.builder.Version;
import io.quarkus.maven.dependency.Dependency;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.apache.camel.builder.RouteBuilder;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.hamcrest.Matchers.is;

public class OpenApiExposeApiInfoTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setForcedDependencies(List.of(
                    Dependency.of("io.quarkus", "quarkus-smallrye-openapi", Version.getVersion())))
            .overrideConfigKey("quarkus.camel.openapi.expose.enabled", "true")
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(InfoRoutes.class));

    @Test
    void apiInfo() {
        RestAssured.given()
                .get("/q/openapi?format=json")
                .then()
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("info.title", is("Camel API"),
                        "info.version", is("1.2.3"),
                        "info.description", is("Camel API description"),
                        "info.contact.name", is("Camel"),
                        "info.license.name", is("Apache 2.0"),
                        "paths.'/info'.get.operationId", is("info"));
    }

    public static class InfoRoutes extends RouteBuilder {
        @Override
        public void configure() {
            restConfiguration()
                    .apiProperty("api.title", "Camel API")
                    .apiProperty("api.version", "1.2.3")
                    .apiProperty("api.description", "Camel API description")
                    .apiProperty("api.contact.name", "Camel")
                    .apiProperty("api.license.name", "Apache 2.0");

            rest("/info")
                    .get()
                    .id("info")
                    .to("direct:info");

            from("direct:info")
                    .setBody().constant("info");
        }
    }
}
