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
package org.apache.camel.quarkus.component.slack.it;

import java.util.UUID;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.CoreMatchers.equalTo;

/**
 * Camel Slack component tests.
 *
 * To test against a real Slack instance. Set up environment variables like the following:
 *
 * SLACK_WEBHOOK_URL=https://hooks.slack.com/services/unique/hook/path
 * SLACK_SERVER_URL=https://slack.com
 * SLACK_TOKEN=your-slack-api-access-token
 */
@QuarkusTest
@QuarkusTestResource(SlackTestResource.class)
class SlackTest {

    @Test
    public void testSlackProduceConsumeMessages() {
        // sending a message using Token
        String message = "Hello Camel Quarkus Slack using Token" + (externalSlackEnabled() ? " " + UUID.randomUUID() : "");
        given()
                .contentType(ContentType.TEXT)
                .body(message)
                .post("/slack/message/token")
                .then()
                .statusCode(201);

        given()
                .contentType(ContentType.JSON)
                .get("/slack/messages")
                .then()
                .statusCode(200)
                .body("text", equalTo(message));

        // sending a message using Webhook URL
        message = "Hello Camel Quarkus Slack using Webhook URL" + (externalSlackEnabled() ? " " + UUID.randomUUID() : "");
        given()
                .contentType(ContentType.TEXT)
                .body(message)
                .post("/slack/message/webhook")
                .then()
                .statusCode(201);

        given()
                .contentType(ContentType.JSON)
                .get("/slack/messages")
                .then()
                .statusCode(200)
                .body("text", equalTo(message));

        message = "Hello Camel Quarkus Slack using Blocks" + (externalSlackEnabled() ? " " + UUID.randomUUID() : "");

        // sending message with blocks
        given()
                .contentType(ContentType.TEXT)
                .body(message)
                .post("/slack/message/block")
                .then()
                .statusCode(201);

        given()
                .contentType(ContentType.JSON)
                .get("/slack/messages")
                .then()
                .statusCode(200)
                .body("text", equalTo(message), "nbBlocks", equalTo(3));

        // sending a legacy SlackMessage with attachments
        message = "Hello Camel Quarkus Slack using Attachments" + (externalSlackEnabled() ? " " + UUID.randomUUID() : "");
        given()
                .contentType(ContentType.TEXT)
                .body(message)
                .post("/slack/message/attachment")
                .then()
                .statusCode(201);
    }

    @Test
    public void slackConfigProxyFromSystemProperties() {
        given()
                .get("/slack/config/proxy")
                .then()
                .statusCode(200)
                .body(equalTo("http://localhost:3128"));
    }

    private boolean externalSlackEnabled() {
        return !ConfigProvider.getConfig().getOptionalValue("wiremock.url", String.class).isPresent();
    }
}
