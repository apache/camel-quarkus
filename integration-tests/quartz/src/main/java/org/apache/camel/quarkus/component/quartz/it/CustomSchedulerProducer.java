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
package org.apache.camel.quarkus.component.quartz.it;

import java.util.Properties;

import io.quarkus.arc.profile.IfBuildProfile;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Named;
import jakarta.inject.Singleton;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.impl.StdSchedulerFactory;

/**
 * Produces custom {@link Scheduler} beans active only under the {@code quartz-custom-scheduler} build profile (used by
 * {@link org.apache.camel.quarkus.component.quartz.it.QuartzQuarkusCustomSchedulerAutowiredTest}) and the
 * {@code quartz-explicit-scheduler} build profile (used by
 * {@link org.apache.camel.quarkus.component.quartz.it.QuartzExplicitSchedulerNotAutowiredTest}).
 * <p>
 * {@link #nonCdiScheduler()} is not a CDI producer. It is referenced via {@code #class:} property binding by
 * {@link org.apache.camel.quarkus.component.quartz.it.QuartzExplicitNonCdiSchedulerNotAutowiredTest}.
 */
public class CustomSchedulerProducer {

    @Produces
    @Singleton
    @IfBuildProfile("quartz-custom-scheduler")
    public Scheduler customScheduler() throws SchedulerException {
        Properties props = new Properties();
        props.setProperty("org.quartz.scheduler.instanceName", "customScheduler");
        props.setProperty("org.quartz.threadPool.threadCount", "2");
        return new StdSchedulerFactory(props).getScheduler();
    }

    @Produces
    @Singleton
    @Named("explicitScheduler")
    @IfBuildProfile("quartz-explicit-scheduler")
    public Scheduler explicitScheduler() throws SchedulerException {
        Properties props = new Properties();
        props.setProperty("org.quartz.scheduler.instanceName", "explicitScheduler");
        props.setProperty("org.quartz.threadPool.threadCount", "2");
        return new StdSchedulerFactory(props).getScheduler();
    }

    public static Scheduler nonCdiScheduler() throws SchedulerException {
        Properties props = new Properties();
        props.setProperty("org.quartz.scheduler.instanceName", "nonCdiScheduler");
        props.setProperty("org.quartz.threadPool.threadCount", "2");
        return new StdSchedulerFactory(props).getScheduler();
    }
}
