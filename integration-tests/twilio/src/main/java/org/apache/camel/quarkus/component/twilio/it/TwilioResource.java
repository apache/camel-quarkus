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
package org.apache.camel.quarkus.component.twilio.it;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.twilio.constant.EnumConstants;
import com.twilio.http.HttpClient;
import com.twilio.http.NetworkHttpClient;
import com.twilio.http.Request;
import com.twilio.http.TwilioRestClient;
import com.twilio.jwt.accesstoken.AccessToken;
import com.twilio.jwt.accesstoken.VideoGrant;
import com.twilio.jwt.validation.ValidationToken;
import com.twilio.rest.api.v2010.account.Call;
import com.twilio.rest.api.v2010.account.IncomingPhoneNumber;
import com.twilio.rest.api.v2010.account.Message;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.apache.camel.ProducerTemplate;
import org.apache.hc.core5.http.Header;
import org.eclipse.microprofile.config.ConfigProvider;

@Path("/twilio")
public class TwilioResource {

    @Inject
    ProducerTemplate producerTemplate;

    @Path("/message")
    @POST
    @Produces(MediaType.TEXT_PLAIN)
    @Consumes(MediaType.TEXT_PLAIN)
    public Response createMessage(String body) throws Exception {
        Message message = producerTemplate.requestBody(
                "twilio://message/create?from=RAW(+15005550006)&to=RAW(+14108675310)&body=" + body, null, Message.class);
        return Response.ok(message.getSid()).build();
    }

    @Path("/purchase")
    @POST
    @Produces(MediaType.TEXT_PLAIN)
    public Response purchasePhoneNumber() throws Exception {
        IncomingPhoneNumber phoneNumber = producerTemplate.requestBody(
                "twilio://incoming-phone-number/create?phonenumber=RAW(+15005550006)", null, IncomingPhoneNumber.class);
        return Response.ok(phoneNumber.getPhoneNumber()).build();
    }

    @Path("/call")
    @POST
    @Produces(MediaType.TEXT_PLAIN)
    public Response phoneCall() throws Exception {
        Call call = producerTemplate.requestBody(
                "twilio://call/create?from=RAW(+15005550006)&to=RAW(+14108675310)&url=http://demo.twilio.com/docs/voice.xml",
                null, Call.class);
        return Response.ok(call.getSid()).build();
    }

    @Path("/access-token")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String accessToken() {
        byte[] secret = "camel-quarkus-twilio-api-key-secret-for-testing".getBytes(StandardCharsets.UTF_8);
        return new AccessToken.Builder("ACtest", "SKtest", secret)
                .identity("camel")
                .grant(new VideoGrant().setRoom("camel-room"))
                .build()
                .toJwt();
    }

    @Path("/validation-token")
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String validationToken() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();

        String token = new ValidationToken.Builder("ACtest", "CRtest", "SKtest", keyPair.getPrivate())
                .method("POST")
                .uri("/2010-04-01/Accounts/ACtest/Messages.json")
                .headers(new Header[0])
                .signedHeaders(List.of())
                .requestBody("")
                .build()
                .toJwt();

        // Check the RS256 signature with the JDK, independently of jjwt
        String[] parts = token.split("\\.");
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initVerify(keyPair.getPublic());
        signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        if (!signature.verify(Base64.getUrlDecoder().decode(parts[2]))) {
            throw new IllegalStateException("Invalid validation token signature");
        }
        return token;
    }

    @Named("restClient")
    public TwilioRestClient restClient() {
        // If mocking is enabled, we need to ensure Twilio API calls are directed to the mock server
        Optional<String> wireMockUrl = ConfigProvider.getConfig().getOptionalValue("wiremock.url", String.class);
        if (wireMockUrl.isPresent()) {
            HttpClient client = new NetworkHttpClient() {

                @Override
                public com.twilio.http.Response makeRequest(Request r) {
                    Request originalRequest = (Request) r;
                    String url = originalRequest.getUrl();

                    Request modified = new Request(originalRequest.getMethod(),
                            url.replace("https://api.twilio.com", wireMockUrl.get()));
                    modified.setContentType(EnumConstants.ContentType.FORM_URLENCODED);
                    modified.setBody("");

                    Map<String, List<String>> headerParams = originalRequest.getHeaderParams();
                    for (String key : headerParams.keySet()) {
                        for (String value : headerParams.get(key)) {
                            modified.addHeaderParam(key, value);
                        }
                    }

                    Map<String, List<String>> postParams = originalRequest.getPostParams();
                    for (String key : postParams.keySet()) {
                        for (String value : postParams.get(key)) {
                            modified.addPostParam(key, value);
                        }
                    }

                    Map<String, List<String>> queryParams = originalRequest.getQueryParams();
                    for (String key : queryParams.keySet()) {
                        for (String value : queryParams.get(key)) {
                            modified.addQueryParam(key, value);
                        }
                    }

                    modified.setAuth(originalRequest.getUsername(), originalRequest.getPassword());

                    return super.makeRequest(modified);
                }
            };

            return new TwilioRestClient.Builder(
                    ConfigProvider.getConfig().getValue("camel.component.twilio.username", String.class),
                    ConfigProvider.getConfig().getValue("camel.component.twilio.password", String.class))
                    .accountSid(ConfigProvider.getConfig().getValue("camel.component.twilio.account-sid", String.class))
                    .httpClient(client)
                    .build();
        }
        return null;
    }
}
