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
package org.apache.camel.quarkus.component.langchain4j.agent.it;

import java.util.HashMap;
import java.util.Map;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import dev.langchain4j.guardrails.JsonExtractorOutputGuardrail;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.apache.camel.ConsumerTemplate;
import org.apache.camel.Exchange;
import org.apache.camel.FluentProducerTemplate;
import org.apache.camel.component.langchain4j.agent.api.AiAgentBody;
import org.apache.camel.quarkus.component.langchain4j.agent.it.guardrail.TestAddressJsonExtractorOutputGuardrail;
import org.apache.camel.quarkus.component.langchain4j.agent.it.guardrail.TestCompanyJsonExtractorOutputGuardrail;
import org.apache.camel.quarkus.component.langchain4j.agent.it.guardrail.ValidationSuccessInputGuardrail;
import org.apache.camel.quarkus.component.langchain4j.agent.it.guardrail.ValidationSuccessOutputGuardrail;
import org.apache.camel.quarkus.component.langchain4j.agent.it.tool.AdditionTool;

import static org.apache.camel.component.langchain4j.agent.api.Headers.MEMORY_ID;
import static org.apache.camel.component.langchain4j.agent.api.Headers.SYSTEM_MESSAGE;

@Path("/langchain4j-agent")
@ApplicationScoped
public class Langchain4jAgentResource {
    @Inject
    FluentProducerTemplate producerTemplate;

    @Inject
    ConsumerTemplate consumerTemplate;

    @Path("/simple")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response chatWithSimpleUserMessage(
            @QueryParam("bodyAsBean") boolean isBodyAsBean,
            @QueryParam("systemMessage") String systemMessage,
            String userMessage) {

        Map<String, Object> headers = new HashMap<>();
        if (!isBodyAsBean && systemMessage != null) {
            headers.put(SYSTEM_MESSAGE, systemMessage);
        }

        Object body;
        if (isBodyAsBean) {
            body = new AiAgentBody()
                    .withSystemMessage(systemMessage)
                    .withUserMessage(userMessage);
        } else {
            body = userMessage;
        }

        String result = producerTemplate.to("direct:simple-agent")
                .withBody(body)
                .withHeaders(headers)
                .request(String.class);

        return Response.ok(result.trim()).build();
    }

    @Path("/provider")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String chatWithProviderModel(String userMessage) {
        return producerTemplate.to("direct:provider-agent").withBody(userMessage).request(String.class).trim();
    }

    @Path("/memory")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response chatWithAgentMemory(
            @QueryParam("memoryId") String memoryId,
            String userMessage) {

        Map<String, Object> headers = new HashMap<>();
        headers.put(MEMORY_ID, memoryId);

        String result = producerTemplate.to("direct:agent-with-memory")
                .withBody(userMessage)
                .withHeaders(headers)
                .request(String.class);

        return Response.ok(result.trim()).build();
    }

    @Path("/input/guardrail/success")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response chatWithSuccessInputGuardrail(String userMessage) {
        producerTemplate.to("direct:agent-with-success-input-guardrail")
                .withBody(userMessage)
                .request(String.class);

        return Response.ok(ValidationSuccessInputGuardrail.isValidateCalled()).build();
    }

    @Path("/input/guardrail/failure")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response chatWithFailingInputGuardrail(String userMessage) {
        Exchange result = producerTemplate.to("direct:agent-with-failing-input-guardrail")
                .withBody(userMessage)
                .send();

        if (result.getException() != null) {
            return Response.serverError()
                    .entity(result.getException().getMessage())
                    .build();
        }

        return Response.ok().build();
    }

    @Path("/output/guardrail/success")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response chatWithSuccessOutputGuardrail(String userMessage) {
        producerTemplate.to("direct:agent-with-success-output-guardrail")
                .withBody(userMessage)
                .request(String.class);

        return Response.ok(ValidationSuccessOutputGuardrail.isValidateCalled()).build();
    }

    @Path("/output/guardrail/failure")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response chatWithFailingOutputGuardrail(String userMessage) {
        Exchange result = producerTemplate.to("direct:agent-with-failing-output-guardrail")
                .withBody(userMessage)
                .send();

        if (result.getException() != null) {
            return Response.serverError()
                    .entity(result.getException().getMessage())
                    .build();
        }

        return Response.ok().build();
    }

    @Path("/output/guardrail/json/extractor")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.APPLICATION_JSON)
    public Response chatWithJsonExtractorOutputGuardrail(String userMessage) {
        Exchange result = producerTemplate.to("direct:agent-with-json-extractor-output-guardrail")
                .withBody(userMessage)
                .send();

        if (result.getException() != null) {
            return Response.serverError()
                    .entity(result.getException().getMessage())
                    .build();
        }

        return Response.ok(result.getMessage().getBody()).build();
    }

    @Path("/output/guardrail/json/extractor/{type}")
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.TEXT_PLAIN)
    public String jsonExtractorOutputGuardrailWithType(@PathParam("type") String type, String json) {
        // JsonExtractorOutputGuardrail subclasses with target types that are not registered for reflection otherwise
        JsonExtractorOutputGuardrail<?> guardrail = switch (type) {
        case "address" -> new TestAddressJsonExtractorOutputGuardrail();
        case "company" -> new TestCompanyJsonExtractorOutputGuardrail();
        default -> throw new IllegalArgumentException("Unknown type " + type);
        };
        OutputGuardrailResult result = guardrail.validate(AiMessage.from(json));
        return result.isSuccess() ? String.valueOf(result.successfulResult()) : result.toString();
    }

    @Path("/rag")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response chatWithRag(String userMessage) {
        String result = producerTemplate.to("direct:agent-with-rag")
                .withBody(userMessage)
                .request(String.class);

        return Response.ok(result.trim()).build();
    }

    @Path("/tools")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response chatWithTools(String userMessage) {
        String result = producerTemplate.to("direct:agent-with-tools")
                .withBody(userMessage)
                .request(String.class);

        // Ensure tools were called: the tool route gets a clean message (arguments as headers, body null), so check the exchange
        Exchange toolWasInvoked = consumerTemplate.receive("seda:userDbTool", 10000L);
        if (toolWasInvoked == null) {
            return Response.serverError().entity("userDb tool was not invoked").build();
        }

        return Response.ok(result.trim()).build();
    }

    @Path("/custom/service")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.APPLICATION_JSON)
    public Response chatWithCustomAiService(String userMessage) {
        String result = producerTemplate.to("direct:agent-with-custom-service")
                .withBody(userMessage)
                .request(String.class);

        return Response.ok(result.trim()).build();
    }

    @Path("/custom/tools")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.APPLICATION_JSON)
    public Response chatWithCustomTools(String userMessage) {
        try {
            String result = producerTemplate.to("direct:agent-with-custom-tools")
                    .withBody(userMessage)
                    .request(String.class);

            return Response.ok(
                    Map.of("result", result.trim(), "toolWasInvoked", AdditionTool.isToolWasInvoked()))
                    .build();
        } finally {
            AdditionTool.reset();
        }
    }

    @Path("/mcp/client")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(value = { MediaType.TEXT_PLAIN, MediaType.APPLICATION_JSON })
    public Response chatWithMcpClient(String userMessage) {
        String result = producerTemplate.to("direct:agent-with-mcp-client")
                .withBody(userMessage)
                .request(String.class);

        String contentType = userMessage.contains("JSON") ? MediaType.APPLICATION_JSON : MediaType.TEXT_PLAIN;

        return Response.ok(result.trim())
                .header(HttpHeaders.CONTENT_TYPE, contentType)
                .build();
    }

    @Path("/structured-output/class")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.APPLICATION_JSON)
    public Response structuredOutputClass(String userMessage) {
        String result = producerTemplate.to("direct:structured-output-class")
                .withBody(userMessage)
                .request(String.class);

        return Response.ok(result.trim())
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON)
                .build();
    }

    @Path("/structured-output/json-schema")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.APPLICATION_JSON)
    public Response structuredOutputJsonSchema(String userMessage) {
        String result = producerTemplate.to("direct:structured-output-json-schema")
                .withBody(userMessage)
                .request(String.class);

        return Response.ok(result.trim())
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON)
                .build();
    }

    @Path("/auto-provision/simple")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response autoProvisionSimple(String userMessage) {
        String result = producerTemplate.to("direct:auto-provision-simple")
                .withBody(userMessage)
                .request(String.class);

        return Response.ok(result.trim()).build();
    }

    @Path("/auto-provision/memory")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response autoProvisionMemory(
            @QueryParam("memoryId") String memoryId,
            String userMessage) {

        Map<String, Object> headers = new HashMap<>();
        headers.put(MEMORY_ID, memoryId);

        String result = producerTemplate.to("direct:auto-provision-memory")
                .withBody(userMessage)
                .withHeaders(headers)
                .request(String.class);

        return Response.ok(result.trim()).build();
    }

    @Path("/mcp/server-config")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(value = { MediaType.TEXT_PLAIN, MediaType.APPLICATION_JSON })
    public Response mcpServerConfig(String userMessage) {
        String result = producerTemplate.to("direct:mcp-server-config")
                .withBody(userMessage)
                .request(String.class);

        String contentType = userMessage.contains("JSON") ? MediaType.APPLICATION_JSON : MediaType.TEXT_PLAIN;

        return Response.ok(result.trim())
                .header(HttpHeaders.CONTENT_TYPE, contentType)
                .build();
    }
}
