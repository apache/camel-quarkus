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

import java.util.logging.Level;
import java.util.regex.Pattern;

import io.quarkus.test.QuarkusExtensionTest;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MicroProfileHealthServiceLogTest {

    private static final Pattern HEALTH_SERVICE_LOG = Pattern
            .compile("Health service enabled on port \\d+ with path /q/health");

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withEmptyApplication()
            .setLogRecordPredicate(record -> record.getLevel().equals(Level.INFO)
                    && record.getMessage().startsWith("Health service enabled"))
            .assertLogRecords(records -> assertTrue(
                    records.stream()
                            .map(record -> ((ExtLogRecord) record).getFormattedMessage())
                            .anyMatch(message -> HEALTH_SERVICE_LOG.matcher(message).matches()),
                    "Expected the health service location to be logged"));

    @Test
    void healthServiceLocationLogged() {
        // The assertLogRecords callback above verifies the log message.
    }
}
