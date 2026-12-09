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

import java.util.List;

import dev.langchain4j.guardrail.InputGuardrailException;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.apache.camel.CamelContext;
import org.apache.camel.FluentProducerTemplate;

@Path("/langchain4j-agent-ql4j")
@ApplicationScoped
public class Langchain4jAgentQl4jResource {
    @Inject
    FluentProducerTemplate producerTemplate;

    @Inject
    BeanManager beanManager;

    @Inject
    CamelContext camelContext;

    @Inject
    ChatModel chatModel;

    @Path("/simple")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String simple(String userMessage) {
        return producerTemplate.to("seda:simple-agent-without-request-context")
                .withBody(userMessage)
                .request(String.class);
    }

    @Path("/guardrail/synthetic-bean/{guardrailSimpleName}")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public boolean guardrailSyntheticBeanExists(@PathParam("guardrailSimpleName") String guardrailSimpleName) {
        return !beanManager.getBeans("GuardrailSynthetic" + guardrailSimpleName).isEmpty();
    }

    @Path("/guardrail/application-scoped")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String guardrailApplicationScoped(String userMessage) {
        GuardedAssistant assistant = AiServices.builder(GuardedAssistant.class)
                .chatModel(chatModel)
                .inputGuardrailClasses(ApplicationScopedInputGuardrail.class)
                .build();
        try {
            return assistant.chat(userMessage);
        } catch (InputGuardrailException e) {
            return e.getMessage();
        }
    }

    @Path("/guardrail/constructor-injected")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String guardrailConstructorInjected(String userMessage) {
        GuardedAssistant assistant = AiServices.builder(GuardedAssistant.class)
                .chatModel(chatModel)
                .inputGuardrailClasses(ConstructorInjectedInputGuardrail.class)
                .build();
        try {
            return assistant.chat(userMessage);
        } catch (InputGuardrailException e) {
            return e.getMessage();
        }
    }

    @Path("/guardrail/instance")
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String guardrailInstance(String userMessage) {
        GuardedAssistant assistant = AiServices.builder(GuardedAssistant.class)
                .chatModel(chatModel)
                .inputGuardrails(new BlockedWordsInputGuardrail(camelContext, List.of("forbidden")))
                .build();
        try {
            return assistant.chat(userMessage);
        } catch (InputGuardrailException e) {
            return e.getMessage();
        }
    }
}
