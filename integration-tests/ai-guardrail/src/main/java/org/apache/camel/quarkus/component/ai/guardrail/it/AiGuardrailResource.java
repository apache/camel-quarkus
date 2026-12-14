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
package org.apache.camel.quarkus.component.ai.guardrail.it;

import java.util.Arrays;

import dev.langchain4j.guardrail.GuardrailException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.apache.camel.CamelContext;
import org.apache.camel.CamelExecutionException;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.ai.guardrail.AiGuardrailExecutor;
import org.apache.camel.component.ai.guardrail.AiGuardrailRequest;
import org.apache.camel.component.ai.guardrail.AiGuardrailResult;
import org.apache.camel.component.ai.guardrail.AiGuardrailType;

/**
 * REST endpoints for the tests. {@code /run-routes} runs the guardrail routes directly, without an AI service.
 * {@code /ai-service} calls an AI service, so the guardrails run around the model call.
 */
@Path("/ai-guardrail")
@ApplicationScoped
public class AiGuardrailResource {

    @Inject
    CamelContext camelContext;

    @Inject
    SupportAiService supportAiService;

    @Inject
    NoRoutesAiService noRoutesAiService;

    @Inject
    InheritingMethodGuardedAiService inheritingMethodGuardedAiService;

    @Inject
    OllamaAiService ollamaAiService;

    @Inject
    ProducerTemplate producerTemplate;

    @Inject
    RepromptAiService repromptAiService;

    /**
     * Runs the guardrail routes of the type ({@code input} or {@code output}) and tags on the text, as an AI framework
     * adapter does. Returns {@code <outcome>} or {@code <outcome>:<rewritten text, message or reprompt>}.
     */
    @Path("/run-routes/{type}/{tags}")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String runRoutes(@PathParam("type") String type, @PathParam("tags") String tags, String text) {
        AiGuardrailResult result = AiGuardrailExecutor.execute(camelContext, Arrays.asList(tags.split(",")),
                AiGuardrailType.valueOf(type), new AiGuardrailRequest(text, null, null, null));
        return switch (result) {
        case AiGuardrailResult.Success success -> "success";
        case AiGuardrailResult.Rewrite rewrite -> "rewrite:" + rewrite.text();
        case AiGuardrailResult.Failure failure -> "failure:" + failure.message();
        case AiGuardrailResult.Fatal fatal -> "fatal:" + fatal.message();
        case AiGuardrailResult.Retry retry ->
            retry.reprompt() != null ? "reprompt:" + retry.reprompt() : "retry:" + retry.message();
        };
    }

    /**
     * Calls the {@code @CamelGuardrails} AI service with the simple class name {@code name}. A guardrail rejection is a
     * 400 with its message.
     */
    @Path("/ai-service/{name}")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response callAiService(@PathParam("name") String name, String question) {
        try {
            String answer = switch (name) {
            case "SupportAiService" -> supportAiService.chat(question);
            case "NoRoutesAiService" -> noRoutesAiService.chat(question);
            case "InheritingMethodGuardedAiService" -> inheritingMethodGuardedAiService.chat(question);
            case "OllamaAiService" -> ollamaAiService.chat(question);
            case "RepromptAiService" -> repromptAiService.chat(question);
            default -> throw new NotFoundException("Unknown AI service " + name);
            };
            return Response.ok(answer).build();
        } catch (GuardrailException e) {
            return Response.status(Response.Status.BAD_REQUEST).entity(e.getMessage()).build();
        }
    }

    /**
     * Sends the question to the {@code langchain4j-agent} route {@code direct:<route>} (see {@link AiGuardrailRoutes}).
     * An error of the route is a 500 with {@code <exception simple name>: <message>}.
     */
    @Path("/agent/{route}")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response callAgent(@PathParam("route") String route, String question) {
        try {
            return Response.ok(producerTemplate.requestBody("direct:" + route, question, String.class)).build();
        } catch (CamelExecutionException e) {
            Throwable cause = e.getCause();
            return Response.serverError().entity(cause.getClass().getSimpleName() + ": " + cause.getMessage()).build();
        }
    }

    /** How many times {@link EchoChatModel} was called, to check whether a guardrail stopped the call before the model. */
    @Path("/model-calls")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public int modelCalls() {
        return EchoChatModel.CALLS.get();
    }
}
