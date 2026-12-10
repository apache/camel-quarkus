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
import java.util.Set;

import io.quarkus.test.QuarkusExtensionTest;
import io.smallrye.health.SmallRyeHealthReporter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import org.apache.camel.CamelContext;
import org.apache.camel.health.HealthCheckResultBuilder;
import org.apache.camel.impl.health.AbstractHealthCheck;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class MicroProfileHealthCdiHealthCheckTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class).addClasses(CdiHealthCheck.class, Greeter.class));

    @Inject
    CamelContext context;

    @Inject
    SmallRyeHealthReporter reporter;

    @Test
    public void cdiHealthCheckRegisteredOnce() {
        Set<CdiHealthCheck> checks = context.getRegistry().findByType(CdiHealthCheck.class);
        assertEquals(1, checks.size(), "Expected one CdiHealthCheck instance in the Camel registry but found " + checks);

        List<JsonObject> results = reporter.getHealth()
                .getPayload()
                .getJsonArray("checks")
                .getValuesAs(JsonObject.class)
                .stream()
                .filter(check -> check.getString("name").equals("cdi"))
                .toList();
        assertEquals(1, results.size(), "Expected one cdi check but found " + results);
        assertEquals("UP", results.get(0).getString("status"), "Unexpected cdi check result " + results);
    }

    @ApplicationScoped
    public static class Greeter {
        public String greet() {
            return "Hello";
        }
    }

    @ApplicationScoped
    public static class CdiHealthCheck extends AbstractHealthCheck {
        @Inject
        Greeter greeter;

        public CdiHealthCheck() {
            super("cdi");
        }

        @Override
        protected void doCall(HealthCheckResultBuilder builder, Map<String, Object> options) {
            builder.detail("greeting", greeter.greet());
            builder.up();
        }
    }
}
