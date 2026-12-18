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
package org.apache.camel.quarkus.component.langchain4j.ingest.deployment;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.quarkus.arc.deployment.AdditionalBeanBuildItem;
import io.quarkus.arc.deployment.BeanArchiveIndexBuildItem;
import io.quarkus.arc.deployment.BeanDiscoveryFinishedBuildItem;
import io.quarkus.arc.deployment.InvokerFactoryBuildItem;
import io.quarkus.arc.deployment.SyntheticBeanBuildItem;
import io.quarkus.arc.deployment.SyntheticBeansRuntimeInitBuildItem;
import io.quarkus.arc.deployment.ValidationPhaseBuildItem.ValidationErrorBuildItem;
import io.quarkus.arc.processor.BeanInfo;
import io.quarkus.arc.processor.BeanResolver;
import io.quarkus.arc.processor.DotNames;
import io.quarkus.arc.processor.InvokerInfo;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.Consume;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.ApplicationArchivesBuildItem;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.deployment.recording.RecorderContext;
import io.quarkus.runtime.RuntimeValue;
import io.quarkus.runtime.configuration.ConfigurationException;
import jakarta.enterprise.inject.AmbiguousResolutionException;
import jakarta.enterprise.invoke.Invoker;
import jakarta.inject.Singleton;
import org.apache.camel.quarkus.component.langchain4j.ingest.Ingest;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestBuildTimeConfig;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestBuilderPipelines;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestMethodFailure;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestPipeline;
import org.apache.camel.quarkus.component.langchain4j.ingest.IngestRoutes;
import org.apache.camel.quarkus.component.langchain4j.ingest.Langchain4jIngestRecorder;
import org.apache.camel.quarkus.core.deployment.spi.CamelContextBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.CamelRuntimeTaskBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.CamelServiceBuildItem;
import org.apache.camel.quarkus.core.deployment.util.CamelSupport;
import org.apache.camel.quarkus.core.deployment.util.PathFilter;
import org.apache.camel.util.URISupport;
import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.ClassType;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;
import org.jboss.jandex.MethodInfo;

class Langchain4jIngestProcessor {

    // an empty qualifier set would match beans of any qualifier
    private static final AnnotationInstance DEFAULT_QUALIFIER = AnnotationInstance.create(DotNames.DEFAULT, null,
            List.of());

    private static final String FEATURE = "camel-langchain4j-ingest";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    AdditionalBeanBuildItem beans() {
        return AdditionalBeanBuildItem.builder()
                .addBeanClasses(IngestRoutes.class)
                .setUnremovable()
                .build();
    }

    /**
     * The composition resolves its catalog Kamelets at runtime, so a native image needs their
     * YAML whatever {@code quarkus.camel.kamelet.identifiers} narrows the kamelet extension to.
     */
    @BuildStep
    NativeImageResourceBuildItem ingestKamelets() {
        return new NativeImageResourceBuildItem(IngestRoutes.KAMELETS.stream()
                .map(id -> "kamelets/" + id + ".kamelet.yaml")
                .toList());
    }

    /**
     * {@code #class:} beans are instantiated reflectively, which native mode allows only for
     * registered classes: the two camel-core repositories the documentation recommends, plus
     * every {@code IdempotentRepository} implementation the Jandex index knows — application
     * classes always, third-party ones when their jar carries an index.
     */
    @BuildStep
    void repositoryReflection(CombinedIndexBuildItem combinedIndex,
            BuildProducer<ReflectiveClassBuildItem> reflectiveClasses) {
        Set<String> repositories = new HashSet<>(Set.of(
                "org.apache.camel.support.processor.idempotent.MemoryIdempotentRepository",
                "org.apache.camel.support.processor.idempotent.FileIdempotentRepository"));
        combinedIndex.getIndex()
                .getAllKnownImplementations(DotName.createSimple("org.apache.camel.spi.IdempotentRepository"))
                .stream()
                .filter(repository -> !Modifier.isAbstract(repository.flags()))
                .map(repository -> repository.name().toString())
                .forEach(repositories::add);
        reflectiveClasses.produce(ReflectiveClassBuildItem.builder(repositories.toArray(new String[0]))
                .methods()
                .build());
    }

    /**
     * Discovers {@code @Ingest} builder methods: validated here (name charset, return type, no
     * parameters, unique names, no collision with configuration-declared pipelines). Violations are
     * reported as {@link ValidationErrorBuildItem}s — the channel every build-time check of this
     * extension uses, so dev and test mode see them too, and all of them at once.
     *
     * <p>
     * The methods that pass are carried to {@link #createBuilderPipelineInvokers} as build items:
     * generating their invokers needs the beans registered, which this step, by adding the declaring
     * classes as beans, is still deciding.
     */
    @BuildStep
    void discoverBuilderPipelines(
            CombinedIndexBuildItem combinedIndex,
            IngestBuildTimeConfig config,
            BuildProducer<AdditionalBeanBuildItem> beans,
            BuildProducer<IngestBuilderMethodBuildItem> builderMethods,
            BuildProducer<ValidationErrorBuildItem> validationErrors) {

        DotName ingestAnnotation = DotName.createSimple(Ingest.class.getName());
        DotName pipelineType = DotName.createSimple(IngestPipeline.class.getName());

        Set<String> names = new HashSet<>();
        Set<String> beanClasses = new HashSet<>();

        for (AnnotationInstance annotation : combinedIndex.getIndex().getAnnotations(ingestAnnotation)) {
            if (annotation.target().kind() != AnnotationTarget.Kind.METHOD) {
                continue;
            }
            MethodInfo method = annotation.target().asMethod();
            String name = annotation.value().asString();
            String location = method.declaringClass().name() + "#" + method.name();

            if (name.isBlank()) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Ingest on " + location + " has a blank pipeline name")));
                continue;
            }
            // the charset IngestRoutes holds configured names to at startup: the name ends up in
            // Kamelet URIs and registry references, and an @Ingest name is known already here
            if (!name.matches(IngestRoutes.NAME_PATTERN)) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Ingest on " + location + " has pipeline name '" + name
                                + "', which may only contain letters, digits, '.', '_' and '-'")));
                continue;
            }
            if (!method.returnType().name().equals(pipelineType)) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Ingest method " + location + " must return " + IngestPipeline.class.getSimpleName())));
                continue;
            }
            if (!method.parameters().isEmpty()) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Ingest method " + location + " must take no parameters")));
                continue;
            }
            // the method is invoked on a CDI bean instance, which a static method would bypass
            // and a private one would run against the client proxy, seeing null injected fields
            if (Modifier.isPrivate(method.flags()) || Modifier.isStatic(method.flags())) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Ingest method " + location + " must not be private or static")));
                continue;
            }
            // a client proxy can neither override a final method nor extend a final class, so on
            // a normal-scoped bean the call would silently run against the proxy's null fields
            if (Modifier.isFinal(method.flags()) || Modifier.isFinal(method.declaringClass().flags())) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Ingest method " + location + " must not be final, nor declared on a final class")));
                continue;
            }
            // the invoker targets the method as declared on the bean class hierarchy, which an
            // interface default method is not part of
            if (Modifier.isInterface(method.declaringClass().flags())) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Ingest method " + location + " must not be declared on an interface")));
                continue;
            }
            if (!names.add(name) || config.pipelines().containsKey(name)) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + name + "' is declared more than once "
                                + "(builder and/or configuration). Pipeline names must be unique.")));
                continue;
            }

            builderMethods.produce(new IngestBuilderMethodBuildItem(name, method));
            beanClasses.add(method.declaringClass().name().toString());
        }

        if (!beanClasses.isEmpty()) {
            beans.produce(AdditionalBeanBuildItem.builder()
                    .addBeanClasses(beanClasses.toArray(new String[0]))
                    .setUnremovable()
                    .build());
        }
    }

    /**
     * One ArC invoker per {@code @Ingest} method, so the method is called without reflection and a
     * {@code @Dependent} declaring bean is destroyed after the call.
     *
     * <p>
     * The invoker targets the bean a {@code @Default} lookup of the declaring class resolves, an
     * enabled alternative such as a test {@code @Mock} subclass included. A
     * declaring class with no such bean, or with several, fails the build; so does one whose bean
     * comes from a producer, as an invoker needs a class bean.
     */
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    void createBuilderPipelineInvokers(
            BeanDiscoveryFinishedBuildItem beanDiscovery,
            BeanArchiveIndexBuildItem beanArchiveIndex,
            InvokerFactoryBuildItem invokerFactory,
            List<IngestBuilderMethodBuildItem> builderMethods,
            Langchain4jIngestRecorder recorder,
            RecorderContext recorderContext,
            BuildProducer<SyntheticBeanBuildItem> syntheticBeans,
            BuildProducer<ValidationErrorBuildItem> validationErrors) {

        List<String> flatEntries = new ArrayList<>(builderMethods.size() * 3);
        List<RuntimeValue<Invoker<Object, Object>>> invokers = new ArrayList<>(builderMethods.size());
        // resolved once per declaring class, so a class with several methods reports one error
        Map<DotName, BeanInfo> resolvedBeans = new HashMap<>();
        Set<DotName> failedClasses = new HashSet<>();
        for (IngestBuilderMethodBuildItem builderMethod : builderMethods) {
            MethodInfo method = builderMethod.getMethod();
            DotName className = method.declaringClass().name();
            if (failedClasses.contains(className)) {
                continue;
            }
            BeanInfo bean = resolvedBeans.get(className);
            if (bean == null) {
                List<BeanInfo> beans = defaultBeans(beanDiscovery, className);
                if (beans.size() != 1) {
                    List<String> described = beans.stream().map(Langchain4jIngestProcessor::describe).sorted().toList();
                    validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                            "@Ingest method of " + className + " must be declared on a class with exactly one @Default "
                                    + "CDI bean, but " + (described.isEmpty() ? "none resolves"
                                            : described.size() + " resolve: " + described)
                                    + ". Remove custom qualifiers from the class, or declare the method on the bean "
                                    + "that resolves alone.")));
                    failedClasses.add(className);
                    continue;
                }
                if (!beans.get(0).isClassBean()) {
                    validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                            "@Ingest method of " + className + " must be declared on a class bean, but its @Default bean is "
                                    + describe(beans.get(0)) + ". Declare the method on the class of a bean that "
                                    + "resolves with @Default.")));
                    failedClasses.add(className);
                    continue;
                }
                bean = beans.get(0);
                resolvedBeans.put(className, bean);
            }
            InvokerInfo invoker = invokerFactory
                    .createInvoker(bean, beanArchiveMethod(beanArchiveIndex.getIndex(), bean, method))
                    .withInstanceLookup()
                    .withExceptionTransformer(IngestMethodFailure.class, "wrap")
                    .build();
            flatEntries.add(builderMethod.getName());
            flatEntries.add(method.declaringClass().name().toString());
            flatEntries.add(method.name());
            // getClassName() is deprecated for removal; the recorder needs the binary name of the class descriptor
            String descriptor = invoker.getClassDesc().descriptorString();
            invokers.add(recorderContext.newInstance(descriptor.substring(1, descriptor.length() - 1).replace('/', '.')));
        }

        syntheticBeans.produce(SyntheticBeanBuildItem.configure(IngestBuilderPipelines.class)
                .scope(Singleton.class)
                .unremovable()
                .setRuntimeInit()
                .runtimeValue(recorder.createBuilderPipelines(flatEntries, invokers))
                .done());
    }

    /**
     * The beans a {@code @Default} lookup of the class resolves, with the CDI ambiguity rules
     * applied: one bean when the lookup resolves; otherwise none, or every candidate when the
     * ambiguity remains.
     */
    private static List<BeanInfo> defaultBeans(BeanDiscoveryFinishedBuildItem beanDiscovery, DotName className) {
        BeanResolver resolver = beanDiscovery.getBeanResolver();
        Set<BeanInfo> beans = resolver.resolveBeans(ClassType.create(className), DEFAULT_QUALIFIER);
        if (beans.size() > 1) {
            try {
                return List.of(resolver.resolveAmbiguity(beans));
            } catch (AmbiguousResolutionException e) {
                // reported with the candidates
            }
        }
        return List.copyOf(beans);
    }

    /**
     * The method as the bean archive index holds it, found from the bean class up: ArC matches the
     * target method of an invoker against that index by identity, and the combined index may hold
     * another copy of the class.
     */
    private static MethodInfo beanArchiveMethod(IndexView index, BeanInfo bean, MethodInfo method) {
        ClassInfo clazz = bean.getImplClazz();
        while (clazz != null) {
            if (clazz.name().equals(method.declaringClass().name())) {
                MethodInfo found = clazz.method(method.name(), method.parameterTypes());
                return found != null ? found : method;
            }
            clazz = clazz.superName() != null ? index.getClassByName(clazz.superName()) : null;
        }
        return method;
    }

    private static String describe(BeanInfo bean) {
        return bean.getBeanClass() != null ? bean.getBeanClass().toString() : bean.getIdentifier();
    }

    /**
     * The pre-start half of the component-presence check: recorded as a Camel runtime task, it
     * runs after ArC is fully initialised but before the Camel runtime is assembled — and thus
     * before Camel Main binds {@code camel.component.*} properties, whose failure for a missing
     * component would otherwise preempt the friendlier add-extension hint.
     */
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    @Consume(SyntheticBeansRuntimeInitBuildItem.class)
    CamelRuntimeTaskBuildItem checkComponentsPresent(Langchain4jIngestRecorder recorder,
            CamelContextBuildItem camelContext) {
        recorder.checkComponentsPresent(camelContext.getCamelContext());
        return new CamelRuntimeTaskBuildItem("langchain4j-ingest-components");
    }

    /**
     * A pipeline whose consumer URI names a component that is not on the classpath stops the
     * build, naming the artifact that fixes it rather than failing at startup. The same goes for
     * the {@code parser} value and its component. Only configured pipelines can be checked: a
     * builder-declared pipeline composes its URI and parser at startup, where the pre-start
     * task above applies the same hint. Component services are REGISTRY-destination, so they are
     * read from the application archives directly — they never appear among the DISCOVERY
     * {@code CamelServiceBuildItem}s.
     */
    @BuildStep
    void validateConnectorsPresent(IngestBuildTimeConfig config, ApplicationArchivesBuildItem applicationArchives,
            BuildProducer<ValidationErrorBuildItem> validationErrors) {
        PathFilter pathFilter = new PathFilter.Builder()
                .include("META-INF/services/org/apache/camel/component/*")
                .build();
        Set<String> components = CamelSupport.services(applicationArchives, pathFilter)
                .map(CamelServiceBuildItem::getName)
                .collect(Collectors.toSet());

        for (Map.Entry<String, IngestBuildTimeConfig.PipelineBuildTimeConfig> entry : config.pipelines().entrySet()) {
            String parser = entry.getValue().parser().orElse(null);
            if (parser != null) {
                if (!IngestPipeline.SUPPORTED_PARSERS.contains(parser)) {
                    validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                            "Ingestion pipeline '" + entry.getKey() + "' sets parser '" + parser
                                    + "'. Supported parsers: "
                                    + IngestPipeline.SUPPORTED_PARSERS.stream().sorted()
                                            .collect(Collectors.joining(", ")))));
                } else if (!components.contains(parser)) {
                    validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                            "Ingestion pipeline '" + entry.getKey() + "' parses with '" + parser
                                    + "', but the Camel component '" + parser + "' is not on the classpath. "
                                    + "Add the extension that provides it, e.g. org.apache.camel.quarkus:camel-quarkus-"
                                    + parser)));
                }
            }
            String uri = entry.getValue().source().uri().orElse(null);
            if (uri == null) {
                continue;
            }
            int colon = uri.indexOf(':');
            String scheme = colon < 1 ? uri : uri.substring(0, colon);
            // a placeholder resolves at startup, so its scheme cannot be known here
            if (scheme.contains("{{") || scheme.contains("$")) {
                continue;
            }
            if (!components.contains(scheme)) {
                // the URI is sanitized: a consumer URI may legitimately carry credentials, and a
                // build log is no place for them. The artifact hint is a heuristic - multi-scheme
                // components (smtp -> camel-quarkus-mail) name their extension differently
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + entry.getKey() + "' consumes from '"
                                + URISupport.sanitizeUri(uri) + "', but the Camel component '" + scheme
                                + "' is not on the classpath. Add the extension that provides it, e.g. "
                                + "org.apache.camel.quarkus:camel-quarkus-" + scheme)));
            }
        }
    }

    /**
     * What can be decided from build-time configuration fails here, at build time, with the fix in
     * the message — never silently at runtime.
     */
    @BuildStep
    void validatePipelines(IngestBuildTimeConfig config, BuildProducer<ValidationErrorBuildItem> validationErrors) {
        for (Map.Entry<String, IngestBuildTimeConfig.PipelineBuildTimeConfig> entry : config.pipelines().entrySet()) {
            IngestBuildTimeConfig.PipelineBuildTimeConfig pipeline = entry.getValue();
            // as in the component, the splitter sizes and the batch size are not validated where they do not apply
            boolean media = "media".equalsIgnoreCase(pipeline.modality());

            if (!media && (pipeline.maxSegmentSize() <= 0 || pipeline.maxOverlapSize() < 0
                    || pipeline.maxOverlapSize() >= pipeline.maxSegmentSize())) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + entry.getKey() + "': max-segment-size must be positive and "
                                + "max-overlap-size must be smaller than it (got " + pipeline.maxSegmentSize()
                                + " / " + pipeline.maxOverlapSize() + ")")));
            }

            if (!media && pipeline.embeddingBatchSize() < 1) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + entry.getKey() + "': embedding-batch-size must be positive (got "
                                + pipeline.embeddingBatchSize() + ")")));
            }

            if (pipeline.maxDocumentSize() < 0) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + entry.getKey() + "': max-document-size must not be negative, 0 "
                                + "meaning no limit (got " + pipeline.maxDocumentSize() + ")")));
            }

            // the component and IngestRoutes check these at startup; a configured pipeline fails the build instead
            if (!media && !"text".equalsIgnoreCase(pipeline.modality())) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + entry.getKey() + "': modality must be 'text' or 'media' (got '"
                                + pipeline.modality() + "')")));
            }
            if (media && pipeline.parser().isPresent()) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + entry.getKey() + "' sets modality 'media' together with a parser. A "
                                + "media document is embedded whole and never parsed; remove one of them.")));
            }
            if (media && pipeline.documentSplitter().isPresent()) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + entry.getKey() + "' sets modality 'media' together with a "
                                + "document-splitter. A media document is embedded whole and never split; remove one "
                                + "of them.")));
            }
            if (!media && pipeline.contentType().isPresent()) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + entry.getKey() + "': content-type only applies to modality 'media' "
                                + "(got '" + pipeline.contentType().get() + "'). Set modality=media, or remove it.")));
            }
            // the component drops the parameters after ';', so a value with nothing before them would silently be unset
            if (pipeline.contentType().isPresent() && pipeline.contentType().get().split(";", 2)[0].isBlank()) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Ingestion pipeline '" + entry.getKey() + "': content-type must not be blank or only parameters "
                                + "(got '" + pipeline.contentType().get() + "')")));
            }
        }
    }
}
