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
package org.apache.camel.quarkus.component.chaos.it;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.apache.camel.CamelContext;
import org.apache.camel.CamelExecutionException;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.chaos.ChaosManager;

@Path("/chaos")
@ApplicationScoped
public class ChaosResource {
    @Inject
    CamelContext context;

    @Inject
    ProducerTemplate producerTemplate;

    @Path("/rules")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String addRule(String rule) {
        return ChaosManager.get(context).addRule(rule);
    }

    @Path("/rules/{id}")
    @DELETE
    public void removeRule(@PathParam("id") String id) {
        ChaosManager.get(context).removeRule(id);
    }

    @Path("/send")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public Response send() {
        try {
            return Response.ok(producerTemplate.requestBody("direct:start", "test", String.class)).build();
        } catch (CamelExecutionException e) {
            Throwable cause = e.getCause();
            return Response.serverError().entity(cause.getClass().getName() + ": " + cause.getMessage()).build();
        }
    }
}
