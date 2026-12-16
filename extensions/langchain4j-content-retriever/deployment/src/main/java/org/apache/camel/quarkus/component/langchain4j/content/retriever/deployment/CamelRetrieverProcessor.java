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
package org.apache.camel.quarkus.component.langchain4j.content.retriever.deployment;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import dev.langchain4j.rag.content.retriever.ContentRetriever;
import io.quarkus.arc.deployment.AdditionalBeanBuildItem;
import io.quarkus.arc.deployment.BeanArchiveIndexBuildItem;
import io.quarkus.arc.deployment.BeanDiscoveryFinishedBuildItem;
import io.quarkus.arc.deployment.InvokerFactoryBuildItem;
import io.quarkus.arc.deployment.QualifierRegistrarBuildItem;
import io.quarkus.arc.deployment.SyntheticBeanBuildItem;
import io.quarkus.arc.deployment.SyntheticBeansRuntimeInitBuildItem;
import io.quarkus.arc.deployment.ValidationPhaseBuildItem;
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
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.recording.RecorderContext;
import io.quarkus.runtime.RuntimeValue;
import io.quarkus.runtime.configuration.ConfigurationException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.AmbiguousResolutionException;
import jakarta.enterprise.invoke.Invoker;
import jakarta.inject.Named;
import jakarta.inject.Singleton;
import org.apache.camel.component.langchain4j.core.rag.CamelContentRetriever;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.CamelRetrieverName;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.CamelRetrieverRecorder;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.CamelRetrievers;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.Retriever;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.RetrieverBuildTimeConfig;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.RetrieverMethodFailure;
import org.apache.camel.quarkus.component.langchain4j.content.retriever.RetrieverSpec;
import org.apache.camel.quarkus.component.support.langchain4j.content.retriever.spi.deployment.CamelRetrieverNamesBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.CamelContextBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.CamelRuntimeTaskBuildItem;
import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.ClassType;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;
import org.jboss.jandex.MethodInfo;

/**
 * Camel content retrievers declared in configuration ({@code quarkus.camel.langchain4j.retriever.<name>}) or with
 * {@code @Retriever}: one {@code @Named} {@link ContentRetriever} bean each, registered with the Camel context. They
 * do not need Quarkus LangChain4j: any LangChain4j augmentor can use them.
 */
class CamelRetrieverProcessor {

    private static final String FEATURE = "camel-langchain4j-content-retriever";

    // the name is a bean name, a log label and the camel_retrieval_source of every item
    static final String NAME_PATTERN = "[A-Za-z0-9._-]+";

    private static final DotName CONTENT_RETRIEVER = DotName.createSimple(ContentRetriever.class.getName());

    // an empty qualifier set would match beans of any qualifier
    private static final AnnotationInstance DEFAULT_QUALIFIER = AnnotationInstance.create(DotNames.DEFAULT, null,
            List.of());

    private static final DotName CAMEL_RETRIEVER_NAME = DotName.createSimple(CamelRetrieverName.class.getName());

    // the scopes whose context is active when the retrievers are created, at startup
    private static final Set<DotName> RETRIEVER_DECLARING_SCOPES = Set.of(
            DotName.createSimple(ApplicationScoped.class.getName()),
            DotName.createSimple(Singleton.class.getName()),
            DotName.createSimple(Dependent.class.getName()));

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    // CamelRetrieverName lives in the extension runtime artifact, which ships no Jandex index
    @BuildStep
    QualifierRegistrarBuildItem registerCamelRetrieverNameQualifier() {
        return new QualifierRegistrarBuildItem(
                () -> Map.of(DotName.createSimple(CamelRetrieverName.class.getName()), Set.of()));
    }

    /**
     * Validates the configured names and the {@code @Retriever} methods (name charset, return type, no parameters,
     * unique names), reporting every violation as a {@link ValidationErrorBuildItem}, as the ingest extension does.
     *
     * <p>
     * The valid declarations are carried to {@link #createRetrievers}: generating the invokers of the {@code @Retriever}
     * methods needs the beans registered, which this step, by adding the declaring classes as beans, is still deciding.
     */
    @BuildStep
    void discoverRetrievers(
            CombinedIndexBuildItem combinedIndex,
            RetrieverBuildTimeConfig config,
            BuildProducer<AdditionalBeanBuildItem> beans,
            BuildProducer<CamelRetrieverNamesBuildItem> retrieverNames,
            BuildProducer<CamelRetrieverDeclarationsBuildItem> declarations,
            BuildProducer<ValidationErrorBuildItem> validationErrors) {

        Set<String> names = new TreeSet<>();
        List<String> configNames = new ArrayList<>();
        for (String name : config.retrievers().keySet()) {
            if (!name.matches(NAME_PATTERN)) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Camel retriever name '" + name + "' may only contain letters, digits, '.', '_' and '-'")));
                continue;
            }
            names.add(name);
            configNames.add(name);
        }

        DotName retrieverAnnotation = DotName.createSimple(Retriever.class.getName());
        DotName specType = DotName.createSimple(RetrieverSpec.class.getName());
        Map<String, MethodInfo> builderMethods = new TreeMap<>();
        Set<String> beanClasses = new TreeSet<>();

        for (AnnotationInstance annotation : combinedIndex.getIndex().getAnnotations(retrieverAnnotation)) {
            if (annotation.target().kind() != AnnotationTarget.Kind.METHOD) {
                continue;
            }
            MethodInfo method = annotation.target().asMethod();
            String name = annotation.value().asString();
            String location = method.declaringClass().name() + "#" + method.name();

            if (!name.matches(NAME_PATTERN)) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Retriever on " + location + " has name '" + name
                                + "', which may only contain letters, digits, '.', '_' and '-'")));
                continue;
            }
            if (!method.returnType().name().equals(specType)) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Retriever method " + location + " must return " + RetrieverSpec.class.getSimpleName())));
                continue;
            }
            if (!method.parameters().isEmpty()) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Retriever method " + location + " must take no parameters")));
                continue;
            }
            // invoked on a CDI bean instance: a static method bypasses it, a private or final one would run against
            // the client proxy and see null injected fields, and an interface or abstract class cannot be a bean
            if (Modifier.isPrivate(method.flags()) || Modifier.isStatic(method.flags())
                    || Modifier.isFinal(method.flags()) || Modifier.isFinal(method.declaringClass().flags())
                    || Modifier.isAbstract(method.declaringClass().flags())) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Retriever method " + location
                                + " must not be private, static or final, nor declared on an interface, abstract or "
                                + "final class")));
                continue;
            }
            if (!names.add(name)) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "Camel retriever '" + name + "' is declared more than once (@Retriever and/or "
                                + "configuration). Retriever names must be unique.")));
                continue;
            }
            builderMethods.put(name, method);
            beanClasses.add(method.declaringClass().name().toString());
        }

        if (!beanClasses.isEmpty()) {
            beans.produce(AdditionalBeanBuildItem.builder()
                    .addBeanClasses(beanClasses.toArray(new String[0]))
                    .setUnremovable()
                    .build());
        }

        retrieverNames.produce(new CamelRetrieverNamesBuildItem(names));
        declarations.produce(new CamelRetrieverDeclarationsBuildItem(configNames, builderMethods));
    }

    /**
     * One ArC invoker per {@code @Retriever} method, so the method is called without reflection and a
     * {@code @Dependent} declaring bean is destroyed after the call. A method whose declaring bean does not resolve is
     * skipped: {@link #validateRetrieverDeclaringClasses} fails the build for it.
     */
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    void createRetrievers(
            CamelRetrieverDeclarationsBuildItem declarations,
            BeanDiscoveryFinishedBuildItem beanDiscovery,
            BeanArchiveIndexBuildItem beanArchiveIndex,
            InvokerFactoryBuildItem invokerFactory,
            CamelRetrieverRecorder recorder,
            RecorderContext recorderContext,
            BuildProducer<SyntheticBeanBuildItem> syntheticBeans) {

        Map<String, MethodInfo> builderMethods = declarations.getBuilderMethods();
        List<String> flatBuilders = new ArrayList<>(builderMethods.size() * 3);
        List<RuntimeValue<Invoker<Object, Object>>> invokers = new ArrayList<>(builderMethods.size());
        for (Map.Entry<String, MethodInfo> builderMethod : builderMethods.entrySet()) {
            MethodInfo method = builderMethod.getValue();
            Optional<BeanInfo> bean = declaringBean(beanDiscovery, method.declaringClass().name());
            if (bean.isEmpty()) {
                continue;
            }
            InvokerInfo invoker = invokerFactory
                    .createInvoker(bean.get(), beanArchiveMethod(beanArchiveIndex.getIndex(), bean.get(), method))
                    .withInstanceLookup()
                    .withExceptionTransformer(RetrieverMethodFailure.class, "wrap")
                    .build();
            flatBuilders.add(builderMethod.getKey());
            flatBuilders.add(method.declaringClass().name().toString());
            flatBuilders.add(method.name());
            // getClassName() is deprecated for removal; the recorder needs the binary name of the class descriptor
            String descriptor = invoker.getClassDesc().descriptorString();
            invokers.add(recorderContext.newInstance(descriptor.substring(1, descriptor.length() - 1).replace('/', '.')));
        }

        syntheticBeans.produce(SyntheticBeanBuildItem.configure(CamelRetrievers.class)
                .scope(Singleton.class)
                .unremovable()
                .setRuntimeInit()
                .runtimeValue(recorder.createRetrievers(declarations.getConfigNames(), flatBuilders, invokers))
                .done());
    }

    /**
     * A {@code @Retriever} method runs once, at startup, on a CDI bean instance resolved with {@code @Default}. A
     * declaring class with no such bean, or with several, fails there with an ArC resolution error that names neither
     * the method nor the retriever, so it fails the build instead; so does a scope whose context is not active at
     * startup. The method is called through an ArC invoker, which needs a class bean: a {@code @Default} bean of the
     * declaring type supplied by a producer fails the build too.
     */
    @BuildStep
    void validateRetrieverDeclaringClasses(CamelRetrieverDeclarationsBuildItem declarations,
            BeanDiscoveryFinishedBuildItem beanDiscovery,
            BuildProducer<ValidationErrorBuildItem> validationErrors) {
        Set<DotName> declaringClasses = declarations.getBuilderMethods().values().stream()
                .map(method -> method.declaringClass().name())
                .collect(Collectors.toCollection(TreeSet::new));
        for (DotName className : declaringClasses) {
            List<BeanInfo> beans = defaultBeans(beanDiscovery, className);
            if (beans.size() != 1) {
                List<String> described = beans.stream()
                        .map(CamelRetrieverProcessor::describe)
                        .sorted()
                        .toList();
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Retriever method of " + className + " must be declared on a class with exactly one "
                                + "@Default CDI bean, but " + (described.isEmpty() ? "none resolves"
                                        : described.size() + " resolve: " + described)
                                + ". Remove custom qualifiers from the class, or declare the method on the bean that "
                                + "resolves alone.")));
                continue;
            }
            if (!beans.get(0).isClassBean()) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Retriever method of " + className + " must be declared on a class bean, but its @Default "
                                + "bean is " + describe(beans.get(0)) + ". Declare the method on the class of a bean "
                                + "that resolves with @Default.")));
                continue;
            }
            DotName scope = beans.get(0).getScope() != null ? beans.get(0).getScope().getDotName()
                    : DotName.createSimple(Dependent.class.getName());
            if (!RETRIEVER_DECLARING_SCOPES.contains(scope)) {
                validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                        "@Retriever method of " + className + " must be declared on an @ApplicationScoped, "
                                + "@Singleton or @Dependent bean, but its bean is @" + scope.withoutPackagePrefix()
                                + ": the method runs once, at startup, where no other context is active.")));
            }
        }
    }

    /**
     * The beans a {@code @Default} lookup of the class resolves, with the CDI ambiguity rules applied: one bean when
     * the lookup resolves, possibly an enabled alternative such as a test {@code @Mock} subclass; otherwise none, or
     * every candidate when the ambiguity remains.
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

    // the bean a @Retriever method is invoked on: the declaring type's only @Default bean, if a class bean
    private static Optional<BeanInfo> declaringBean(BeanDiscoveryFinishedBuildItem beanDiscovery, DotName className) {
        List<BeanInfo> beans = defaultBeans(beanDiscovery, className);
        return beans.size() == 1 && beans.get(0).isClassBean() ? Optional.of(beans.get(0)) : Optional.empty();
    }

    /**
     * The method as the bean archive index holds it, found from the bean class up: ArC matches the target method of an
     * invoker against that index by identity, and the combined index may hold another copy of the class.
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
     * A retriever is a {@code @Named} bean and the RAG bridge resolves it as a {@code ContentRetriever} by name. A
     * {@code ContentRetriever} bean with the same name makes that lookup ambiguous, and ArC answers an ambiguity with
     * "unavailable", which the bridge would report as a missing extension; it fails the build instead. Beans of other
     * types share the CDI namespace but not the lookup, so their names may match. {@link BeanInfo#getName()} resolves
     * the implicit name of a {@code @Named} bean that sets no value.
     *
     * <p>
     * The check runs at validation, after the synthetic beans other extensions register exist, and skips the retriever
     * beans of this extension, which are synthetic and named after their retriever too, through their
     * {@code @CamelRetrieverName} qualifier.
     */
    @BuildStep
    void validateRetrieverBeanNames(List<CamelRetrieverNamesBuildItem> retrieverNames,
            ValidationPhaseBuildItem validationPhase,
            BuildProducer<ValidationErrorBuildItem> validationErrors) {
        Set<String> names = collectNames(retrieverNames);
        if (names.isEmpty()) {
            return;
        }
        for (BeanInfo bean : validationPhase.getContext().beans().collect()) {
            String name = nameOf(bean);
            if (name != null && names.contains(name) && isContentRetriever(bean) && !isCamelRetrieverBean(bean)) {
                validationErrors
                        .produce(new ValidationErrorBuildItem(new ConfigurationException(collisionMessage(bean, name))));
            }
        }
    }

    private static Set<String> collectNames(List<CamelRetrieverNamesBuildItem> retrieverNames) {
        return retrieverNames.stream()
                .flatMap(item -> item.getNames().stream())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * {@link BeanInfo#getName()} resolves the name of a class bean, including the implicit name of a {@code @Named}
     * bean that sets no value, but is {@code null} for a synthetic bean, whose name only exists as a qualifier.
     */
    private static String nameOf(BeanInfo bean) {
        String name = bean.getName();
        if (name != null) {
            return name;
        }
        return bean.getQualifier(DotNames.NAMED)
                .map(named -> named.value() != null ? named.value().asString() : null)
                .orElse(null);
    }

    private static String collisionMessage(BeanInfo bean, String name) {
        return "Bean " + describe(bean) + " is named '" + name + "', which collides with the Camel "
                + "retriever '" + name + "'. Both are ContentRetriever beans looked up by name, so "
                + "the lookup would be ambiguous. Rename the bean or the retriever.";
    }

    private static boolean isCamelRetrieverBean(BeanInfo bean) {
        return bean.getQualifiers().stream().anyMatch(qualifier -> qualifier.name().equals(CAMEL_RETRIEVER_NAME));
    }

    private static boolean isContentRetriever(BeanInfo bean) {
        return bean.getTypes().stream().anyMatch(type -> type.name().equals(CONTENT_RETRIEVER));
    }

    /**
     * One bean per retriever, {@code @Named} for lookup and {@code @CamelRetrieverName} to drop the implicit
     * {@code @Default}. Unremovable: an augmentor resolves it programmatically.
     */
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    void retrieverBeans(List<CamelRetrieverNamesBuildItem> retrieverNames, CamelRetrieverRecorder recorder,
            BuildProducer<SyntheticBeanBuildItem> syntheticBeans) {
        for (CamelRetrieverNamesBuildItem names : retrieverNames) {
            for (String name : names.getNames()) {
                syntheticBeans.produce(SyntheticBeanBuildItem.configure(CamelContentRetriever.class)
                        .types(ContentRetriever.class, CamelContentRetriever.class)
                        .scope(Singleton.class)
                        .addQualifier().annotation(Named.class).addValue("value", name).done()
                        .addQualifier().annotation(CamelRetrieverName.class).addValue("value", name).done()
                        .unremovable()
                        .setRuntimeInit()
                        .supplier(recorder.retrieverSupplier(name))
                        .done());
            }
        }
    }

    /**
     * Creates the retrievers before the Camel context starts, so a URI the context cannot resolve fails the startup.
     */
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    @Consume(SyntheticBeansRuntimeInitBuildItem.class)
    CamelRuntimeTaskBuildItem initRetrievers(CamelRetrieverRecorder recorder, CamelContextBuildItem camelContext) {
        recorder.initRetrievers(camelContext.getCamelContext());
        return new CamelRuntimeTaskBuildItem("camel-retrievers");
    }
}
