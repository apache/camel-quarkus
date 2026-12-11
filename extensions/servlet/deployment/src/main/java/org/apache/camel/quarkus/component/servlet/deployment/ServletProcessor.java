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
package org.apache.camel.quarkus.component.servlet.deployment;

import java.util.List;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.undertow.deployment.ServletBuildItem;
import io.quarkus.undertow.deployment.ServletBuildItem.Builder;
import io.quarkus.undertow.deployment.WebMetadataBuildItem;
import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.annotation.WebServlet;
import org.apache.camel.quarkus.servlet.runtime.CamelServletConfig;
import org.apache.camel.quarkus.servlet.runtime.CamelServletConfig.ServletConfig;
import org.apache.camel.quarkus.servlet.runtime.CamelServletConfig.ServletConfig.MultipartConfig;
import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.AnnotationValue;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;
import org.jboss.metadata.web.spec.ServletMetaData;
import org.jboss.metadata.web.spec.WebMetaData;

import static org.apache.camel.quarkus.servlet.runtime.CamelServletConfig.ServletConfig.DEFAULT_SERVLET_CLASS;

class ServletProcessor {
    private static final String FEATURE = "camel-servlet";
    private static final DotName WEB_SERVLET = DotName.createSimple(WebServlet.class);

    CamelServletConfig camelServletConfig;

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    void build(
            BuildProducer<ServletBuildItem> servlet,
            WebMetadataBuildItem webMetadata,
            CombinedIndexBuildItem combinedIndex) {
        IndexView index = combinedIndex.getIndex();
        Set<String> camelServletClasses = index.getAllKnownSubclasses(DEFAULT_SERVLET_CLASS)
                .stream()
                .map(classInfo -> classInfo.name().toString())
                .collect(Collectors.toSet());
        camelServletClasses.add(DEFAULT_SERVLET_CLASS);

        boolean servletCreated = false;

        WebMetaData metaData = webMetadata.getWebMetaData();
        if (metaData != null && metaData.getServlets() != null && metaData.getServletMappings() != null) {
            Set<String> camelServletNames = metaData.getServlets()
                    .stream()
                    .filter(meta -> camelServletClasses.contains(meta.getServletClass()))
                    .map(ServletMetaData::getServletName)
                    .collect(Collectors.toSet());
            servletCreated = metaData.getServletMappings()
                    .stream()
                    .filter(mapping -> camelServletNames.contains(mapping.getServletName()))
                    .anyMatch(mapping -> mapping.getUrlPatterns() != null && !mapping.getUrlPatterns().isEmpty());
        }

        if (!servletCreated) {
            servletCreated = index.getAnnotations(WEB_SERVLET)
                    .stream()
                    .filter(annotation -> annotation.target().kind() == AnnotationTarget.Kind.CLASS)
                    .filter(annotation -> camelServletClasses
                            .contains(annotation.target().asClass().name().toString()))
                    .anyMatch(ServletProcessor::hasUrlPatterns);
        }

        if (camelServletConfig.defaultServlet().isValid()) {
            servlet.produce(
                    newServlet(ServletConfig.DEFAULT_SERVLET_NAME, camelServletConfig.defaultServlet()));
            servletCreated = true;
        }

        for (Entry<String, ServletConfig> e : camelServletConfig.namedServlets().entrySet()) {
            if (ServletConfig.DEFAULT_SERVLET_NAME.equals(e.getKey())) {
                throw new IllegalStateException(
                        String.format("Use quarkus.camel.servlet.url-patterns instead of quarkus.camel.servlet.%s.url-patterns",
                                ServletConfig.DEFAULT_SERVLET_NAME));
            }
            servlet.produce(newServlet(e.getKey(), e.getValue()));
            servletCreated = true;
        }

        if (!servletCreated) {
            throw new IllegalStateException(
                    "Map at least one servlet to a path using quarkus.camel.servlet.url-patterns or quarkus.camel.servlet.[your-servlet-name].url-patterns");
        }
    }

    static boolean hasUrlPatterns(AnnotationInstance webServlet) {
        for (String name : List.of("urlPatterns", "value")) {
            AnnotationValue value = webServlet.value(name);
            if (value != null && value.asStringArray().length > 0) {
                return true;
            }
        }
        return false;
    }

    static ServletBuildItem newServlet(String key, ServletConfig servletConfig) {
        final String servletName = servletConfig.getEffectiveServletName(key);
        final Optional<List<String>> urlPatterns = servletConfig.urlPatterns();
        if (!urlPatterns.isPresent() || urlPatterns.get().isEmpty()) {
            throw new IllegalStateException(
                    String.format("Missing quarkus.camel.servlet%s.url-patterns",
                            ServletConfig.DEFAULT_SERVLET_NAME.equals(servletName) ? "" : "." + servletName));
        }

        final Builder builder = ServletBuildItem.builder(servletName, servletConfig.servletClass());
        for (String pattern : urlPatterns.get()) {
            builder.addMapping(pattern);
        }

        // NOTE: We only configure loadOnStartup, async & forceAwait if the default values were overridden
        if (servletConfig.loadOnStartup() > -1) {
            builder.setLoadOnStartup(servletConfig.loadOnStartup());
        }

        if (servletConfig.async()) {
            builder.setAsyncSupported(servletConfig.async());
            builder.addInitParam("async", "true");
        }

        if (servletConfig.forceAwait()) {
            builder.addInitParam("forceAwait", "true");
        }

        servletConfig.executorRef().ifPresent(executorRef -> {
            builder.addInitParam("executorRef", executorRef);
        });

        // Unlike the options above, multipart handling is applied to every Camel servlet rather than only where it
        // was configured, so that a route can consume a multipart request without the deployer opting in. The nested
        // config group is never null under @ConfigMapping - it is always materialised with its defaults - so the
        // null check this used to carry could never fail.
        MultipartConfig multipartConfig = servletConfig.multipart();
        builder.setMultipartConfig(new MultipartConfigElement(
                multipartConfig.location().orElse(null),
                multipartConfig.maxFileSize(),
                multipartConfig.maxRequestSize(),
                multipartConfig.fileSizeThreshold()));

        return builder.build();
    }
}
