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

package org.apache.camel.quarkus.dsl.xml.io.deployment;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.deployment.pkg.steps.NativeOrNativeSourcesBuild;
import org.apache.camel.model.CatchDefinition;
import org.apache.camel.model.OnExceptionDefinition;
import org.apache.camel.model.ProcessorDefinition;
import org.apache.camel.model.RouteConfigurationDefinition;
import org.apache.camel.model.RouteDefinition;
import org.apache.camel.model.RouteTemplateDefinition;
import org.apache.camel.model.ThrowExceptionDefinition;
import org.apache.camel.quarkus.core.deployment.spi.CamelModelToXMLDumperBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.CamelRouteResourceBuildItem;
import org.apache.camel.quarkus.dsl.xml.XmlIoDslRecorder;
import org.apache.camel.xml.in.ModelParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class XmlIoDslProcessor {
    private static final Logger LOGGER = LoggerFactory.getLogger(XmlIoDslProcessor.class);
    private static final String FEATURE = "camel-xml-io-dsl";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    @Record(value = ExecutionTime.STATIC_INIT, optional = true)
    CamelModelToXMLDumperBuildItem xmlModelDumper(XmlIoDslRecorder recorder) {
        return new CamelModelToXMLDumperBuildItem(recorder.newXmlIoModelToXMLDumper());
    }

    /**
     * Parses XML DSL route files to detect exception classes referenced by onException, doCatch and throwException
     * definitions in routes, route templates and route configurations, and registers them for reflection in native
     * builds.
     *
     * @see <a href="https://github.com/apache/camel-quarkus/issues/7841">camel-quarkus#7841</a>
     */
    @BuildStep(onlyIf = NativeOrNativeSourcesBuild.class)
    void registerOnExceptionClassesForReflection(
            List<CamelRouteResourceBuildItem> camelRouteResources,
            BuildProducer<ReflectiveClassBuildItem> reflectiveClass) {

        final Set<String> exceptionClasses = new HashSet<>();

        for (CamelRouteResourceBuildItem routeResource : camelRouteResources) {
            String sourcePath = routeResource.getSourcePath();
            if (sourcePath.endsWith(".xml")) {
                collectExceptionClasses(sourcePath, exceptionClasses);
            }
        }

        if (!exceptionClasses.isEmpty()) {
            LOGGER.debug("Auto-detected exception classes from XML routes for reflection: {}", exceptionClasses);
            for (String cls : exceptionClasses) {
                reflectiveClass.produce(ReflectiveClassBuildItem.builder(cls).build());
            }
        }
    }

    private static void collectExceptionClasses(String sourcePath, Set<String> exceptionClasses) {
        try (InputStream is = Thread.currentThread().getContextClassLoader().getResourceAsStream(sourcePath)) {
            if (is == null) {
                return;
            }
            final byte[] content = is.readAllBytes();
            final String rootElement = getRootElementName(content);
            if (rootElement == null) {
                return;
            }

            final ModelParser parser = new ModelParser(new ByteArrayInputStream(content));
            switch (rootElement) {
            case "routes", "route" -> parser.parseRoutesDefinition()
                    .ifPresent(routes -> collectExceptionClassesFromRoutes(routes.getRoutes(), exceptionClasses));
            case "routeConfigurations", "routeConfiguration" -> parser.parseRouteConfigurationsDefinition()
                    .ifPresent(rcs -> collectExceptionClassesFromRouteConfigurations(rcs.getRouteConfigurations(),
                            exceptionClasses));
            case "routeTemplates", "routeTemplate" -> parser.parseRouteTemplatesDefinition()
                    .ifPresent(templates -> collectExceptionClassesFromRouteTemplates(templates.getRouteTemplates(),
                            exceptionClasses));
            case "beans", "camel" -> parser.parseApplicationDefinition().ifPresent(app -> {
                collectExceptionClassesFromRoutes(app.getRoutes(), exceptionClasses);
                collectExceptionClassesFromRouteConfigurations(app.getRouteConfigurations(), exceptionClasses);
                collectExceptionClassesFromRouteTemplates(app.getRouteTemplates(), exceptionClasses);
            });
            default -> {
                // Other XML resources, such as templatedRoutes or rests, do not reference exception classes
            }
            }
        } catch (Exception e) {
            LOGGER.debug("Failed to parse XML route resource: {}", sourcePath, e);
        }
    }

    private static String getRootElementName(byte[] content) throws XMLStreamException {
        final XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        final XMLStreamReader reader = factory.createXMLStreamReader(new ByteArrayInputStream(content));
        try {
            while (reader.hasNext()) {
                if (reader.next() == XMLStreamConstants.START_ELEMENT) {
                    return reader.getLocalName();
                }
            }
            return null;
        } finally {
            reader.close();
        }
    }

    private static void collectExceptionClassesFromRoutes(List<RouteDefinition> routes, Set<String> exceptionClasses) {
        if (routes != null) {
            for (RouteDefinition route : routes) {
                collectExceptionClassesFromOutputs(route.getOutputs(), exceptionClasses);
            }
        }
    }

    private static void collectExceptionClassesFromRouteConfigurations(List<RouteConfigurationDefinition> routeConfigurations,
            Set<String> exceptionClasses) {
        if (routeConfigurations != null) {
            for (RouteConfigurationDefinition rc : routeConfigurations) {
                collectExceptionClassesFromOutputs(rc.getOnExceptions(), exceptionClasses);
                collectExceptionClassesFromOutputs(rc.getIntercepts(), exceptionClasses);
                collectExceptionClassesFromOutputs(rc.getInterceptFroms(), exceptionClasses);
                collectExceptionClassesFromOutputs(rc.getInterceptSendTos(), exceptionClasses);
                collectExceptionClassesFromOutputs(rc.getOnCompletions(), exceptionClasses);
            }
        }
    }

    private static void collectExceptionClassesFromRouteTemplates(List<RouteTemplateDefinition> templates,
            Set<String> exceptionClasses) {
        if (templates != null) {
            for (RouteTemplateDefinition template : templates) {
                if (template.getRoute() != null) {
                    collectExceptionClassesFromOutputs(template.getRoute().getOutputs(), exceptionClasses);
                }
            }
        }
    }

    private static void collectExceptionClassesFromOutputs(List<? extends ProcessorDefinition<?>> outputs,
            Set<String> exceptionClasses) {
        if (outputs == null) {
            return;
        }
        for (ProcessorDefinition<?> output : outputs) {
            if (output instanceof OnExceptionDefinition onEx) {
                onEx.getExceptions().forEach(cls -> addExceptionClass(cls, exceptionClasses));
            } else if (output instanceof CatchDefinition catchDef) {
                catchDef.getExceptions().forEach(cls -> addExceptionClass(cls, exceptionClasses));
            } else if (output instanceof ThrowExceptionDefinition throwEx) {
                addExceptionClass(throwEx.getExceptionType(), exceptionClasses);
            }
            collectExceptionClassesFromOutputs(output.getOutputs(), exceptionClasses);
        }
    }

    private static void addExceptionClass(String className, Set<String> exceptionClasses) {
        // Property placeholders, such as route template parameters, are only resolved at runtime
        if (className != null && !className.contains("{{")) {
            exceptionClasses.add(className.trim());
        }
    }
}
