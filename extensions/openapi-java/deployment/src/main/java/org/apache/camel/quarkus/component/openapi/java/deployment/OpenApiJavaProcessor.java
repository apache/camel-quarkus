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
package org.apache.camel.quarkus.component.openapi.java.deployment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import io.quarkus.bootstrap.classloading.QuarkusClassLoader;
import io.quarkus.deployment.Capabilities;
import io.quarkus.deployment.Capability;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.smallrye.openapi.deployment.spi.AddToOpenAPIDefinitionBuildItem;
import io.quarkus.smallrye.openapi.deployment.spi.OpenAPISPIConstants;
import io.quarkus.swaggerui.deployment.SwaggerUiUrlBuildItem;
import io.smallrye.openapi.api.OpenApiConfig;
import io.smallrye.openapi.api.SmallRyeOpenAPI;
import io.smallrye.openapi.api.util.MergeUtil;
import io.smallrye.openapi.runtime.io.Format;
import io.smallrye.openapi.runtime.io.IOContext;
import io.smallrye.openapi.runtime.io.JsonIO;
import io.smallrye.openapi.runtime.io.OpenAPIDefinitionIO;
import org.apache.camel.CamelContext;
import org.apache.camel.RoutesBuilder;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.main.DefaultRoutesCollector;
import org.apache.camel.main.RoutesConfigurer;
import org.apache.camel.model.rest.RestDefinition;
import org.apache.camel.openapi.BeanConfig;
import org.apache.camel.openapi.DefaultRestDefinitionsResolver;
import org.apache.camel.openapi.RestDefinitionsResolver;
import org.apache.camel.openapi.RestOpenApiReader;
import org.apache.camel.openapi.RestOpenApiSupport;
import org.apache.camel.quarkus.core.deployment.spi.CamelRoutesBuilderClassBuildItem;
import org.apache.camel.quarkus.core.deployment.util.CamelMainHelper;
import org.apache.camel.quarkus.core.deployment.util.CamelSupport;
import org.apache.camel.spi.RestConfiguration;
import org.apache.camel.util.FileUtil;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static org.apache.camel.openapi.OpenApiHelper.clearVendorExtensions;

class OpenApiJavaProcessor {

    private static final String FEATURE = "camel-openapi-java";
    private static final Logger LOGGER = LoggerFactory.getLogger(OpenApiJavaProcessor.class);
    private static final Class<?>[] OPENAPI_ARRAY_TYPES = new Class<?>[] {
            Integer.class, Long.class, Float.class, Double.class, Boolean.class
    };

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    void reflectiveClasses(BuildProducer<ReflectiveClassBuildItem> reflectiveClasses) {
        reflectiveClasses.produce(ReflectiveClassBuildItem.builder(OPENAPI_ARRAY_TYPES).methods().build());
    }

    @BuildStep(onlyIf = ExposeOpenApiEnabled.class)
    void exposeOpenAPI(List<CamelRoutesBuilderClassBuildItem> routesBuilderClasses,
            BuildProducer<AddToOpenAPIDefinitionBuildItem> openAPI,
            Capabilities capabilities) throws Exception {

        if (capabilities.isPresent(Capability.SMALLRYE_OPENAPI)) {
            final CamelContext ctx = CamelSupport.newBuildTimeCamelContext(true);

            RoutesConfigurer configurer = new RoutesConfigurer(ctx);
            List<RoutesBuilder> routes = new ArrayList<>();
            configurer.setRoutesBuilders(routes);
            configurer.setRoutesCollector(new DefaultRoutesCollector());
            configurer.setRoutesIncludePattern(
                    CamelMainHelper.routesIncludePattern().collect(Collectors.joining(",")));
            configurer.setRoutesExcludePattern(
                    CamelMainHelper.routesExcludePattern().collect(Collectors.joining(",")));

            if (!routesBuilderClasses.isEmpty()) {
                final ClassLoader loader = Thread.currentThread().getContextClassLoader();
                if (!(loader instanceof QuarkusClassLoader)) {
                    throw new IllegalStateException(
                            QuarkusClassLoader.class.getSimpleName() + " expected as the context class loader");
                }

                for (CamelRoutesBuilderClassBuildItem routesBuilderClass : routesBuilderClasses) {
                    final String className = routesBuilderClass.getDotName().toString();
                    final Class<?> cl = loader.loadClass(className);

                    if (RouteBuilder.class.isAssignableFrom(cl)) {
                        try {
                            final RouteBuilder rb = (RouteBuilder) cl.getDeclaredConstructor().newInstance();
                            routes.add(rb);
                        } catch (ReflectiveOperationException e) {
                            LOGGER.warn(
                                    "Could not instantiate {} at build time. Its REST definitions will not be added to the OpenAPI document: {}",
                                    className, e.toString());
                        }
                    }
                }
            }

            try {
                configurer.configureRoutes(ctx);
            } catch (Exception e) {
                LOGGER.warn("Failed to configure routes due to: {}.", e.getMessage(), e);
            }
            openAPI.produce(new AddToOpenAPIDefinitionBuildItem(new CamelRestOASFilter(ctx),
                    OpenAPISPIConstants.DEFAULT_DOCUMENT_NAME));
        }
    }

    @BuildStep(onlyIfNot = ExposeOpenApiEnabled.class)
    void registerSwaggerUICamelUrl(BuildProducer<SwaggerUiUrlBuildItem> swaggerUiUrl) {
        Config config = ConfigProvider.getConfig();
        config.getOptionalValue("camel.rest.apiContextPath", String.class)
                .or(() -> config.getOptionalValue("camel.rest.api-context-path", String.class))
                .ifPresent(apiContextPath -> {
                    swaggerUiUrl.produce(new SwaggerUiUrlBuildItem("Camel", apiContextPath));
                });
    }

    public static final class ExposeOpenApiEnabled implements BooleanSupplier {
        OpenApiJavaBuildTimeConfig config;

        @Override
        public boolean getAsBoolean() {
            return config.expose().enabled();
        }
    }
}

class CamelRestOASFilter implements OASFilter {
    private static final Logger LOGGER = LoggerFactory.getLogger(OpenApiJavaProcessor.class);
    private final CamelContext context;
    private final RestOpenApiReader reader = new RestOpenApiReader();
    private final RestDefinitionsResolver resolver = new DefaultRestDefinitionsResolver();

    public CamelRestOASFilter(CamelContext context) {
        this.context = context;
    }

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        try {
            final List<RestDefinition> rests = resolver.getRestDefinitions(context, null);

            if (rests == null || rests.isEmpty()) {
                LOGGER.warn("Unable to find Camel REST definitions to expose on the Quarkus OpenAPI endpoint.");
                return;
            }

            final RestConfiguration rc = context.getRestConfiguration();
            final BeanConfig bc = new BeanConfig();
            initOpenApi(bc, rc);

            final io.swagger.v3.oas.models.OpenAPI openApi = reader.read(context, rests, bc, null, context.getClassResolver());
            if (!rc.isApiVendorExtension()) {
                clearVendorExtensions(openApi);
            }

            prefixPaths(openApi, getPathPrefix(rc));

            String jsonContent = RestOpenApiSupport.getJsonFromOpenAPIAsString(openApi, bc);
            MergeUtil.merge(openAPI, readOpenAPI(jsonContent));
        } catch (Exception e) {
            LOGGER.warn("Error generating OpenAPI from Camel Rest DSL due to: {}. This exception is ignored.", e.getMessage(),
                    e);
        }
    }

    private static <V, A extends V, O extends V, AB, OB> OpenAPI readOpenAPI(String json) {
        JsonIO<V, A, O, AB, OB> jsonIO = JsonIO.newInstance(SmallRyeOpenAPI.JsonProvider.AUTO,
                OpenApiConfig.fromConfig(ConfigProvider.getConfig()));
        V value = jsonIO.fromString(json, Format.JSON);
        return new OpenAPIDefinitionIO<>(IOContext.forJson(jsonIO)).readObject(jsonIO.asObject(value));
    }

    private static void initOpenApi(BeanConfig bc, RestConfiguration rc) {
        Config config = ConfigProvider.getConfig();
        Map<String, Object> options = new HashMap<>();
        if (rc.getApiProperties() != null) {
            options.putAll(rc.getApiProperties());
        }

        if (!options.containsKey("host")) {
            String host = config.getOptionalValue("quarkus.http.host", String.class).orElse("localhost");
            String port = config.getOptionalValue("quarkus.http.port", String.class).orElse("8080");
            options.put("host", host + ":" + port);
        }

        if (!options.containsKey("schemes") && !options.containsKey("schemas") && rc.getScheme() != null) {
            options.put("schemes", rc.getScheme());
        }

        // The Camel paths are prefixed instead, so that the server URL also applies to the Quarkus paths
        bc.setBasePath("/");
        new RestOpenApiSupport().initOpenApi(bc, options);
    }

    private static String getPathPrefix(RestConfiguration rc) {
        Config config = ConfigProvider.getConfig();
        String rootPath = config.getOptionalValue("quarkus.http.root-path", String.class).orElse("/");
        String contextPath = Optional.ofNullable(rc.getContextPath())
                .or(() -> config.getOptionalValue("camel.rest.context-path", String.class))
                .or(() -> config.getOptionalValue("camel.rest.contextPath", String.class))
                .orElse("");
        String component = Optional.ofNullable(rc.getComponent())
                .or(() -> config.getOptionalValue("camel.rest.component", String.class))
                .orElse("");

        if (component.equals("servlet")) {
            String servletContextPath = config.getOptionalValue("quarkus.servlet.context-path", String.class).orElse("/");
            // The servlet consumer ignores the REST context path, so the servlet URL pattern takes precedence
            List<String> urlPatterns = config.getOptionalValues("quarkus.camel.servlet.url-patterns", String.class)
                    .orElse(List.of());
            if (urlPatterns.size() == 1) {
                contextPath = urlPatterns.get(0).replaceAll("/?\\*$", "");
            }
            return getPathPrefix(rootPath, servletContextPath, contextPath);
        }

        if (!component.isEmpty() && !component.equals("platform-http")) {
            LOGGER.warn("The Camel REST paths in the OpenAPI document may be wrong for REST component {}."
                    + " Only platform-http and servlet are supported.", component);
        }
        return getPathPrefix(rootPath, contextPath);
    }

    static String getPathPrefix(String... paths) {
        StringBuilder prefix = new StringBuilder();
        for (String path : paths) {
            String segment = FileUtil.stripLeadingSeparator(FileUtil.stripTrailingSeparator(path));
            if (segment != null && !segment.isEmpty()) {
                prefix.append('/').append(segment);
            }
        }
        return prefix.toString();
    }

    private static void prefixPaths(io.swagger.v3.oas.models.OpenAPI openApi, String prefix) {
        if (prefix.isEmpty() || openApi.getPaths() == null) {
            return;
        }

        io.swagger.v3.oas.models.Paths paths = new io.swagger.v3.oas.models.Paths();
        openApi.getPaths().forEach((path, item) -> paths.addPathItem(prefix + path, item));
        paths.setExtensions(openApi.getPaths().getExtensions());
        openApi.setPaths(paths);
    }
}
