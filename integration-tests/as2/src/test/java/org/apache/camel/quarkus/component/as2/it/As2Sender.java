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
package org.apache.camel.quarkus.component.as2.it;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.apache.camel.component.as2.api.AS2ClientConnection;
import org.apache.camel.component.as2.api.AS2ClientManager;
import org.apache.camel.component.as2.api.AS2MediaType;
import org.apache.camel.component.as2.api.AS2MessageStructure;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.protocol.HttpCoreContext;
import org.apache.http.HttpException;

public class As2Sender {

    private As2Sender() {
    }

    public static As2SenderClient createClient(int port) throws IOException {
        AS2ClientConnection clientConnection = As2CertificateHelper.createClientConnection(port);
        AS2ClientManager clientManager = new AS2ClientManager(clientConnection);

        return ediMessage -> {
            try {
                HttpCoreContext context = clientManager.send(
                        ediMessage,
                        As2Helper.REQUEST_URI,
                        As2Helper.SUBJECT,
                        As2Helper.FROM,
                        As2Helper.AS2_NAME,
                        As2Helper.AS2_NAME,
                        AS2MessageStructure.PLAIN,
                        AS2MediaType.APPLICATION_EDIFACT,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        As2Helper.FROM,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);
                return readMdn(context);
            } catch (org.apache.hc.core5.http.HttpException | IOException e) {
                throw new RuntimeException(e);
            }
        };
    }

    private static String readMdn(HttpCoreContext context) throws IOException {
        HttpEntity entity = ((ClassicHttpResponse) context.getResponse()).getEntity();
        if (entity == null) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        entity.writeTo(out);
        return out.toString(StandardCharsets.UTF_8);
    }

    public interface As2SenderClient {

        /**
         * Sends the message requesting an MDN and returns the MDN as text.
         */
        String sendMessage(String ediMessage) throws HttpException;
    }
}
