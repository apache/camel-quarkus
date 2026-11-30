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
package org.apache.camel.quarkus.core;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.CamelContext;
import org.apache.camel.Component;
import org.apache.camel.component.direct.DirectComponent;
import org.apache.camel.spi.ComponentCustomizer;
import org.apache.camel.spi.DataFormat;
import org.apache.camel.spi.DataFormatCustomizer;
import org.apache.camel.spi.Language;
import org.apache.camel.spi.LanguageCustomizer;
import org.apache.camel.spi.OnCamelContextInitialized;
import org.apache.camel.spi.OnCamelContextStarted;
import org.apache.camel.spi.RouteTemplateParameterSource;
import org.apache.camel.spi.StartupCondition;

/**
 * Camel SPI implementations that Camel looks up from the registry by type. Nothing injects them, so they must survive
 * ArC unused bean removal on their own. Each one is scoped to names used only by this test, so that it does not affect
 * other modules in the grouped application.
 */
public class SpiBeans {
    public static final String CUSTOMIZED_COMPONENT_NAME = "spi-customized-direct";
    public static final long CUSTOMIZED_TIMEOUT = 1234;
    static final List<String> CONTEXT_EVENTS = new CopyOnWriteArrayList<>();

    @ApplicationScoped
    public static class SpiComponentCustomizer implements ComponentCustomizer {
        @Override
        public boolean isEnabled(String name, Component target) {
            return CUSTOMIZED_COMPONENT_NAME.equals(name);
        }

        @Override
        public void configure(String name, Component target) {
            ((DirectComponent) target).setTimeout(CUSTOMIZED_TIMEOUT);
        }
    }

    @ApplicationScoped
    public static class SpiDataFormatCustomizer implements DataFormatCustomizer {
        @Override
        public boolean isEnabled(String name, DataFormat target) {
            return false;
        }

        @Override
        public void configure(String name, DataFormat target) {
        }
    }

    @ApplicationScoped
    public static class SpiLanguageCustomizer implements LanguageCustomizer {
        @Override
        public boolean isEnabled(String name, Language target) {
            return false;
        }

        @Override
        public void configure(String name, Language target) {
        }
    }

    @ApplicationScoped
    public static class SpiStartupCondition implements StartupCondition {
        @Override
        public boolean canContinue(CamelContext camelContext) {
            return true;
        }
    }

    @ApplicationScoped
    public static class SpiRouteTemplateParameterSource implements RouteTemplateParameterSource {
        @Override
        public Map<String, Object> parameters(String routeId) {
            return Map.of(TEMPLATE_ID, "spi-greeting-template", "greeting", "Hello from route template");
        }

        @Override
        public Set<String> routeIds() {
            return Set.of("spi-greeting-route");
        }
    }

    @ApplicationScoped
    public static class SpiContextEventListener implements OnCamelContextInitialized, OnCamelContextStarted {
        @Override
        public void onContextInitialized(CamelContext context) {
            CONTEXT_EVENTS.add("initialized");
        }

        @Override
        public void onContextStarted(CamelContext context) {
            CONTEXT_EVENTS.add("started");
        }
    }
}
