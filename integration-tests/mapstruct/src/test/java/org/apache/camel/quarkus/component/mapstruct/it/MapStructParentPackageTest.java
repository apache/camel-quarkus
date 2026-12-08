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
package org.apache.camel.quarkus.component.mapstruct.it;

import java.util.Map;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.RestAssured;
import org.apache.camel.quarkus.component.mapstruct.it.model.Car;
import org.apache.camel.quarkus.component.mapstruct.it.model.Vehicle;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@QuarkusTest
@TestProfile(MapStructParentPackageTest.MapStructParentPackageTestProfile.class)
class MapStructParentPackageTest {
    @ParameterizedTest
    @ValueSource(strings = { "component", "converter" })
    void mapVehicleToCarFromSubpackage(String value) {
        Vehicle vehicle = new Vehicle("Volvo", "XC60", "true", 2021);

        String response = RestAssured.given()
                .queryParam("fromTypeName", Vehicle.class.getName())
                .queryParam("toTypeName", Car.class.getName())
                .body(vehicle.toString())
                .post("/mapstruct/" + value)
                .then()
                .statusCode(200)
                .extract()
                .body()
                .asString();

        assertEquals(vehicle.getCompany(), Car.fromString(response).getBrand());
    }

    public static final class MapStructParentPackageTestProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // The mappers are in subpackages of the configured package
            return Map.of("camel.component.mapstruct.mapper-package-name",
                    "org.apache.camel.quarkus.component.mapstruct.it.mapper");
        }
    }
}
