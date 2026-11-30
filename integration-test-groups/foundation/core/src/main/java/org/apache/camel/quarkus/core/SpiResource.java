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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.apache.camel.CamelContext;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.direct.DirectComponent;
import org.apache.camel.spi.ComponentCustomizer;
import org.apache.camel.spi.DataFormatCustomizer;
import org.apache.camel.spi.LanguageCustomizer;
import org.apache.camel.spi.OnCamelContextInitialized;
import org.apache.camel.spi.OnCamelContextStarted;
import org.apache.camel.spi.Registry;
import org.apache.camel.spi.RouteTemplateParameterSource;
import org.apache.camel.spi.StartupCondition;

/**
 * Inspects the SPI beans only through Camel, as injecting them here would stop ArC from removing them.
 */
@Path("/core/spi")
public class SpiResource {

    @Inject
    CamelContext context;

    @Inject
    ProducerTemplate template;

    @Path("/registered")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String registered() {
        Registry registry = context.getRegistry();
        List<String> found = new ArrayList<>();
        addIfFound(found, "ComponentCustomizer", registry.findByType(ComponentCustomizer.class),
                SpiBeans.SpiComponentCustomizer.class);
        addIfFound(found, "DataFormatCustomizer", registry.findByType(DataFormatCustomizer.class),
                SpiBeans.SpiDataFormatCustomizer.class);
        addIfFound(found, "LanguageCustomizer", registry.findByType(LanguageCustomizer.class),
                SpiBeans.SpiLanguageCustomizer.class);
        addIfFound(found, "StartupCondition", registry.findByType(StartupCondition.class),
                SpiBeans.SpiStartupCondition.class);
        addIfFound(found, "RouteTemplateParameterSource", registry.findByType(RouteTemplateParameterSource.class),
                SpiBeans.SpiRouteTemplateParameterSource.class);
        addIfFound(found, "OnCamelContextInitialized", registry.findByType(OnCamelContextInitialized.class),
                SpiBeans.SpiContextEventListener.class);
        addIfFound(found, "OnCamelContextStarted", registry.findByType(OnCamelContextStarted.class),
                SpiBeans.SpiContextEventListener.class);
        return String.join(",", found);
    }

    @Path("/component/timeout")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public long componentTimeout() {
        DirectComponent component = new DirectComponent();
        context.addComponent(SpiBeans.CUSTOMIZED_COMPONENT_NAME, component);
        try {
            return component.getTimeout();
        } finally {
            context.removeComponent(SpiBeans.CUSTOMIZED_COMPONENT_NAME);
        }
    }

    @Path("/route-template")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String routeTemplate() {
        return template.requestBody("direct:spiGreeting", null, String.class);
    }

    @Path("/context-events")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String contextEvents() {
        return String.join(",", SpiBeans.CONTEXT_EVENTS);
    }

    private static void addIfFound(List<String> found, String name, Set<?> beans, Class<?> expectedType) {
        if (beans.stream().anyMatch(expectedType::isInstance)) {
            found.add(name);
        }
    }
}
