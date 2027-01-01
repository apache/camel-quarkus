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
package org.apache.camel.quarkus.core.runtime;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.apache.camel.CamelContext;
import org.apache.camel.ServiceStatus;
import org.apache.camel.quarkus.core.FastCamelContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class CamelContextRestartTest {

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest().withEmptyApplication();

    @Inject
    CamelContext context;

    @Test
    void restartAfterStopThrowsUnsupportedOperationException() {
        assertThat(context).isInstanceOf(FastCamelContext.class);
        FastCamelContext fastContext = (FastCamelContext) context;
        assertThat(context.isStarted()).isTrue();

        context.start();
        assertThat(context.isStarted()).isTrue();

        context.suspend();
        assertThat(context.isSuspended()).isTrue();
        context.resume();
        assertThat(context.isStarted()).isTrue();

        context.suspend();
        assertThat(context.isSuspended()).isTrue();
        context.start();
        assertThat(context.isStarted()).isTrue();

        context.stop();
        assertThat(context.isStopped()).isTrue();
        assertThat(context.getStatus()).isEqualTo(ServiceStatus.Stopped);

        assertThatThrownBy(context::start)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Restarting a stopped CamelContext is not supported");
        assertThat(context.isStopped()).isTrue();
        assertThat(context.getStatus()).isEqualTo(ServiceStatus.Stopped);

        assertThatThrownBy(context::init)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Restarting a stopped CamelContext is not supported");
        assertThat(context.isStopped()).isTrue();
        assertThat(context.getStatus()).isEqualTo(ServiceStatus.Stopped);

        context.shutdown();
        assertThat(fastContext.isShutdown()).isTrue();

        assertThatThrownBy(context::start)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Restarting a stopped CamelContext is not supported");
        assertThat(fastContext.isShutdown()).isTrue();

        assertThatThrownBy(context::init)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("Restarting a stopped CamelContext is not supported");
        assertThat(fastContext.isShutdown()).isTrue();
    }
}
