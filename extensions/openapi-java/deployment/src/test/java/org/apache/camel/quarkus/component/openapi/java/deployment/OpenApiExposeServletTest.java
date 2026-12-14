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
import org.apache.camel.quarkus.core.deployment.util.CamelQuarkusVersion;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.hamcrest.Matchers.is;

public class OpenApiExposeServletTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setForcedDependencies(List.of(
                    Dependency.of("io.quarkus", "quarkus-smallrye-openapi", Version.getVersion()),
                    Dependency.of("org.apache.camel.quarkus", "camel-quarkus-servlet",
                            CamelQuarkusVersion.getVersion())))
            .overrideConfigKey("quarkus.camel.openapi.expose.enabled", "true")
            .overrideConfigKey("quarkus.http.root-path", "/quarkus")
            .overrideConfigKey("quarkus.servlet.context-path", "/app")
            .overrideConfigKey("quarkus.camel.servlet.url-patterns", "/camel/*,/other/*")
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(ServletRestRoutes.class));

    @Test
    void restContextPathWithMultipleUrlPatterns() {
        RestAssured.given()
                .basePath("")
                .get("/quarkus/app/camel/servlet")
                .then()
                .statusCode(200)
                .body(is("servlet"));

        RestAssured.given()
                .basePath("")
                .get("/quarkus/q/openapi?format=json")
                .then()
                .statusCode(200)
                .contentType(ContentType.JSON)
                .body("paths.'/quarkus/app/camel/servlet'.get.operationId", is("servlet"));
    }

    public static class ServletRestRoutes extends RouteBuilder {
        @Override
        public void configure() {
            restConfiguration()
                    .component("servlet")
                    .contextPath("/camel");

            rest("/servlet")
                    .get()
                    .id("servlet")
                    .to("direct:servlet");

            from("direct:servlet")
                    .setBody().constant("servlet");
        }
    }
}
