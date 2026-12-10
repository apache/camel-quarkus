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

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.function.Supplier;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.store.embedding.EmbeddingStore;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.runtime.RuntimeValue;
import io.quarkus.runtime.annotations.Recorder;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.util.TypeLiteral;
import org.apache.camel.spi.Registry;
import org.jboss.logging.Logger;

@Recorder
public class Langchain4jEmbeddingstoreRecorder {

    private static final Logger LOG = Logger.getLogger(Langchain4jEmbeddingstoreRecorder.class);
    private static final String EMBEDDING_STORE_NAME_CLASS = "io.quarkiverse.langchain4j.EmbeddingStoreName";
    @SuppressWarnings("serial")
    private static final TypeLiteral<EmbeddingStore<TextSegment>> EMBEDDING_STORE_TYPE = new TypeLiteral<>() {
    };

    public void registerNamedEmbeddingStores(RuntimeValue<Registry> camelRegistry) {
        List<InstanceHandle<EmbeddingStore<TextSegment>>> handles = Arc.container()
                .listAll(EMBEDDING_STORE_TYPE, Any.Literal.INSTANCE);

        Registry registry = camelRegistry.getValue();
        for (InstanceHandle<EmbeddingStore<TextSegment>> handle : handles) {
            Bean<?> bean = handle.getBean();
            if (bean == null) {
                continue;
            }
            for (Annotation qualifier : bean.getQualifiers()) {
                if (EMBEDDING_STORE_NAME_CLASS.equals(qualifier.annotationType().getName())) {
                    try {
                        String name = (String) qualifier.annotationType()
                                .getMethod("value").invoke(qualifier);
                        if (name != null && !name.isEmpty()) {
                            // The identity check keeps a bean carrying both @Named("x") and
                            // @EmbeddingStoreName("x") from triggering a spurious warning
                            EmbeddingStore<?> existing = registry.lookupByNameAndType(name, EmbeddingStore.class);
                            if (existing != null && existing != handle.get()) {
                                LOG.warnf(
                                        "The Camel registry already resolves a different EmbeddingStore under the name \"%s\"; lookups by that name may not return the @EmbeddingStoreName(\"%s\") bean",
                                        name, name);
                            }
                            // Bind via supplier so a store never referenced by a route is not instantiated
                            registry.bind(name, EmbeddingStore.class, handle::get);
                            LOG.debugf("Registered @EmbeddingStoreName(\"%s\") in Camel registry", name);
                        }
                    } catch (ReflectiveOperationException e) {
                        LOG.warnf(e, "Failed to extract name from @EmbeddingStoreName qualifier");
                    }
                }
            }
        }
    }

    /** @param augmentorName {@code null} for the auto-produced default augmentor. */
    public Supplier<RetrievalAugmentor> createRetrievalAugmentorSupplier(
            String embeddingStoreName, String embeddingModelName, String augmentorName) {
        return new DefaultRetrievalAugmentorSupplier(embeddingStoreName, embeddingModelName, augmentorName);
    }

    /**
     * @param retrieverNames the Camel retrievers the augmentor references; a {@code null} store name with retrievers
     *                       means the augmentor retrieves from Camel only
     */
    public Supplier<RetrievalAugmentor> createConfiguredRetrievalAugmentorSupplier(String augmentorName,
            String embeddingStoreName, String embeddingModelName, List<String> retrieverNames) {
        return new DefaultRetrievalAugmentorSupplier(embeddingStoreName, embeddingModelName, augmentorName,
                embeddingStoreName != null, retrieverNames);
    }

    /**
     * The auto-produced default augmentor resolves the {@code @Default} store and model on first use. The
     * build detected at least one bean of each type, but a store it detected may be named rather than
     * default, which would fail that late; so the beans are checked at startup, once the synthetic ones
     * exist. The check resolves without creating an instance, and it warns rather than fails: an
     * application that never uses the augmentor must keep starting.
     */
    public void verifyDefaultRetrievalAugmentorBeans() {
        boolean store = Arc.container().select(EMBEDDING_STORE_TYPE).isResolvable();
        boolean model = Arc.container().select(EmbeddingModel.class).isResolvable();
        if (store && model) {
            return;
        }
        LOG.warnf("The default RetrievalAugmentor was produced because an EmbeddingStore and an EmbeddingModel bean"
                + " were detected, but no unambiguous @Default %s bean resolves, so an AI service using the augmentor"
                + " will fail. If the beans are named, select them with"
                + " quarkus.camel.langchain4j.rag.augmentors.<name>.embedding-store-name and .embedding-model-name;"
                + " otherwise provide default beans, or opt the AI service out with"
                + " @RegisterAiService(retrievalAugmentor = RegisterAiService.NoRetrievalAugmentorSupplier.class)",
                store ? "EmbeddingModel" : "EmbeddingStore");
    }
}
