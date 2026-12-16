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
package org.apache.camel.quarkus.component.twilio.it;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.path.json.JsonPath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Note: The scenarios tested here are the only ones supported with Twilio test credentials
 *
 * https://www.twilio.com/docs/iam/test-credentials
 */
@QuarkusTestResource(TwilioTestResource.class)
@QuarkusTest
class TwilioTest {
    static final String TWILIO_API_KEY_SECRET = "camel-quarkus-twilio-api-key-secret-for-testing";

    @Test
    public void sendMessage() {
        String messageId = RestAssured.given()
                .body("Hello Camel Quarkus Twilio")
                .post("/twilio/message")
                .then()
                .statusCode(200)
                .extract()
                .body()
                .asString();

        assertFalse(messageId.isEmpty());
    }

    @Test
    public void purchasePhoneNumber() {
        String phoneNumber = RestAssured.given()
                .post("/twilio/purchase")
                .then()
                .statusCode(200)
                .extract()
                .body()
                .asString();

        assertEquals("+15005550006", phoneNumber);
    }

    @Test
    public void phoneCall() {
        String phoneNumber = RestAssured.given()
                .post("/twilio/call")
                .then()
                .statusCode(200)
                .extract()
                .body()
                .asString();

        assertFalse(phoneNumber.isEmpty());
    }

    @Test
    public void accessToken() throws Exception {
        String token = RestAssured.get("/twilio/access-token")
                .then()
                .statusCode(200)
                .extract()
                .asString();

        String[] parts = token.split("\\.");
        assertEquals(3, parts.length);

        JsonPath header = new JsonPath(new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8));
        assertEquals("HS256", header.getString("alg"));
        assertEquals("twilio-fpa;v=1", header.getString("cty"));

        JsonPath payload = new JsonPath(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
        assertEquals("ACtest", payload.getString("sub"));
        assertEquals("SKtest", payload.getString("iss"));
        assertEquals("camel", payload.getString("grants.identity"));
        assertEquals("camel-room", payload.getString("grants.video.room"));

        // Check the HS256 signature with the JDK, independently of jjwt
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(TWILIO_API_KEY_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] expected = mac.doFinal((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertArrayEquals(expected, Base64.getUrlDecoder().decode(parts[2]));
    }

    @Test
    public void validationToken() {
        String token = RestAssured.get("/twilio/validation-token")
                .then()
                .statusCode(200)
                .extract()
                .asString();

        String[] parts = token.split("\\.");
        assertEquals(3, parts.length);

        JsonPath header = new JsonPath(new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8));
        assertEquals("RS256", header.getString("alg"));
        assertEquals("CRtest", header.getString("kid"));

        JsonPath payload = new JsonPath(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
        assertEquals("ACtest", payload.getString("sub"));
        assertEquals("SKtest", payload.getString("iss"));
    }
}
