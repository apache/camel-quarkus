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
package org.apache.camel.quarkus.component.xsd.json.it;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.apache.camel.CamelContext;
import org.apache.camel.CamelExecutionException;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.dataformat.xsdjson.XsdJsonDataFormat;

@Path("/xsd-json")
@ApplicationScoped
public class XsdJsonResource {

    @Inject
    CamelContext context;

    @Inject
    ProducerTemplate producerTemplate;

    @Path("/{route}")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response process(@PathParam("route") String route, @QueryParam("element") String element, String body) {
        try {
            return Response.ok(
                    producerTemplate.requestBodyAndHeader("direct:" + route, body, XsdJsonDataFormat.ELEMENT, element,
                            String.class))
                    .build();
        } catch (CamelExecutionException e) {
            return Response.serverError().entity(e.getCause().getMessage()).build();
        }
    }

    /**
     * Unmarshals with a schema that is only known at runtime.
     */
    @Path("/dynamic/unmarshal")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response dynamicUnmarshal(@QueryParam("schema") String schema, String body) throws Exception {
        String routeId = "dynamic-unmarshal";
        try {
            context.addRoutes(new RouteBuilder() {
                @Override
                public void configure() {
                    from("direct:dynamic-unmarshal").routeId(routeId)
                            .unmarshal().xsdJson(schema);
                }
            });
            return Response.ok(producerTemplate.requestBody("direct:dynamic-unmarshal", body, String.class)).build();
        } catch (Exception e) {
            Throwable cause = e;
            while (cause.getCause() != null && !(cause instanceof IllegalArgumentException)) {
                cause = cause.getCause();
            }
            return Response.serverError().entity(String.valueOf(cause.getMessage())).build();
        } finally {
            if (context.getRoute(routeId) != null) {
                context.getRouteController().stopRoute(routeId);
            }
            context.removeRoute(routeId);
        }
    }
}
