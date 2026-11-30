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
package org.apache.camel.quarkus.core.deployment;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.apache.camel.CamelContext;
import org.apache.camel.Component;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.direct.DirectComponent;
import org.apache.camel.spi.ComponentCustomizer;
import org.apache.camel.spi.DataFormat;
import org.apache.camel.spi.DataFormatCustomizer;
import org.apache.camel.spi.Language;
import org.apache.camel.spi.LanguageCustomizer;
import org.apache.camel.spi.OnCamelContextInitialized;
import org.apache.camel.spi.OnCamelContextInitializing;
import org.apache.camel.spi.OnCamelContextStarted;
import org.apache.camel.spi.OnCamelContextStarting;
import org.apache.camel.spi.OnCamelContextStopped;
import org.apache.camel.spi.OnCamelContextStopping;
import org.apache.camel.spi.RouteTemplateParameterSource;
import org.apache.camel.spi.StartupCondition;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.assertj.core.api.Assertions.assertThat;

public class CamelSpiBeansUnremovableTest {
    static final AtomicBoolean STARTED = new AtomicBoolean();

    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addClasses(
                            DirectTimeoutCustomizer.class,
                            AllComponentsPolicy.class,
                            NoOpDataFormatCustomizer.class,
                            AllDataFormatsPolicy.class,
                            NoOpLanguageCustomizer.class,
                            AllLanguagesPolicy.class,
                            AlwaysStartupCondition.class,
                            GreetingTemplateParameterSource.class,
                            GreetingTemplateRoutes.class,
                            ContextLifecycleListener.class));

    @Inject
    CamelContext context;

    @Test
    void spiBeansAreVisibleInRegistry() {
        assertThat(context.getRegistry().findByType(ComponentCustomizer.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(ComponentCustomizer.Policy.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(DataFormatCustomizer.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(DataFormatCustomizer.Policy.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(LanguageCustomizer.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(LanguageCustomizer.Policy.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(StartupCondition.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(RouteTemplateParameterSource.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(OnCamelContextInitializing.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(OnCamelContextInitialized.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(OnCamelContextStarting.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(OnCamelContextStarted.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(OnCamelContextStopping.class)).hasSize(1);
        assertThat(context.getRegistry().findByType(OnCamelContextStopped.class)).hasSize(1);
    }

    @Test
    void componentCustomizerIsApplied() {
        assertThat(context.getComponent("direct", DirectComponent.class).getTimeout()).isEqualTo(1234);
    }

    @Test
    void routeTemplateParameterSourceCreatesRoute() {
        assertThat(context.getRoute("greeting-route")).isNotNull();
    }

    @Test
    void onCamelContextEventIsFired() {
        assertThat(STARTED).isTrue();
    }

    @ApplicationScoped
    public static class DirectTimeoutCustomizer implements ComponentCustomizer {
        @Override
        public boolean isEnabled(String name, Component target) {
            return target instanceof DirectComponent;
        }

        @Override
        public void configure(String name, Component target) {
            ((DirectComponent) target).setTimeout(1234);
        }
    }

    @ApplicationScoped
    public static class AllComponentsPolicy implements ComponentCustomizer.Policy {
        @Override
        public boolean test(String name, Component target) {
            return true;
        }
    }

    @ApplicationScoped
    public static class NoOpDataFormatCustomizer implements DataFormatCustomizer {
        @Override
        public void configure(String name, DataFormat target) {
        }
    }

    @ApplicationScoped
    public static class AllDataFormatsPolicy implements DataFormatCustomizer.Policy {
        @Override
        public boolean test(String name, DataFormat target) {
            return true;
        }
    }

    @ApplicationScoped
    public static class NoOpLanguageCustomizer implements LanguageCustomizer {
        @Override
        public void configure(String name, Language target) {
        }
    }

    @ApplicationScoped
    public static class AllLanguagesPolicy implements LanguageCustomizer.Policy {
        @Override
        public boolean test(String name, Language target) {
            return true;
        }
    }

    @ApplicationScoped
    public static class AlwaysStartupCondition implements StartupCondition {
        @Override
        public boolean canContinue(CamelContext camelContext) {
            return true;
        }
    }

    @ApplicationScoped
    public static class GreetingTemplateParameterSource implements RouteTemplateParameterSource {
        @Override
        public Map<String, Object> parameters(String routeId) {
            return Map.of(TEMPLATE_ID, "greeting-template", "name", "greeting");
        }

        @Override
        public Set<String> routeIds() {
            return Set.of("greeting-route");
        }
    }

    @ApplicationScoped
    public static class GreetingTemplateRoutes extends RouteBuilder {
        @Override
        public void configure() {
            routeTemplate("greeting-template")
                    .templateParameter("name")
                    .from("direct:{{name}}")
                    .setBody().constant("Hello");
        }
    }

    @ApplicationScoped
    public static class ContextLifecycleListener implements OnCamelContextInitializing, OnCamelContextInitialized,
            OnCamelContextStarting, OnCamelContextStarted, OnCamelContextStopping, OnCamelContextStopped {
        @Override
        public void onContextInitializing(CamelContext context) {
        }

        @Override
        public void onContextInitialized(CamelContext context) {
        }

        @Override
        public void onContextStarting(CamelContext context) {
        }

        @Override
        public void onContextStarted(CamelContext context) {
            STARTED.set(true);
        }

        @Override
        public void onContextStopping(CamelContext context) {
        }

        @Override
        public void onContextStopped(CamelContext context) {
        }
    }
}
