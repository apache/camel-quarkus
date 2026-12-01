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
package org.apache.camel.quarkus.component.langchain4j.embeddingstore.deployment;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.store.embedding.EmbeddingStore;
import io.quarkus.arc.deployment.BeanDiscoveryFinishedBuildItem;
import io.quarkus.arc.deployment.QualifierRegistrarBuildItem;
import io.quarkus.arc.deployment.SyntheticBeanBuildItem;
import io.quarkus.arc.deployment.SyntheticBeansRuntimeInitBuildItem;
import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.arc.deployment.ValidationPhaseBuildItem.ValidationErrorBuildItem;
import io.quarkus.arc.processor.BeanInfo;
import io.quarkus.arc.processor.DotNames;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.BuildSteps;
import io.quarkus.deployment.annotations.Consume;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Produce;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.pkg.builditem.ArtifactResultBuildItem;
import io.quarkus.runtime.configuration.ConfigurationException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Named;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.Langchain4jEmbeddingstoreRecorder;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.RagAugmentorName;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.RagBridgeConfig;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.RagBridgeConfig.AugmentorConfig;
import org.apache.camel.quarkus.component.langchain4j.embeddingstore.RagRetrievalFilterSupplier;
import org.apache.camel.quarkus.component.support.langchain4j.content.retriever.spi.deployment.CamelRetrieverNamesBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.AnnouncedSyntheticBeanBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.CamelRegistryBuildItem;
import org.apache.camel.quarkus.core.deployment.spi.CamelRuntimeTaskBuildItem;
import org.jboss.jandex.DotName;
import org.jboss.jandex.Type;
import org.jboss.logging.Logger;

/**
 * Bridges Camel ingestion routes with Quarkus LangChain4j RAG. Registered only when Quarkus
 * LangChain4j is detected.
 */
@BuildSteps(onlyIf = QuarkusLangchain4jPresent.class)
class Langchain4jEmbeddingstoreRagProcessor {

    private static final DotName EMBEDDING_STORE_NAME_DOTNAME = DotName
            .createSimple("io.quarkiverse.langchain4j.EmbeddingStoreName");
    private static final DotName RAG_RETRIEVAL_FILTER_SUPPLIER_DOTNAME = DotName
            .createSimple(RagRetrievalFilterSupplier.class.getName());
    private static final DotName SUPPLIER_DOTNAME = DotName.createSimple(Supplier.class.getName());
    private static final DotName DEPENDENT_DOTNAME = DotName.createSimple(Dependent.class.getName());

    private static final Logger LOG = Logger.getLogger(Langchain4jEmbeddingstoreRagProcessor.class);

    // The retrieval filter supplier is only resolved programmatically at augmentor creation
    // time, so ArC would remove a user's implementation as unused.
    @BuildStep
    UnremovableBeanBuildItem retainRagRetrievalFilterSuppliers() {
        return UnremovableBeanBuildItem.beanTypes(RAG_RETRIEVAL_FILTER_SUPPLIER_DOTNAME);
    }

    /**
     * The retrieval filter is an access control, so every way of disabling it silently is a build
     * failure or a warning: two implementations make the lookup ambiguous, a {@code @Dependent}
     * one is resolved once and never destroyed, an augmentor that also retrieves from Camel
     * routes would serve unfiltered content next to filtered content, and a filter no produced
     * augmentor will ever consult isolates nothing.
     */
    @BuildStep
    void validateRagRetrievalFilterSupplier(BeanDiscoveryFinishedBuildItem beanDiscovery,
            List<AnnouncedSyntheticBeanBuildItem> announcedSyntheticBeans,
            RagBridgeConfig ragBridgeConfig,
            BuildProducer<ValidationErrorBuildItem> validationErrors) {
        BeanCensus census = BeanCensus.of(beanDiscovery, announcedSyntheticBeans);
        if (census.filterSuppliers().isEmpty()) {
            return;
        }

        if (census.filterSuppliers().size() > 1) {
            validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                    "Found " + census.filterSuppliers().size() + " RagRetrievalFilterSupplier beans ("
                            + census.filterSuppliers().stream().map(bean -> bean.getBeanClass().toString())
                                    .collect(Collectors.joining(", "))
                            + "). Exactly one is allowed: an ambiguous lookup would leave every retrieval "
                            + "unfiltered instead of failing.")));
            return;
        }

        BeanInfo supplier = census.filterSuppliers().get(0);
        if (DEPENDENT_DOTNAME.equals(supplier.getScope().getDotName())) {
            validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                    "RagRetrievalFilterSupplier bean " + supplier.getBeanClass()
                            + " is @Dependent. Use @ApplicationScoped, @RequestScoped or @Singleton: the supplier "
                            + "is resolved once per augmentor, so a @Dependent instance would never be destroyed.")));
            return;
        }

        boolean easyRagPresent = new EasyRagPresent().getAsBoolean();
        DefaultAugmentorProvider defaultProvider = DefaultAugmentorProvider.of(census, easyRagPresent);
        if (!census.producesAugmentor(ragBridgeConfig, defaultProvider, easyRagPresent)) {
            LOG.warnf("RagRetrievalFilterSupplier bean %s will never be consulted: it filters only the "
                    + "RetrievalAugmentors produced by this extension, and none is produced here (Easy RAG or an "
                    + "application-provided RetrievalAugmentor takes over). Retrieval is NOT filtered.",
                    supplier.getBeanClass());
            return;
        }
        if (defaultProvider != DefaultAugmentorProvider.NONE) {
            LOG.warnf("RagRetrievalFilterSupplier bean %s filters only the RetrievalAugmentors produced by this "
                    + "extension, but %s. AI services that use the default RetrievalAugmentor are NOT filtered.",
                    supplier.getBeanClass(), defaultProvider.description);
        }

        List<String> retrieverAugmentors = ragBridgeConfig.augmentors().entrySet().stream()
                .filter(entry -> !entry.getValue().retrievers().orElse(List.of()).isEmpty())
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
        if (!retrieverAugmentors.isEmpty() && !ragBridgeConfig.allowUnfilteredRetrievers()) {
            validationErrors.produce(new ValidationErrorBuildItem(new ConfigurationException(
                    "RagRetrievalFilterSupplier bean " + supplier.getBeanClass()
                            + " filters embedding-store retrieval only, but the retrieval augmentors "
                            + retrieverAugmentors + " also retrieve from Camel retrievers, whose content would reach "
                            + "the prompt unfiltered. A store filter cannot constrain a Camel route: enforce the same "
                            + "isolation inside those routes with the invocation parameters, or set "
                            + "quarkus.camel.langchain4j.rag.allow-unfiltered-retrievers=true to accept that the "
                            + "retriever content is not filtered.")));
        }
    }

    // A store declared only for use from a Camel route is never injected anywhere in Java,
    // so ArC would remove it as unused and registerNamedEmbeddingStores would find nothing.
    @BuildStep
    UnremovableBeanBuildItem retainNamedEmbeddingStores() {
        return new UnremovableBeanBuildItem(bean -> bean.getQualifiers()
                .stream()
                .anyMatch(qualifier -> qualifier.name().equals(EMBEDDING_STORE_NAME_DOTNAME)));
    }

    // Bridges @EmbeddingStoreName-qualified CDI beans into the Camel registry so routes
    // can reference them by name (e.g. embeddingStore=#products) without manual binding.
    // Stores declared via Quarkus LangChain4j configuration (pgvector, redis, ...) are
    // runtime-init synthetic beans, so the scan must not run before ArC initializes them.
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    @Consume(SyntheticBeansRuntimeInitBuildItem.class)
    CamelRuntimeTaskBuildItem registerNamedEmbeddingStores(
            Langchain4jEmbeddingstoreRecorder recorder,
            CamelRegistryBuildItem registry) {
        recorder.registerNamedEmbeddingStores(registry.getRegistry());
        return new CamelRuntimeTaskBuildItem("named-embedding-stores");
    }

    // RagAugmentorName carries @Qualifier, but it lives in the extension runtime artifact, which
    // ships no Jandex index. Without this registration ArC does not know the annotation at all
    // and the synthetic bean below fails the build with
    // "Annotation class not available: @RagAugmentorName".
    @BuildStep
    QualifierRegistrarBuildItem registerRagAugmentorNameQualifier() {
        return new QualifierRegistrarBuildItem(
                () -> Map.of(DotName.createSimple(RagAugmentorName.class.getName()), Set.of()));
    }

    /**
     * Validates and warns about every declared augmentor, whether or not this extension produces the augmentor:
     * registering them is skipped under Easy RAG, but a typo in a retriever name or a model without a store is
     * still a configuration mistake and must not be accepted silently.
     */
    @BuildStep
    @Produce(ArtifactResultBuildItem.class)
    void validateAugmentorConfig(RagBridgeConfig ragBridgeConfig,
            List<CamelRetrieverNamesBuildItem> camelRetrievers) {
        boolean contentRetrieverPresent = !camelRetrievers.isEmpty();
        Set<String> knownRetrievers = camelRetrievers.stream()
                .flatMap(item -> item.getNames().stream())
                .collect(Collectors.toSet());
        for (Map.Entry<String, AugmentorConfig> entry : ragBridgeConfig.augmentors().entrySet()) {
            AugmentorConfig cfg = entry.getValue();
            List<String> retrieverNames = List.copyOf(cfg.retrievers().orElse(List.of()));
            if (!retrieverNames.isEmpty() && !contentRetrieverPresent) {
                throw new ConfigurationException("Retrieval augmentor '" + entry.getKey()
                        + "' references Camel retrievers, but the camel-quarkus-langchain4j-content-retriever "
                        + "extension is not present. Add the camel-quarkus-langchain4j-content-retriever dependency, "
                        + "or remove quarkus.camel.langchain4j.rag.augmentors." + entry.getKey() + ".retrievers.");
            }
            validateAugmentor(entry.getKey(), new AugmentorDefinition(cfg.embeddingStoreName().orElse(null),
                    cfg.embeddingModelName().orElse(null), cfg.defaultAugmentor(), retrieverNames),
                    knownRetrievers);
        }
        if (new EasyRagPresent().getAsBoolean() && !ragBridgeConfig.augmentors().isEmpty()) {
            LOG.warnf("Easy RAG is present, so the configured retrieval augmentors %s are ignored: Easy RAG builds "
                    + "the augmentor. Remove quarkus.camel.langchain4j.rag.augmentors.* or disable Easy RAG.",
                    new TreeSet<>(ragBridgeConfig.augmentors().keySet()));
        }
    }

    /**
     * Produces {@link RetrievalAugmentor} CDI beans that bridge Camel ingestion routes with
     * {@code @RegisterAiService} RAG.
     *
     * <p>
     * Two modes:
     * <ul>
     * <li><b>Explicit config</b> — each entry under {@code quarkus.camel.langchain4j.rag.augmentors.<name>}
     * produces a {@code @Named("<name>")} RetrievalAugmentor backed by the configured store. The entry
     * marked {@code default=true} also serves the unqualified lookup; with a single entry that marking
     * is optional, with several it is required.</li>
     * <li><b>Auto-detection</b> — when no config entries exist, at least one {@code @Default}
     * EmbeddingStore and one {@code @Default} EmbeddingModel are present, the application provides no
     * RetrievalAugmentor and Easy RAG is absent, a default one is produced backed by those beans.
     * A bean qualified by a name, such as {@code @EmbeddingStoreName}, cannot back the default
     * augmentor and does not count. Beans other extensions register synthetically, the stores and
     * models of Quarkus LangChain4j among them, are invisible to bean discovery and are counted through
     * {@link AnnouncedSyntheticBeanBuildItem}.</li>
     * </ul>
     *
     * <p>
     * Easy RAG provides its own default RetrievalAugmentor, so it is treated like one the application
     * provides: configured augmentors remain selectable by name, and none of them is the default.
     * Auto-detection is skipped with Easy RAG even when a {@code Supplier<RetrievalAugmentor>} bean
     * makes Easy RAG skip its own augmentor, so that AI services do not start retrieving from the
     * store without any configuration asking for it.
     */
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    void registerDefaultRetrievalAugmentor(
            BeanDiscoveryFinishedBuildItem beanDiscovery,
            List<AnnouncedSyntheticBeanBuildItem> announcedSyntheticBeans,
            RagBridgeConfig ragBridgeConfig,
            Langchain4jEmbeddingstoreRecorder recorder,
            BuildProducer<SyntheticBeanBuildItem> syntheticBeans,
            BuildProducer<DefaultRetrievalAugmentorBuildItem> defaultAugmentor) {

        BeanCensus census = BeanCensus.of(beanDiscovery, announcedSyntheticBeans);
        boolean easyRagPresent = new EasyRagPresent().getAsBoolean();
        DefaultAugmentorProvider defaultProvider = DefaultAugmentorProvider.of(census, easyRagPresent);

        // Effective augmentors: one per explicit config entry. Sorted, so that a message naming
        // them reads the same on every build - SmallRye's map is not declaration-ordered.
        Map<String, AugmentorDefinition> effective = new TreeMap<>();
        for (Map.Entry<String, AugmentorConfig> entry : ragBridgeConfig.augmentors().entrySet()) {
            AugmentorConfig cfg = entry.getValue();
            AugmentorDefinition def = new AugmentorDefinition(cfg.embeddingStoreName().orElse(null),
                    cfg.embeddingModelName().orElse(null), cfg.defaultAugmentor(),
                    List.copyOf(cfg.retrievers().orElse(List.of())));
            effective.put(entry.getKey(), def);
        }

        if (!effective.isEmpty()) {
            String designatedDefault = resolveDesignatedDefault(effective, defaultProvider);

            for (Map.Entry<String, AugmentorDefinition> entry : effective.entrySet()) {
                String name = entry.getKey();
                AugmentorDefinition def = entry.getValue();

                String sources = def.embeddingStoreName() != null
                        ? "EmbeddingStore '" + def.embeddingStoreName() + "'"
                                + (def.retrieverNames().isEmpty() ? ""
                                        : " and the Camel retrievers " + def.retrieverNames())
                        : "the Camel retrievers " + def.retrieverNames();
                LOG.debugf("Registering named RetrievalAugmentor '%s' backed by %s%s", name, sources,
                        name.equals(designatedDefault) ? " (default)" : "");

                SyntheticBeanBuildItem.ExtendedBeanConfigurator configurator = SyntheticBeanBuildItem
                        .configure(RetrievalAugmentor.class)
                        .scope(ApplicationScoped.class)
                        .addQualifier().annotation(Named.class).addValue("value", name).done()
                        .setRuntimeInit()
                        .supplier(recorder.createConfiguredRetrievalAugmentorSupplier(name,
                                def.embeddingStoreName(), def.embeddingModelName(), def.retrieverNames()));

                if (name.equals(designatedDefault)) {
                    // keeps @Named only: the implicit @Default makes it the one candidate the
                    // unqualified Instance<RetrievalAugmentor> lookup of Quarkus LangChain4j sees
                    configurator.defaultBean();
                } else {
                    // a real qualifier suppresses the implicit @Default (CDI rule), so this bean
                    // stays selectable by name without making the unqualified lookup ambiguous
                    configurator.addQualifier().annotation(RagAugmentorName.class).addValue("value", name).done();
                }

                syntheticBeans.produce(configurator.done());
            }
            return;
        }

        if (defaultProvider != DefaultAugmentorProvider.NONE || easyRagPresent) {
            return;
        }

        if (census.embeddingStores() >= 1 && census.embeddingModels() >= 1) {
            LOG.debug("EmbeddingStore and EmbeddingModel CDI beans detected"
                    + " - registering default RetrievalAugmentor backed by @Default store");
            syntheticBeans.produce(SyntheticBeanBuildItem
                    .configure(RetrievalAugmentor.class)
                    .scope(ApplicationScoped.class)
                    .defaultBean()
                    .setRuntimeInit()
                    .supplier(recorder.createRetrievalAugmentorSupplier(null, null, null))
                    .done());
            defaultAugmentor.produce(new DefaultRetrievalAugmentorBuildItem());
        }
    }

    /**
     * The auto-detected augmentor resolves its {@code @Default} store and model on first use. An
     * announced store carries no name, so a named-only store, such as pgvector with
     * {@code default-store-enabled=false}, is counted like a default one. The beans are therefore
     * checked at startup, once the synthetic ones are initialised: a missing default bean is
     * reported with the configuration that selects the named beans, as a warning, since an
     * application that never uses the augmentor must keep starting.
     */
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    @Consume(SyntheticBeansRuntimeInitBuildItem.class)
    void verifyDefaultRetrievalAugmentorBeans(
            Optional<DefaultRetrievalAugmentorBuildItem> defaultAugmentor,
            Langchain4jEmbeddingstoreRecorder recorder,
            BuildProducer<CamelRuntimeTaskBuildItem> runtimeTasks) {
        if (defaultAugmentor.isEmpty()) {
            return;
        }
        recorder.verifyDefaultRetrievalAugmentorBeans();
        runtimeTasks.produce(new CamelRuntimeTaskBuildItem("rag-default-augmentor-beans"));
    }

    /**
     * Decides which augmentor is the unqualified default, or fails the build: silence here would
     * mean an ambiguous CDI lookup and RAG silently switched off for every AI service.
     */
    static String resolveDesignatedDefault(Map<String, AugmentorDefinition> effective,
            DefaultAugmentorProvider defaultProvider) {
        List<String> marked = effective.entrySet().stream()
                .filter(e -> e.getValue().markedDefault())
                .map(Map.Entry::getKey)
                .toList();

        if (marked.size() > 1) {
            throw new ConfigurationException(
                    "Multiple retrieval augmentors are marked default: " + marked + ". Mark exactly one with "
                            + "quarkus.camel.langchain4j.rag.augmentors.<name>.default=true");
        }

        if (defaultProvider != DefaultAugmentorProvider.NONE) {
            // a RetrievalAugmentor of the application or of Easy RAG already serves the unqualified lookup
            if (marked.size() == 1) {
                throw new ConfigurationException(
                        "Retrieval augmentor '" + marked.get(0) + "' is marked default, but "
                                + defaultProvider.description + ". Remove the default marking — "
                                + "produced augmentors remain selectable by name.");
            }
            return null;
        }

        if (marked.size() == 1) {
            return marked.get(0);
        }

        if (effective.size() == 1) {
            return effective.keySet().iterator().next();
        }

        throw new ConfigurationException(
                effective.size() + " retrieval augmentors are configured (" + String.join(", ", effective.keySet())
                        + ") but none is marked default. An unmarked ambiguity would silently disable RAG for "
                        + "every AI service, so the build stops instead. Mark exactly one with "
                        + "quarkus.camel.langchain4j.rag.augmentors.<name>.default=true");
    }

    /**
     * What, other than this extension, serves the unqualified {@code RetrievalAugmentor} lookup.
     */
    enum DefaultAugmentorProvider {
        NONE(null),
        APPLICATION("the application already provides a RetrievalAugmentor bean"),
        EASY_RAG("Easy RAG provides the default RetrievalAugmentor");

        final String description;

        DefaultAugmentorProvider(String description) {
            this.description = description;
        }

        static DefaultAugmentorProvider of(BeanCensus census, boolean easyRagPresent) {
            if (census.retrievalAugmentor()) {
                return APPLICATION;
            }
            // Easy RAG does not produce its augmentor when the application has a RetrievalAugmentor or a
            // Supplier<RetrievalAugmentor> bean. Quarkus LangChain4j does not resolve the unqualified
            // RetrievalAugmentor through such a supplier bean, so nothing else serves that lookup then.
            return easyRagPresent && !census.retrievalAugmentorSupplier() ? EASY_RAG : NONE;
        }
    }

    /**
     * An augmentor retrieves from an embedding store, from Camel retrievers, or both; a reference to a retriever
     * that is not declared would fail every AI service call, so it fails the build.
     */
    static void validateAugmentor(String name, AugmentorDefinition def, Set<String> knownRetrievers) {
        if (def.embeddingStoreName() == null && def.retrieverNames().isEmpty()) {
            throw new ConfigurationException("Retrieval augmentor '" + name + "' has no source: set "
                    + "quarkus.camel.langchain4j.rag.augmentors." + name + ".embedding-store-name, or reference a "
                    + "Camel retriever with quarkus.camel.langchain4j.rag.augmentors." + name + ".retrievers");
        }
        if (def.embeddingStoreName() != null && def.retrieverNames().contains(def.embeddingStoreName())) {
            throw new ConfigurationException("Retrieval augmentor '" + name + "' names the embedding store '"
                    + def.embeddingStoreName() + "' and also references a Camel retriever of that name. Both would tag "
                    + "their content with camel_retrieval_source '" + def.embeddingStoreName()
                    + "', so an answer could not tell them apart. Rename the store or the retriever.");
        }
        Set<String> unique = new HashSet<>(def.retrieverNames());
        if (unique.size() != def.retrieverNames().size()) {
            List<String> duplicates = def.retrieverNames().stream()
                    .filter(r -> def.retrieverNames().indexOf(r) != def.retrieverNames().lastIndexOf(r))
                    .distinct()
                    .toList();
            throw new ConfigurationException("Retrieval augmentor '" + name + "' references the Camel retrievers "
                    + duplicates + " more than once. Remove the duplicates from "
                    + "quarkus.camel.langchain4j.rag.augmentors." + name + ".retrievers.");
        }
        if (def.embeddingStoreName() == null && def.embeddingModelName() != null) {
            throw new ConfigurationException("Retrieval augmentor '" + name + "' sets "
                    + "quarkus.camel.langchain4j.rag.augmentors." + name + ".embedding-model-name without "
                    + ".embedding-store-name, so the model would never be used. Set .embedding-store-name, or "
                    + "remove .embedding-model-name.");
        }
        List<String> unknown = def.retrieverNames().stream().filter(r -> !knownRetrievers.contains(r)).toList();
        if (!unknown.isEmpty()) {
            throw new ConfigurationException("Retrieval augmentor '" + name + "' references the Camel retrievers "
                    + unknown + ", which are not declared. Declare them with "
                    + "quarkus.camel.langchain4j.retriever.<name>.uri or @Retriever(\"<name>\"); declared: "
                    + new TreeSet<>(knownRetrievers));
        }
    }

    /** @param embeddingStoreName {@code null} when the augmentor retrieves from Camel retrievers only */
    record AugmentorDefinition(String embeddingStoreName, String embeddingModelName, boolean markedDefault,
            List<String> retrieverNames) {

        AugmentorDefinition(String embeddingStoreName, String embeddingModelName, boolean markedDefault) {
            this(embeddingStoreName, embeddingModelName, markedDefault, List.of());
        }
    }

    /**
     * One pass over the discovered beans and the announced synthetic ones, answering everything
     * the RAG bridge decides on.
     */
    record BeanCensus(int embeddingStores, int embeddingModels, boolean retrievalAugmentor,
            boolean retrievalAugmentorSupplier, List<BeanInfo> filterSuppliers) {

        static BeanCensus of(BeanDiscoveryFinishedBuildItem beanDiscovery,
                List<AnnouncedSyntheticBeanBuildItem> announcedSyntheticBeans) {
            DotName embeddingStoreDN = DotName.createSimple(EmbeddingStore.class.getName());
            DotName embeddingModelDN = DotName.createSimple(EmbeddingModel.class.getName());
            DotName retrievalAugmentorDN = DotName.createSimple(RetrievalAugmentor.class.getName());

            int embeddingStores = 0;
            int embeddingModels = 0;
            boolean retrievalAugmentor = false;
            boolean retrievalAugmentorSupplier = false;
            List<BeanInfo> filterSuppliers = new ArrayList<>();

            for (BeanInfo bean : beanDiscovery.beanStream().collect(Collectors.toList())) {
                // a store or model qualified by a name does not carry @Default and cannot back
                // the default augmentor; it is reachable through the explicit configuration
                boolean defaultBean = bean.getQualifiers().stream()
                        .anyMatch(qualifier -> qualifier.name().equals(DotNames.DEFAULT));
                for (Type type : bean.getTypes()) {
                    DotName typeName = type.name();
                    if (typeName.equals(embeddingStoreDN)) {
                        embeddingStores += defaultBean ? 1 : 0;
                    } else if (typeName.equals(embeddingModelDN)) {
                        embeddingModels += defaultBean ? 1 : 0;
                    } else if (typeName.equals(retrievalAugmentorDN)) {
                        retrievalAugmentor = true;
                    } else if (typeName.equals(RAG_RETRIEVAL_FILTER_SUPPLIER_DOTNAME)) {
                        filterSuppliers.add(bean);
                    } else if (typeName.equals(SUPPLIER_DOTNAME)
                            && type.kind() == Type.Kind.PARAMETERIZED_TYPE
                            && type.asParameterizedType().arguments().get(0).name().equals(retrievalAugmentorDN)) {
                        retrievalAugmentorSupplier = true;
                    }
                }
            }
            // synthetic beans are not part of bean discovery; the extensions registering them
            // announce them instead. A named bean does not carry @Default, so it cannot back the
            // default augmentor and is not counted
            for (AnnouncedSyntheticBeanBuildItem bean : announcedSyntheticBeans) {
                if (!bean.isDefault()) {
                    continue;
                }
                DotName typeName = bean.getBeanType();
                if (typeName.equals(embeddingStoreDN)) {
                    embeddingStores++;
                } else if (typeName.equals(embeddingModelDN)) {
                    embeddingModels++;
                }
            }
            return new BeanCensus(embeddingStores, embeddingModels, retrievalAugmentor, retrievalAugmentorSupplier,
                    filterSuppliers);
        }

        /** Whether {@link #registerDefaultRetrievalAugmentor} will produce an augmentor to filter. */
        boolean producesAugmentor(RagBridgeConfig ragBridgeConfig, DefaultAugmentorProvider defaultProvider,
                boolean easyRagPresent) {
            if (!ragBridgeConfig.augmentors().isEmpty()) {
                return true;
            }
            return defaultProvider == DefaultAugmentorProvider.NONE && !easyRagPresent
                    && embeddingStores >= 1 && embeddingModels >= 1;
        }
    }
}
