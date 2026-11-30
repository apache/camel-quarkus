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
package org.apache.camel.quarkus.core;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.equalTo;

@QuarkusTest
public class SpiBeansTest {

    @Test
    public void spiBeansAreRegistered() {
        RestAssured.get("/core/spi/registered")
                .then()
                .statusCode(200)
                .body(equalTo("ComponentCustomizer,DataFormatCustomizer,LanguageCustomizer,StartupCondition,"
                        + "RouteTemplateParameterSource,OnCamelContextInitialized,OnCamelContextStarted"));
    }

    @Test
    public void componentCustomizerIsApplied() {
        RestAssured.get("/core/spi/component/timeout")
                .then()
                .statusCode(200)
                .body(equalTo("1234"));
    }

    @Test
    public void routeTemplateParameterSourceCreatesRoute() {
        RestAssured.get("/core/spi/route-template")
                .then()
                .statusCode(200)
                .body(equalTo("Hello from route template"));
    }

    @Test
    public void camelContextEventsAreFired() {
        RestAssured.get("/core/spi/context-events")
                .then()
                .statusCode(200)
                .body(equalTo("initialized,started"));
    }
}
