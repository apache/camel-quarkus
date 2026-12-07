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
package org.apache.camel.quarkus.component.xslt.saxon.it;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import jakarta.enterprise.context.ApplicationScoped;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.xslt.saxon.XsltSaxonAggregationStrategy;

@ApplicationScoped
public class XsltSaxonRoutes extends RouteBuilder {

    static final String CORRELATION_ID = "correlationId";

    /**
     * The aggregated result of each exchange pair, by correlation id. Messages are correlated per caller rather than
     * into a single group, so that concurrent callers neither aggregate each other's messages nor read each other's
     * result.
     */
    private final Map<String, BlockingQueue<String>> results = new ConcurrentHashMap<>();

    @Override
    public void configure() {
        from("direct:aggregate")
                .aggregate(header(CORRELATION_ID), new XsltSaxonAggregationStrategy("xslt/aggregate.xsl"))
                .completionSize(2)
                .process(exchange -> {
                    BlockingQueue<String> queue = results
                            .get(exchange.getProperty(Exchange.AGGREGATED_CORRELATION_KEY, String.class));
                    if (queue != null) {
                        queue.add(exchange.getMessage().getBody(String.class));
                    }
                });
    }

    /** Registers a result queue for a single caller and returns the correlation id its messages have to carry */
    String newCorrelationId() {
        String correlationId = UUID.randomUUID().toString();
        results.put(correlationId, new LinkedBlockingQueue<>());
        return correlationId;
    }

    String pollAggregated(String correlationId) throws InterruptedException {
        try {
            return results.get(correlationId).poll(10, TimeUnit.SECONDS);
        } finally {
            results.remove(correlationId);
        }
    }
}
