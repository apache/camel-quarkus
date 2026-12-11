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
package org.apache.camel.quarkus.component.servlet.test;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import jakarta.servlet.annotation.WebServlet;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.servlet.CamelHttpTransportServlet;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.hamcrest.Matchers.equalTo;

public class WebServletAnnotationTest {
    static final String MESSAGE = "This servlet was configured from @WebServlet";

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(AnnotatedServlet.class, Routes.class));

    @Test
    public void annotatedServlet() {
        RestAssured.when().get("/annotated").then()
                .statusCode(200)
                .body(equalTo(MESSAGE));
    }

    @WebServlet(name = "annotated-servlet", urlPatterns = "/*")
    public static class AnnotatedServlet extends CamelHttpTransportServlet {
    }

    public static final class Routes extends RouteBuilder {
        @Override
        public void configure() {
            from("servlet://annotated?servletName=annotated-servlet")
                    .setBody(constant(MESSAGE));
        }
    }
}
