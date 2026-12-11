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
package org.apache.camel.quarkus.component.jira.it;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import com.atlassian.jira.rest.client.api.JiraRestClient;
import com.atlassian.jira.rest.client.api.JiraRestClientFactory;
import com.atlassian.jira.rest.client.api.RestClientException;
import com.atlassian.jira.rest.client.api.domain.Attachment;
import com.atlassian.jira.rest.client.api.domain.BasicWatchers;
import com.atlassian.jira.rest.client.api.domain.Issue;
import com.atlassian.jira.rest.client.api.domain.IssueLink;
import com.atlassian.jira.rest.client.api.domain.IssueType;
import com.atlassian.jira.rest.client.api.domain.Project;
import com.atlassian.jira.rest.client.api.domain.Resolution;
import com.atlassian.jira.rest.client.api.domain.Transition;
import com.atlassian.jira.rest.client.api.domain.Worklog;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import org.apache.camel.component.jira.oauth.JiraOAuthAuthenticationHandler;
import org.apache.camel.component.jira.oauth.OAuthAsynchronousJiraRestClientFactory;
import org.awaitility.core.ConditionFactory;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTest
@QuarkusTestResource(JiraTestResource.class)
public class JiraTest {
    private static final String ISSUE_ATTACHMENT = "Camel Quarkus Test Issue Attachment";
    private static final String ISSUE_COMMENT = "Camel Quarkus Test Issue Comment";
    private static final String ISSUE_DESCRIPTION = "Camel Quarkus Test Issue Description";
    private static final String ISSUE_SUMMARY = "Camel Quarkus Test Issue Summary";
    private static final String ISSUE_TYPE = "Task";
    private static final String UPDATED_ISSUE_SUMMARY = "Updated summary";
    private static JiraRestClient REST_CLIENT;
    // Jira Cloud needs more time than a local Jira Server to make changes visible via the REST API
    private static long awaitTimeoutSeconds;
    // The id of ISSUE_TYPE within the test project, or null if it could not be resolved
    private static Long issueTypeId;
    // Can be disabled for Jira accounts that are not permitted to delete issues. Issues created by the tests are then
    // left behind in the project.
    private static boolean deleteIssuesEnabled;
    Config config;

    @BeforeAll
    public static void beforeAll(Config config) {
        String jiraUrl = config.getValue("camel.component.jira.jira-url", String.class);
        Optional<String> username = config.getOptionalValue("camel.component.jira.username", String.class);
        Optional<String> password = config.getOptionalValue("camel.component.jira.password", String.class);
        Optional<String> accessToken = config.getOptionalValue("camel.component.jira.access-token", String.class);
        Optional<String> consumerKey = config.getOptionalValue("camel.component.jira.consumer-key", String.class);
        Optional<String> privateKey = config.getOptionalValue("camel.component.jira.private-key", String.class);
        Optional<String> verificationCode = config.getOptionalValue("camel.component.jira.verification-code", String.class);
        awaitTimeoutSeconds = config.getOptionalValue("jira.await-timeout-seconds", Long.class).orElse(60L);
        deleteIssuesEnabled = config.getOptionalValue("jira.issues.delete-enabled", Boolean.class).orElse(true);

        JiraRestClientFactory factory = new OAuthAsynchronousJiraRestClientFactory();
        URI jiraServerUri = URI.create(jiraUrl);
        if (username.isPresent() && password.isPresent()) {
            REST_CLIENT = factory.createWithBasicHttpAuthentication(jiraServerUri, username.get(), password.get());
        } else if (accessToken.isPresent() && consumerKey.isPresent() && privateKey.isPresent()
                && verificationCode.isPresent()) {
            JiraOAuthAuthenticationHandler oAuthHandler = new JiraOAuthAuthenticationHandler(
                    consumerKey.get(),
                    verificationCode.get(),
                    privateKey.get(),
                    accessToken.get(),
                    jiraUrl);
            REST_CLIENT = factory.create(jiraServerUri, oAuthHandler);
        } else {
            throw new IllegalStateException("Unable to create Jira client");
        }

        issueTypeId = resolveIssueTypeId(config.getValue("jira.issues.project-key", String.class));
    }

    /**
     * Resolves the id of {@link #ISSUE_TYPE} within the given project. The addIssue producer resolves an issue type
     * name against the global list of issue types, which can yield an id that is not valid for the target project.
     * Returns {@code null} if the lookup fails, in which case resolution by name is left to the producer.
     */
    private static Long resolveIssueTypeId(String projectKey) {
        try {
            Project project = REST_CLIENT.getProjectClient().getProject(projectKey).claim();
            for (IssueType issueType : project.getIssueTypes()) {
                if (ISSUE_TYPE.equals(issueType.getName())) {
                    return issueType.getId();
                }
            }
        } catch (Exception e) {
            // Ignored - the producer resolves the issue type by name
        }
        return null;
    }

    @Test
    public void issueCrud() {
        // Start issue consumer
        RestAssured.given()
                .pathParam("routeId", "jiraIssues")
                .pathParam("action", "start")
                .post("/jira/route/{routeId}/{action}")
                .then()
                .statusCode(204);

        // Create issue
        createIssue();

        // Read issue
        JsonPath issueJson = RestAssured.given()
                .queryParam("source", "new")
                .get("/jira/issue")
                .then()
                .statusCode(200)
                .body(
                        "description", equalTo(ISSUE_DESCRIPTION),
                        "key", matchesPattern("[A-Z]+-[0-9]+"),
                        "summary", equalTo(ISSUE_SUMMARY),
                        "type", equalTo(ISSUE_TYPE))
                .extract()
                .jsonPath();

        String issueKey = issueJson.getString("key");

        // Stop issue consumer
        RestAssured.given()
                .pathParam("routeId", "jiraIssues")
                .pathParam("action", "stop")
                .post("/jira/route/{routeId}/{action}")
                .then()
                .statusCode(204);

        // Start updates consumer
        RestAssured.given()
                .pathParam("routeId", "jiraUpdates")
                .pathParam("action", "start")
                .post("/jira/route/{routeId}/{action}")
                .then()
                .statusCode(204);

        // Update issue summary
        RestAssured.given()
                .pathParam("key", issueKey)
                .body(UPDATED_ISSUE_SUMMARY)
                .patch("/jira/issue/{key}")
                .then()
                .statusCode(200);

        // Verify update
        RestAssured.given()
                .queryParam("source", "update")
                .get("/jira/issue")
                .then()
                .statusCode(200)
                .body(
                        "description", equalTo(ISSUE_DESCRIPTION),
                        "key", matchesPattern("[A-Z]+-[0-9]+"),
                        "summary", equalTo(UPDATED_ISSUE_SUMMARY),
                        "type", equalTo(ISSUE_TYPE));

        // Stop updates consumer
        RestAssured.given()
                .pathParam("routeId", "jiraUpdates")
                .pathParam("action", "stop")
                .post("/jira/route/{routeId}/{action}")
                .then()
                .statusCode(204);

        if (deleteIssuesEnabled) {
            // Delete issue
            RestAssured.given()
                    .pathParam("key", issueKey)
                    .delete("/jira/issue/{key}")
                    .then()
                    .statusCode(204);

            // Verify deletion
            awaitJira().until(() -> {
                return RestAssured.given()
                        .pathParam("key", issueKey)
                        .get("/jira/issue/{key}")
                        .then()
                        .extract()
                        .statusCode() == 404;
            });
        }
    }

    @Test
    public void comments() {
        // Create issue
        String issueKey = createIssue();
        try {
            // Start comments consumer
            RestAssured.given()
                    .pathParam("routeId", "jiraComments")
                    .pathParam("action", "start")
                    .post("/jira/route/{routeId}/{action}")
                    .then()
                    .statusCode(204);

            // Add comment
            RestAssured.given()
                    .pathParam("key", issueKey)
                    .body(ISSUE_COMMENT)
                    .post("/jira/issue/{key}/comment")
                    .then()
                    .statusCode(201);

            // Verify comment
            RestAssured.get("/jira/issue/comment")
                    .then()
                    .statusCode(200)
                    .body(equalTo(ISSUE_COMMENT));

            // Stop comments consumer
            RestAssured.given()
                    .pathParam("routeId", "jiraComments")
                    .pathParam("action", "stop")
                    .post("/jira/route/{routeId}/{action}")
                    .then()
                    .statusCode(204);
        } finally {
            deleteIssue(issueKey);
        }
    }

    @Test
    public void attachments() {
        // Create issue
        String issueKey = createIssue();
        try {
            // Create attachment
            RestAssured.given()
                    .contentType(ContentType.TEXT)
                    .pathParam("key", issueKey)
                    .body(ISSUE_ATTACHMENT)
                    .when()
                    .post("/jira/issue/{key}/attach")
                    .then()
                    .statusCode(201);

            // Verify attachment
            awaitJira().until(() -> {
                Issue issue = getClient().getIssueClient().getIssue(issueKey).claim();
                assertNotNull(issue);

                Iterable<Attachment> iterable = issue.getAttachments();
                return iterable != null && iterable.iterator().hasNext();
            });

            Issue issue = getClient().getIssueClient().getIssue(issueKey).claim();
            Attachment attachment = issue.getAttachments().iterator().next();
            assertTrue(attachment.getFilename().startsWith("cq-jira"));
        } finally {
            deleteIssue(issueKey);
        }
    }

    @Test
    public void watchers() {
        // The Jira REST java client identifies a watcher by the user name. Jira Cloud does not expose user names
        // since it moved to accountId, so the watchers producer cannot be exercised there.
        String username = currentUserName();
        Assumptions.assumeTrue(username != null, "The Jira instance does not expose the user name of the current user");

        // Create issue
        String issueKey = createIssue();
        try {
            // Unwatch issue
            RestAssured.given()
                    .contentType(ContentType.TEXT)
                    .pathParam("key", issueKey)
                    .queryParam("action", "unwatch")
                    .body(username)
                    .when()
                    .post("/jira/issue/{key}/watch")
                    .then()
                    .statusCode(200);

            // Verify unwatch
            awaitJira().until(() -> {
                Issue issue = getClient().getIssueClient().getIssue(issueKey).claim();
                assertNotNull(issue);

                BasicWatchers watchers = issue.getWatchers();
                return watchers != null && !watchers.isWatching();
            });

            // Watch issue
            RestAssured.given()
                    .contentType(ContentType.TEXT)
                    .pathParam("key", issueKey)
                    .queryParam("action", "watch")
                    .body(username)
                    .when()
                    .post("/jira/issue/{key}/watch")
                    .then()
                    .statusCode(200);

            // Verify watch
            awaitJira().until(() -> {
                Issue issue = getClient().getIssueClient().getIssue(issueKey).claim();
                assertNotNull(issue);

                BasicWatchers watchers = issue.getWatchers();
                return watchers != null && watchers.isWatching();
            });
        } finally {
            deleteIssue(issueKey);
        }
    }

    @Test
    public void issueLinks() {
        List<String> issueKeys = new ArrayList<>();

        // Create issues
        for (int i = 0; i < 2; i++) {
            issueKeys.add(createIssue());
        }

        try {
            // Link issues
            String parentKey = issueKeys.get(0);
            String childKey = issueKeys.get(1);
            RestAssured.given()
                    .contentType(ContentType.TEXT)
                    .queryParam("parentKey", parentKey)
                    .queryParam("childKey", childKey)
                    .when()
                    .post("/jira/issue/link")
                    .then()
                    .statusCode(200);

            // Verify link
            awaitJira().until(() -> {
                Issue parent = getClient().getIssueClient().getIssue(parentKey).claim();
                assertNotNull(parent);

                Iterable<IssueLink> issueLinks = parent.getIssueLinks();
                if (issueLinks == null) {
                    return false;
                }

                for (IssueLink link : issueLinks) {
                    if (childKey.equals(link.getTargetIssueKey())) {
                        return true;
                    }
                }
                return false;
            });
        } finally {
            issueKeys.forEach(this::deleteIssue);
        }
    }

    @Test
    public void workLog() {
        // Create issue
        String issueKey = createIssue();
        try {
            // Log work
            RestAssured.given()
                    .contentType(ContentType.TEXT)
                    .pathParam("key", issueKey)
                    .body("30")
                    .when()
                    .post("/jira/issue/{key}/log/work")
                    .then()
                    .statusCode(200);

            // Verify logged work
            awaitJira().until(() -> {
                Issue issue = getClient().getIssueClient().getIssue(issueKey).claim();
                assertNotNull(issue);

                Iterable<Worklog> workLogs = issue.getWorklogs();
                if (workLogs == null) {
                    return false;
                }

                for (Worklog workLog : workLogs) {
                    if (workLog.getMinutesSpent() == 30 && "Work logged: 30".equals(workLog.getComment())) {
                        return true;
                    }
                }
                return false;
            });
        } finally {
            deleteIssue(issueKey);
        }
    }

    @Test
    public void workflowTransition() {
        // Create issue
        String issueKey = createIssue();
        try {
            Issue originalIssue = getClient().getIssueClient().getIssue(issueKey).claim();
            assertNotNull(originalIssue);

            Resolution originalResolution = originalIssue.getResolution();
            assertNull(originalResolution);

            String originalStatus = originalIssue.getStatus() != null ? originalIssue.getStatus().getName() : null;
            String transitionId = resolveTransitionId(originalIssue);

            // Transition issue
            RestAssured.given()
                    .contentType(ContentType.TEXT)
                    .pathParam("key", issueKey)
                    .body(transitionId)
                    .when()
                    .post("/jira/issue/{key}/transition")
                    .then()
                    .statusCode(200);

            // Verify issue workflow transition. Not every Jira workflow sets a resolution on transition,
            // so a status change is accepted as well.
            awaitJira().until(() -> {
                Issue issue = getClient().getIssueClient().getIssue(issueKey).claim();
                assertNotNull(issue);

                if (issue.getResolution() != null) {
                    return true;
                }

                String status = issue.getStatus() != null ? issue.getStatus().getName() : null;
                return status != null && !status.equals(originalStatus);
            });
        } finally {
            deleteIssue(issueKey);
        }
    }

    private String createIssue() {
        return createIssueRequest()
                .when()
                .post("/jira/issue")
                .then()
                .statusCode(201)
                .body(
                        "description", equalTo(ISSUE_DESCRIPTION),
                        "key", matchesPattern("[A-Z]+-[0-9]+"),
                        "summary", equalTo(ISSUE_SUMMARY),
                        "type", equalTo(ISSUE_TYPE))
                .extract()
                .jsonPath()
                .getString("key");
    }

    private static RequestSpecification createIssueRequest() {
        RequestSpecification request = RestAssured.given()
                .contentType(ContentType.TEXT)
                .queryParam("summary", ISSUE_SUMMARY)
                .queryParam("type", ISSUE_TYPE)
                .body(ISSUE_DESCRIPTION);

        if (issueTypeId != null) {
            request.queryParam("typeId", issueTypeId);
        }

        return request;
    }

    private void deleteIssue(String issueKey) {
        if (!deleteIssuesEnabled) {
            return;
        }

        try {
            getClient().getIssueClient()
                    .deleteIssue(issueKey, true)
                    .claim();
        } catch (Exception e) {
            // Ignore - issue may not exist
        }
    }

    private static ConditionFactory awaitJira() {
        return await()
                .atMost(awaitTimeoutSeconds, TimeUnit.SECONDS)
                .pollDelay(1, TimeUnit.SECONDS)
                .pollInterval(2, TimeUnit.SECONDS)
                .ignoreExceptions();
    }

    /**
     * Resolves the workflow transition to apply. {@code JIRA_TRANSITION_ID} wins, else a transition resembling 'done'
     * is looked up on the Jira instance, else the default of the Jira docker server is used.
     */
    private String resolveTransitionId(Issue issue) {
        String transitionId = System.getenv("JIRA_TRANSITION_ID");
        if (transitionId != null) {
            return transitionId;
        }

        try {
            for (Transition transition : getClient().getIssueClient().getTransitions(issue).claim()) {
                String name = transition.getName().toLowerCase();
                if (name.contains("done") || name.contains("resolve") || name.contains("close")) {
                    return String.valueOf(transition.getId());
                }
            }
        } catch (Exception e) {
            // Fall through to the default transition id
        }

        // The default for the 'done' resolution on the Jira docker server
        return "41";
    }

    /**
     * The user name of the authenticated user, or {@code null} if the Jira instance does not expose one. Jira Cloud
     * identifies users by accountId and answers /rest/auth/latest/session without the loginInfo the client expects.
     */
    private String currentUserName() {
        try {
            return getClient().getSessionClient().getCurrentSession().claim().getUsername();
        } catch (RestClientException e) {
            return null;
        }
    }

    private JiraRestClient getClient() {
        if (REST_CLIENT == null) {
            String jiraUrl = config.getValue("camel.component.jira.jira-url", String.class);
            Optional<String> username = config.getOptionalValue("camel.component.jira.username", String.class);
            Optional<String> password = config.getOptionalValue("camel.component.jira.password", String.class);

            JiraRestClientFactory factory = new OAuthAsynchronousJiraRestClientFactory();
            URI jiraServerUri = URI.create(jiraUrl);
            if (username.isPresent() && password.isPresent()) {
                return factory.createWithBasicHttpAuthentication(jiraServerUri, username.get(), password.get());
            }
            throw new IllegalStateException("Unable to create Jira client");
        }
        return REST_CLIENT;
    }
}
