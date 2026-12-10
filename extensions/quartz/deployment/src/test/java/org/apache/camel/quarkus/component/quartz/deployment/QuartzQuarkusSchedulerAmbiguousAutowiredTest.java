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
package org.apache.camel.quarkus.component.quartz.deployment;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.inject.AmbiguousResolutionException;
import jakarta.enterprise.inject.Produces;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.impl.StdSchedulerFactory;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class QuartzQuarkusSchedulerAmbiguousAutowiredTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .withConfigurationResource("application-configuration-quartz-scheduler.properties")
            .assertException(t -> {
                for (Throwable cause = t; cause != null; cause = cause.getCause()) {
                    // Compare by name since instanceof fails, the exception class is loaded by the Quarkus application ClassLoader
                    if (cause.getClass().getName().equals(AmbiguousResolutionException.class.getName())) {
                        assertTrue(cause.getMessage().startsWith("Found 2 org.quartz.Scheduler beans"), cause.getMessage());
                        return;
                    }
                }
                fail("Expected AmbiguousResolutionException", t);
            })
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class));

    @Produces
    public Scheduler produceScheduler() throws SchedulerException {
        return new StdSchedulerFactory().getScheduler();
    }

    @Test
    public void ambiguousSchedulersFailStartup() {
        // Startup is expected to fail
    }
}
