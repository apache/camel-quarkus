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
package org.apache.camel.quarkus.component.microprofile.health.deployment;

import java.util.List;
import java.util.Map;

import io.quarkus.test.QuarkusExtensionTest;
import io.smallrye.health.SmallRyeHealthReporter;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import org.apache.camel.health.HealthCheckResultBuilder;
import org.apache.camel.impl.health.AbstractHealthCheck;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MicroProfileHealthRegistryDisabledTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .overrideConfigKey("camel.health.registryEnabled", "false")
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class).addClass(CustomHealthCheck.class));

    @Inject
    SmallRyeHealthReporter reporter;

    @Test
    public void onlyRegistryHealthChecksDisabled() {
        List<String> checkNames = reporter.getHealth()
                .getPayload()
                .getJsonArray("checks")
                .getValuesAs(JsonObject.class)
                .stream()
                .map(check -> check.getString("name"))
                .toList();

        assertTrue(checkNames.contains("context"), "Expected the context health check in " + checkNames);
        assertTrue(checkNames.contains("camel-routes"), "Expected the routes health check in " + checkNames);
        assertFalse(checkNames.contains("custom"), "Did not expect the custom health check in " + checkNames);
    }

    public static final class CustomHealthCheck extends AbstractHealthCheck {
        public CustomHealthCheck() {
            super("custom");
        }

        @Override
        protected void doCall(HealthCheckResultBuilder builder, Map<String, Object> options) {
            builder.up();
        }
    }
}
