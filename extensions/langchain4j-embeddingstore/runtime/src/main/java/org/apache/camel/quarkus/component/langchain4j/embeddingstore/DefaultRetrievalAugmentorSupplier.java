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
package org.apache.camel.quarkus.component.langchain4j.embeddingstore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.DefaultRetrievalAugmentor;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.injector.DefaultContentInjector;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.rag.query.router.DefaultQueryRouter;
import dev.langchain4j.store.embedding.EmbeddingStore;
import io.quarkiverse.langchain4j.EmbeddingStoreName;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.enterprise.util.TypeLiteral;
import org.apache.camel.component.langchain4j.core.rag.CamelContentRetrieverConstants;
import org.jboss.logging.Logger;

/**
 * Lazily creates a {@link RetrievalAugmentor} backed by the CDI {@link EmbeddingStore}
 * and {@link EmbeddingModel} beans. Used as a supplier for the synthetic bean produced
 * by the deployment processor.
 */
public class DefaultRetrievalAugmentorSupplier implements Supplier<RetrievalAugmentor> {

    private static final Logger LOG = Logger.getLogger(DefaultRetrievalAugmentorSupplier.class);

    private static final TypeLiteral<EmbeddingStore<TextSegment>> EMBEDDING_STORE_TYPE = new TypeLiteral<>() {
    };

    private final String augmentorName;
    private final String embeddingStoreName;
    private final String embeddingModelName;
    private final boolean useEmbeddingStore;
    private final List<String> retrieverNames;

    public DefaultRetrievalAugmentorSupplier() {
        this(null, null);
    }

    public DefaultRetrievalAugmentorSupplier(String embeddingStoreName, String embeddingModelName) {
        this(embeddingStoreName, embeddingModelName, null);
    }

    public DefaultRetrievalAugmentorSupplier(String embeddingStoreName, String embeddingModelName,
            String augmentorName) {
        this(embeddingStoreName, embeddingModelName, augmentorName, true, List.of());
    }

    public DefaultRetrievalAugmentorSupplier(String embeddingStoreName, String embeddingModelName,
            String augmentorName, boolean useEmbeddingStore, List<String> retrieverNames) {
        this.embeddingStoreName = embeddingStoreName;
        this.embeddingModelName = embeddingModelName;
        this.augmentorName = augmentorName;
        this.useEmbeddingStore = useEmbeddingStore;
        this.retrieverNames = List.copyOf(retrieverNames);
    }

    @Override
    public RetrievalAugmentor get() {
        List<ContentRetriever> retrievers = new ArrayList<>();
        boolean filterSupplierActive = false;
        if (useEmbeddingStore) {
            StoreRetriever storeRetriever = embeddingStoreRetriever();
            retrievers.add(storeRetriever.contentRetriever());
            filterSupplierActive = storeRetriever.filtered();
        }
        for (String name : retrieverNames) {
            // listAll rather than instance(), so that a user @Named bean of the same name is reported as the
            // ambiguity it is instead of as a missing bean; the content-retriever extension rejects that at build
            // time, but a synthetic bean from another extension is invisible to bean discovery.
            List<InstanceHandle<ContentRetriever>> candidates = Arc.container()
                    .listAll(ContentRetriever.class, NamedLiteral.of(name));
            if (candidates.isEmpty()) {
                throw new IllegalStateException("No ContentRetriever bean named '" + name
                        + "'. Add the camel-quarkus-langchain4j-content-retriever dependency, or remove the "
                        + "retriever reference.");
            }
            if (candidates.size() > 1) {
                throw new IllegalStateException("Found " + candidates.size()
                        + " ContentRetriever beans named '" + name + "': "
                        + candidates.stream().map(handle -> handle.getBean().getBeanClass().getName()).toList()
                        + ". Rename the bean or the retriever: the lookup by name is ambiguous.");
            }
            retrievers.add(candidates.get(0).get());
        }
        LOG.debugf("Creating RetrievalAugmentor '%s' over %s%s", augmentorName != null ? augmentorName : "@Default",
                useEmbeddingStore ? "the embedding store" : "no embedding store",
                retrieverNames.isEmpty() ? "" : " and the Camel retrievers " + retrieverNames);

        DefaultRetrievalAugmentor.DefaultRetrievalAugmentorBuilder augmentor = DefaultRetrievalAugmentor.builder();
        if (filterSupplierActive) {
            // With more than one source LangChain4j retrieves them on a thread pool, where the CDI request
            // context of a @RequestScoped RagRetrievalFilterSupplier is not active. Only a filtered store
            // needs the caller's thread; the other sources then run one after another, so the timeouts add up.
            // A Camel retriever still runs its route on its own bounded pool.
            augmentor.executor(Runnable::run);
        }
        if (retrievers.size() == 1) {
            augmentor.contentRetriever(retrievers.get(0));
        } else {
            // every source on every query, with no model call
            augmentor.queryRouter(new DefaultQueryRouter(retrievers));
        }
        if (!retrieverNames.isEmpty()) {
            // the prompt names the source and the citation id of each item; a store-only augmentor keeps the default
            augmentor.contentInjector(DefaultContentInjector.builder()
                    .metadataKeysToInclude(List.of(CamelContentRetrieverConstants.METADATA_SOURCE,
                            CamelContentRetrieverConstants.METADATA_DOCUMENT_ID))
                    .build());
        }
        return augmentor.build();
    }

    private StoreRetriever embeddingStoreRetriever() {
        EmbeddingStore<TextSegment> store;
        if (embeddingStoreName != null) {
            store = Arc.container()
                    .instance(EMBEDDING_STORE_TYPE, EmbeddingStoreName.Literal.of(embeddingStoreName)).get();
            if (store == null) {
                store = Arc.container()
                        .instance(EMBEDDING_STORE_TYPE, NamedLiteral.of(embeddingStoreName)).get();
            }
            if (store == null) {
                throw new IllegalStateException(
                        "No EmbeddingStore CDI bean found with @EmbeddingStoreName(\"" + embeddingStoreName
                                + "\") or @Named(\"" + embeddingStoreName + "\")");
            }
        } else {
            store = Arc.container().instance(EMBEDDING_STORE_TYPE).get();
            if (store == null) {
                throw new IllegalStateException("No default EmbeddingStore CDI bean found");
            }
        }

        EmbeddingModel model;
        if (embeddingModelName != null) {
            model = Arc.container()
                    .instance(EmbeddingModel.class, NamedLiteral.of(embeddingModelName)).get();
            if (model == null) {
                throw new IllegalStateException(
                        "No EmbeddingModel CDI bean found with @Named(\"" + embeddingModelName + "\")");
            }
        } else {
            model = Arc.container().instance(EmbeddingModel.class).get();
            if (model == null) {
                throw new IllegalStateException("No default EmbeddingModel CDI bean found");
            }
        }

        LOG.debugf("Creating default RetrievalAugmentor bridging Camel ingestion with @RegisterAiService RAG"
                + " (store=%s, model=%s)", embeddingStoreName != null ? embeddingStoreName : "@Default",
                embeddingModelName != null ? embeddingModelName : "@Default");

        EmbeddingStoreContentRetriever.EmbeddingStoreContentRetrieverBuilder retriever = EmbeddingStoreContentRetriever
                .builder()
                .embeddingStore(store)
                .embeddingModel(model);

        // The retrieval-side isolation hook: segment metadata written at ingestion time becomes
        // an actual access control. Resolved with listAll rather than instance(), which matches
        // on @Default only and answers "unavailable" for an ambiguity - either would drop the
        // filter silently and serve every tenant's documents. The build rejects both cases; this
        // is the second line of defence.
        List<InstanceHandle<RagRetrievalFilterSupplier>> filterSuppliers = Arc.container()
                .listAll(RagRetrievalFilterSupplier.class);
        if (filterSuppliers.size() > 1) {
            throw new IllegalStateException("Found " + filterSuppliers.size()
                    + " RagRetrievalFilterSupplier beans, expected at most one: "
                    + filterSuppliers.stream().map(handle -> handle.getBean().getBeanClass().getName()).toList());
        }
        if (!filterSuppliers.isEmpty()) {
            RagRetrievalFilterSupplier filterSupplier = filterSuppliers.get(0).get();
            retriever.dynamicFilter(query -> filterSupplier.filter(query, augmentorName, embeddingStoreName));
            LOG.debugf("Retrieval filter %s active for augmentor '%s' over store '%s'",
                    filterSupplier.getClass().getName(), augmentorName,
                    embeddingStoreName != null ? embeddingStoreName : "@Default");
        }

        ContentRetriever storeRetriever = retriever.build();
        String source = embeddingStoreName != null ? embeddingStoreName : "default";
        // only a filtered store depends on the caller's thread (see get())
        return new StoreRetriever(query -> storeRetriever.retrieve(query).stream()
                .map(content -> withSource(content, source))
                .toList(), !filterSuppliers.isEmpty());
    }

    /**
     * Tags an embedding-store item with the store name, so a mixed augmentor can cite the store like it cites a Camel
     * retriever. The bridge owns {@code camel_retrieval_source} and always overwrites it: it names the source in this
     * application, which only the bridge knows. It does not own {@code camel_retrieval_document_id} the same way: the
     * id belongs to the stored document, so a value the segment already carries wins, and the bridge adds one only
     * when the segment has none.
     */
    private static Content withSource(Content content, String source) {
        TextSegment segment = content.textSegment();
        Map<String, Object> metadata = new HashMap<>(segment.metadata().toMap());
        metadata.put(CamelContentRetrieverConstants.METADATA_SOURCE, source);
        // Ingested segments carry camel_ingest_document_id for the citation id, as Camel's ContentConverter reads
        // them; copy the raw value only when the segment has no id of its own, so a store item retrieved from
        // ingestion is cited like one read back by a Camel route, whatever type another writer used.
        if (!metadata.containsKey(CamelContentRetrieverConstants.METADATA_DOCUMENT_ID)
                && metadata.containsKey(CamelContentRetrieverConstants.INGEST_METADATA_DOCUMENT_ID)) {
            metadata.put(CamelContentRetrieverConstants.METADATA_DOCUMENT_ID,
                    metadata.get(CamelContentRetrieverConstants.INGEST_METADATA_DOCUMENT_ID));
        }
        return Content.from(TextSegment.from(segment.text(), Metadata.from(metadata)), content.metadata());
    }

    /** The store retriever, and whether a {@link RagRetrievalFilterSupplier} was bound to it. */
    private record StoreRetriever(ContentRetriever contentRetriever, boolean filtered) {
    }
}
