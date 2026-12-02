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
package org.apache.camel.quarkus.component.pgvector.it;

import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.pgvector.PgVectorAction;
import org.apache.camel.component.pgvector.PgVectorHeaders;
import org.apache.camel.spi.DataType;

@ApplicationScoped
public class PgvectorRoutes extends RouteBuilder {

    public static final String ENDPOINT_URI = "pgvector:documents?dimension=3";

    @Override
    public void configure() {
        // Expects a TextSegment body and the embedding vector in the 'CamelLangChain4jEmbeddingsVector' header
        from("direct:pgvectorEmbeddings")
                .setHeader(PgVectorHeaders.ACTION, constant(PgVectorAction.UPSERT))
                .transformDataType(new DataType("pgvector:embeddings"))
                .to(ENDPOINT_URI);

        // Converts the similarity search results into a List of String
        from("direct:pgvectorRag")
                .setHeader(PgVectorHeaders.ACTION, constant(PgVectorAction.SIMILARITY_SEARCH))
                .to(ENDPOINT_URI)
                .transformDataType(new DataType("pgvector:rag"));
    }
}
