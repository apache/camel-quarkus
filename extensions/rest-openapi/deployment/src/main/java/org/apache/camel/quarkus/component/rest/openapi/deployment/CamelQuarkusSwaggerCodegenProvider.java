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

package org.apache.camel.quarkus.component.rest.openapi.deployment;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import io.quarkus.bootstrap.prebuild.CodeGenException;
import io.quarkus.deployment.CodeGenContext;
import io.quarkus.deployment.CodeGenProvider;
import io.smallrye.config.Config;
import io.smallrye.config.SmallRyeConfig;
import io.swagger.codegen.v3.ClientOptInput;
import io.swagger.codegen.v3.CodegenArgument;
import io.swagger.codegen.v3.CodegenConstants;
import io.swagger.codegen.v3.DefaultGenerator;
import io.swagger.codegen.v3.config.CodegenConfigurator;
import org.apache.camel.quarkus.rest.openapi.runtime.RestOpenApiBuildTimeConfig;
import org.apache.camel.quarkus.rest.openapi.runtime.RestOpenApiBuildTimeConfig.CodeGenConfig;
import org.jboss.logging.Logger;

import static io.swagger.codegen.v3.generators.features.BeanValidationFeatures.USE_BEANVALIDATION;
import static io.swagger.codegen.v3.generators.features.NotNullAnnotationFeatures.NOT_NULL_JACKSON_ANNOTATION;

public class CamelQuarkusSwaggerCodegenProvider implements CodeGenProvider {
    private static final Logger LOG = Logger.getLogger(CamelQuarkusSwaggerCodegenProvider.class);
    private static final String CLASSPATH_SCHEME = "classpath:";
    private static final Pattern URI_SCHEME = Pattern.compile("[a-zA-Z][a-zA-Z0-9+.-]+:");

    @Override
    public String providerId() {
        return "camel-quarkus-rest-openapi";
    }

    @Override
    public String[] inputExtensions() {
        return new String[] { "json", "yaml" };
    }

    @Override
    public String inputDirectory() {
        return "openapi";
    }

    @Override
    public boolean shouldRun(Path sourceDir, Config config) {
        return Files.isDirectory(sourceDir)
                || config.getOptionalValue("quarkus.camel.openapi.codegen.locations", String.class).isPresent();
    }

    @Override
    public boolean trigger(CodeGenContext context) throws CodeGenException {
        final CodeGenConfig config = context.config()
                .unwrap(SmallRyeConfig.class)
                .getConfigMapping(RestOpenApiBuildTimeConfig.class)
                .codegen();

        if (!config.enabled()) {
            LOG.info("Skipping " + this.getClass() + " invocation on user's request");
            return false;
        }

        try {
            Set<String> specFiles = new HashSet<>();
            if (Files.isDirectory(context.inputDir())) {
                try (Stream<Path> protoFilesPaths = Files.walk(context.inputDir())) {
                    protoFilesPaths
                            .filter(Files::isRegularFile)
                            .filter(s -> s.toString().endsWith("json") || s.toString().endsWith("yaml"))
                            .map(Path::normalize)
                            .map(Path::toAbsolutePath)
                            .map(Path::toString)
                            .forEach(specFiles::add);
                }
            }

            if (config.locations().isPresent()) {
                for (String location : config.locations().get().split(",")) {
                    location = location.trim();
                    if (!location.isEmpty()) {
                        specFiles.add(resolveLocation(location));
                    }
                }
            }

            for (String specFile : specFiles) {
                LOG.infof("Generating models for %s", specFile);
                CodegenConfigurator configurator = new CodegenConfigurator();
                configurator.setLang("quarkus");
                configurator.setLibrary("quarkus3");
                configurator.setModelPackage(config.modelPackage());
                configurator.setInputSpecURL(specFile);
                configurator.setOutputDir(context.outDir().toAbsolutePath().toString());
                System.setProperty(CodegenConstants.MODELS, config.models().orElse(""));
                configurator.getCodegenArguments()
                        .add(new CodegenArgument().option(CodegenConstants.API_DOCS_OPTION).type("boolean").value("false"));
                configurator.getCodegenArguments()
                        .add(new CodegenArgument().option(CodegenConstants.MODEL_DOCS_OPTION).type("boolean").value("false"));

                if (config.useBeanValidation()) {
                    configurator.getAdditionalProperties().put(USE_BEANVALIDATION, true);
                }

                if (config.notNullJackson()) {
                    configurator.getAdditionalProperties().put(NOT_NULL_JACKSON_ANNOTATION, true);
                }

                if (config.ignoreUnknownProperties()) {
                    configurator.getAdditionalProperties().put("ignoreUnknownProperties", true);
                }

                config.additionalProperties().forEach((key, value) -> {
                    if (configurator.getAdditionalProperties().containsKey(key)) {
                        LOG.warn("Overriding existing property: " + key + " with value: " + value);
                    }

                    if (value.equals("true") || value.equals("false")) {
                        configurator.getAdditionalProperties().put(key, Boolean.parseBoolean(value));
                    } else {
                        configurator.getAdditionalProperties().put(key, value);
                    }
                });

                configurator.setTypeMappings(config.typeMappings());

                final ClientOptInput input = configurator.toClientOptInput();
                new DefaultGenerator().opts(input).generate();
            }
            return true;
        } catch (IOException e) {
            throw new CodeGenException(
                    "Failed to generate java files from json file in " + context.inputDir().toAbsolutePath(), e);
        }
    }

    /**
     * Resolves a quarkus.camel.openapi.codegen.locations entry to a file path.
     * Entries with the file: scheme are file URLs. Other entries are classpath resources, with an optional classpath:
     * prefix. An entry with any other scheme is rejected, unless it names an existing classpath resource such as
     * veg:v1.json.
     */
    static String resolveLocation(String location) throws CodeGenException {
        final String scheme = URI_SCHEME.matcher(location).lookingAt() ? location.substring(0, location.indexOf(':')) : null;
        final URL url;
        if (!"file".equalsIgnoreCase(scheme)) {
            final boolean classpathScheme = location.startsWith(CLASSPATH_SCHEME);
            String resource = classpathScheme ? location.substring(CLASSPATH_SCHEME.length()) : location;
            if (resource.startsWith("/")) {
                resource = resource.substring(1);
            }
            url = Thread.currentThread().getContextClassLoader().getResource(resource);
            if (url == null) {
                if (scheme != null && !classpathScheme) {
                    // The location is not included in the message, as URLs may hold credentials
                    throw new CodeGenException("The " + scheme + ": scheme of an OpenAPI spec location in"
                            + " quarkus.camel.openapi.codegen.locations is not supported."
                            + " Use a classpath resource or a file: URL");
                }
                throw new CodeGenException("Could not find the OpenAPI spec " + location
                        + " from quarkus.camel.openapi.codegen.locations on the classpath."
                        + " Use a file: URL for files outside the classpath");
            }
            if (!"file".equals(url.getProtocol())) {
                throw new CodeGenException("The OpenAPI spec " + location
                        + " from quarkus.camel.openapi.codegen.locations is not supported."
                        + " Classpath resources must be on the file system, not inside a " + url.getProtocol() + " archive");
            }
        } else {
            try {
                url = new URI(location).toURL();
            } catch (URISyntaxException | MalformedURLException | IllegalArgumentException e) {
                throw new CodeGenException("Invalid OpenAPI spec location " + location
                        + " in quarkus.camel.openapi.codegen.locations", e);
            }
        }

        final Path path;
        try {
            path = Path.of(url.toURI());
        } catch (URISyntaxException | IllegalArgumentException e) {
            throw new CodeGenException("Invalid OpenAPI spec location " + location
                    + " in quarkus.camel.openapi.codegen.locations", e);
        }
        if (!Files.isRegularFile(path)) {
            throw new CodeGenException("Could not find the OpenAPI spec " + location
                    + " from quarkus.camel.openapi.codegen.locations");
        }
        return path.toAbsolutePath().toString();
    }
}
