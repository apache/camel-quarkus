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
package org.apache.camel.quarkus.component.langchain4j.content.retriever;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.spi.CDI;
import org.apache.camel.CamelContext;
import org.apache.camel.RuntimeCamelException;
import org.apache.camel.component.langchain4j.core.rag.CamelContentRetriever;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.ConfigValue;
import org.jboss.logging.Logger;

/**
 * The retrievers declared in configuration and with {@link Retriever @Retriever}, created once and registered with
 * the Camel context, which starts and stops them.
 */
public class CamelRetrievers {

    public record BuilderEntry(String name, String className, String methodName) {
    }

    private static final Logger LOG = Logger.getLogger(CamelRetrievers.class);

    private static final String CONFIG_PREFIX = "quarkus.camel.langchain4j.retriever.";
    // the properties of RetrieverRunTimeConfig.RetrieverConfig
    private static final List<String> RUNTIME_PROPERTIES = List.of("uri", "timeout", "on-error", "max-results", "max-chars",
            "concurrency", "queue-capacity", "document-id-key");

    private final Set<String> configNames;
    private final Map<String, BuilderEntry> builders = new HashMap<>();
    private final Map<String, CamelContentRetriever> retrievers = new HashMap<>();
    // the retrievers whose creation is in progress, in creation order, to name a dependency cycle
    private final Set<String> creating = new LinkedHashSet<>();
    private CamelContext camelContext;

    public CamelRetrievers(Set<String> configNames, List<BuilderEntry> builders) {
        this.configNames = configNames;
        builders.forEach(entry -> this.builders.put(entry.name(), entry));
    }

    public boolean contains(String name) {
        return configNames.contains(name) || builders.containsKey(name);
    }

    /**
     * Creates every retriever, so that a URI the Camel context cannot resolve fails the context start rather than the
     * first call; a resolvable endpoint with no consumer, such as a mistyped {@code direct:} route, still fails each
     * call.
     */
    public synchronized void createAll(CamelContext camelContext) {
        this.camelContext = camelContext;
        warnUnknownConfiguration();
        Set<String> declared = new TreeSet<>(configNames);
        declared.addAll(builders.keySet());
        declared.forEach(this::retriever);
    }

    /**
     * Runtime settings for a name no declared retriever matches would be silently ignored, most likely a typo:
     * warn, as {@link #rejectConfiguration} fails the opposite case.
     */
    private void warnUnknownConfiguration() {
        Set<String> unknown = new TreeSet<>(
                Arc.container().instance(RetrieverRunTimeConfig.class).get().retrievers().keySet());
        unknown.removeIf(this::contains);
        if (!unknown.isEmpty()) {
            Set<String> declared = new TreeSet<>(configNames);
            declared.addAll(builders.keySet());
            LOG.warnf("Ignoring the configuration of the Camel retrievers %s: no retriever of that name is declared. "
                    + "Declare each one with quarkus.camel.langchain4j.retriever.<name>.uri or @Retriever(\"<name>\"); "
                    + "declared retrievers: %s", unknown, declared);
        }
    }

    /**
     * The retriever, created on demand: a {@code @Retriever} declaring bean can inject another retriever by name, so
     * one may be requested while {@link #createAll} is still creating its own. A retriever can only be created once
     * the Camel context exists, so a bean initialized before the Camel runtime starts must resolve it lazily.
     */
    public synchronized CamelContentRetriever retriever(String name) {
        CamelContentRetriever retriever = retrievers.get(name);
        if (retriever != null) {
            return retriever;
        }
        if (camelContext == null) {
            throw new IllegalStateException("Camel retriever '" + name + "' requested before the Camel context exists");
        }
        if (!creating.add(name)) {
            throw new IllegalStateException(
                    "Circular dependency between Camel retrievers: " + String.join(" -> ", creating) + " -> " + name);
        }
        try {
            return create(name);
        } finally {
            creating.remove(name);
        }
    }

    private CamelContentRetriever create(String name) {
        CamelContentRetriever retriever;
        ArcContainer container = Arc.container();
        if (configNames.contains(name)) {
            RetrieverRunTimeConfig.RetrieverConfig config = container.instance(RetrieverRunTimeConfig.class).get()
                    .retrievers().get(name);
            // absent when the URI was only supplied at build time, where it declares the retriever
            String uri = config != null ? config.uri().orElse(null) : null;
            if (uri == null) {
                throw new IllegalStateException("Camel retriever '" + name + "' has no endpoint at runtime: set "
                        + CONFIG_PREFIX + propertyKey(name) + ".uri");
            }
            try {
                retriever = new CamelContentRetriever(camelContext, name, uri);
                configure(retriever, config);
            } catch (IllegalArgumentException e) {
                // the Camel setter names the value, not the retriever or the property, which is hard to trace
                // with several retrievers
                throw invalidSetting(name, CONFIG_PREFIX + propertyKey(name) + ".*", e);
            }
        } else if (builders.containsKey(name)) {
            rejectConfiguration(name);
            BuilderEntry entry = builders.get(name);
            try {
                RetrieverSpec spec = invoke(entry);
                retriever = new CamelContentRetriever(camelContext, name, spec.uri());
                spec.configure(retriever);
            } catch (IllegalArgumentException e) {
                throw invalidSetting(name, "@Retriever method " + entry.className() + "#" + entry.methodName(), e);
            }
        } else {
            throw new IllegalArgumentException("No Camel retriever named '" + name + "'");
        }
        try {
            // started with the context, or now when it already runs
            camelContext.addService(retriever);
        } catch (Exception e) {
            throw RuntimeCamelException.wrapRuntimeCamelException(e);
        }
        retrievers.put(name, retriever);
        return retriever;
    }

    private static IllegalArgumentException invalidSetting(String name, String location, IllegalArgumentException cause) {
        return new IllegalArgumentException("Invalid setting for the Camel retriever '" + name + "' (" + location
                + "): " + cause.getMessage(), cause);
    }

    // a name with a dot is quoted in a property name
    private static String propertyKey(String name) {
        return name.contains(".") ? "\"" + name + "\"" : name;
    }

    private static void configure(CamelContentRetriever retriever, RetrieverRunTimeConfig.RetrieverConfig config) {
        retriever.setDocumentIdKey(config.documentIdKey().orElse(null))
                .setTimeout(config.timeout())
                .setOnError(config.onError())
                .setMaxResults(config.maxResults())
                .setMaxChars(config.maxChars())
                .setConcurrency(config.concurrency())
                .setQueueCapacity(config.queueCapacity());
    }

    /**
     * Every setting of a {@code @Retriever} retriever comes from its {@link RetrieverSpec}: configuration for it would be
     * quietly overruled, so it fails the startup instead, as for an {@code @Ingest} pipeline's source. Values from the
     * mapping defaults (lowest ordinal) do not count; environment variables do.
     */
    private static void rejectConfiguration(String name) {
        Config config = ConfigProvider.getConfig();
        // a name with a dot is quoted in a property name
        String prefix = CONFIG_PREFIX + propertyKey(name) + ".";
        List<String> keys = new ArrayList<>();
        for (String property : RUNTIME_PROPERTIES) {
            ConfigValue value = config.getConfigValue(prefix + property);
            if (value.getValue() != null && value.getSourceOrdinal() > Integer.MIN_VALUE) {
                keys.add(prefix + property);
            }
        }
        if (!keys.isEmpty()) {
            throw new IllegalStateException("Camel retriever '" + name + "' is declared with @Retriever, so its "
                    + "settings come from its RetrieverSpec. Remove " + keys + ", or declare the retriever in "
                    + "configuration instead.");
        }
    }

    // the @Consume pattern, as for @Ingest: validated at build time, registered for reflection, run once at startup
    private static RetrieverSpec invoke(BuilderEntry entry) {
        try {
            Class<?> declaringClass = Thread.currentThread().getContextClassLoader().loadClass(entry.className());
            Instance.Handle<?> bean = CDI.current().select(declaringClass).getHandle();
            try {
                Method method = declaringClass.getDeclaredMethod(entry.methodName());
                method.setAccessible(true);
                RetrieverSpec spec = (RetrieverSpec) method.invoke(bean.get());
                if (spec == null) {
                    throw new IllegalStateException("@Retriever method " + entry.className() + "#" + entry.methodName()
                            + " returned null for retriever '" + entry.name() + "'");
                }
                return spec;
            } finally {
                // a @Dependent declaring bean exists only for this call and would otherwise never be destroyed
                if (Dependent.class.equals(bean.getBean().getScope())) {
                    bean.destroy();
                }
            }
        } catch (InvocationTargetException e) {
            // the method rejected a value: let create() report it with the retriever and the method
            if (e.getCause() instanceof IllegalArgumentException argument) {
                throw argument;
            }
            throw failedInvocation(entry, e);
        } catch (ReflectiveOperationException e) {
            throw failedInvocation(entry, e);
        }
    }

    private static IllegalStateException failedInvocation(BuilderEntry entry, ReflectiveOperationException e) {
        return new IllegalStateException("Failed to invoke @Retriever method " + entry.className() + "#"
                + entry.methodName() + " for retriever '" + entry.name() + "'", e);
    }
}
