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

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.apache.camel.CamelContext;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.pgvector.PgVectorAction;
import org.apache.camel.component.pgvector.PgVectorHeaders;
import org.jboss.logging.Logger;

@Path("/pgvector")
@ApplicationScoped
public class PgvectorResource {

    private static final Logger LOG = Logger.getLogger(PgvectorResource.class);

    private static final String ENDPOINT_URI = "pgvector:documents?dimension=3";

    @Inject
    CamelContext context;

    @Inject
    ProducerTemplate producerTemplate;

    @Path("/table")
    @POST
    public Response createTable() {
        producerTemplate.sendBodyAndHeader(ENDPOINT_URI, null, PgVectorHeaders.ACTION, PgVectorAction.CREATE_TABLE);
        return Response.ok().build();
    }

    @Path("/index")
    @POST
    public Response createIndex() {
        producerTemplate.sendBodyAndHeader(ENDPOINT_URI, null, PgVectorHeaders.ACTION, PgVectorAction.CREATE_INDEX);
        return Response.ok().build();
    }

    @Path("/table")
    @DELETE
    public Response dropTable() {
        producerTemplate.sendBodyAndHeader(ENDPOINT_URI, null, PgVectorHeaders.ACTION, PgVectorAction.DROP_TABLE);
        return Response.ok().build();
    }

    @Path("/record/{id}")
    @POST
    public Response upsert(@PathParam("id") String id, @QueryParam("vector") String vector,
            @QueryParam("text") String text, @QueryParam("metadata") String metadata) {
        producerTemplate.sendBodyAndHeaders(ENDPOINT_URI, toVector(vector), Map.of(
                PgVectorHeaders.ACTION, PgVectorAction.UPSERT,
                PgVectorHeaders.RECORD_ID, id,
                PgVectorHeaders.TEXT_CONTENT, text,
                PgVectorHeaders.METADATA, metadata));
        return Response.ok().build();
    }

    @Path("/record/{id}")
    @DELETE
    public Response delete(@PathParam("id") String id) {
        producerTemplate.sendBodyAndHeaders(ENDPOINT_URI, null, Map.of(
                PgVectorHeaders.ACTION, PgVectorAction.DELETE,
                PgVectorHeaders.RECORD_ID, id));
        return Response.ok().build();
    }

    @Path("/search")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String search(@QueryParam("vector") String vector, @QueryParam("topK") Integer topK,
            @QueryParam("category") String category) {
        Map<String, Object> headers = new HashMap<>();
        headers.put(PgVectorHeaders.ACTION, PgVectorAction.SIMILARITY_SEARCH);
        if (topK != null) {
            headers.put(PgVectorHeaders.QUERY_TOP_K, topK);
        }
        if (category != null) {
            headers.put(PgVectorHeaders.FILTER, "metadata::jsonb->>'category' = ?");
            headers.put(PgVectorHeaders.FILTER_PARAMS, List.of(category));
        }

        List<Map<String, Object>> results = producerTemplate.requestBodyAndHeaders(ENDPOINT_URI, toVector(vector),
                headers,
                List.class);
        return results.stream().map(row -> (String) row.get("id")).collect(Collectors.joining(","));
    }

    @Path("/embeddings/{id}")
    @POST
    public Response embeddings(@PathParam("id") String id, @QueryParam("vector") String vector,
            @QueryParam("text") String text, @QueryParam("category") String category) {
        LOG.infof("Sending embeddings for record %s", id);
        List<Float> list = toVector(vector);
        float[] values = new float[list.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = list.get(i);
        }

        producerTemplate.sendBodyAndHeaders("direct:pgvectorEmbeddings",
                TextSegment.from(text, Metadata.from("category", category)),
                Map.of(
                        "CamelLangChain4jEmbeddingsVector", Embedding.from(values),
                        PgVectorHeaders.RECORD_ID, id));
        return Response.ok().build();
    }

    @Path("/rag")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    @SuppressWarnings("unchecked")
    public String rag(@QueryParam("vector") String vector, @QueryParam("topK") Integer topK) {
        LOG.infof("Querying RAG with vector %s and topK %s", vector, topK);
        Map<String, Object> headers = new java.util.HashMap<>();
        if (topK != null) {
            headers.put(PgVectorHeaders.QUERY_TOP_K, topK);
        }

        List<String> results = producerTemplate.requestBodyAndHeaders("direct:pgvectorRag", toVector(vector), headers,
                List.class);
        return String.join(",", results);
    }

    private static List<Float> toVector(String vector) {
        return Arrays.stream(vector.split(",")).map(Float::parseFloat).toList();
    }
}
