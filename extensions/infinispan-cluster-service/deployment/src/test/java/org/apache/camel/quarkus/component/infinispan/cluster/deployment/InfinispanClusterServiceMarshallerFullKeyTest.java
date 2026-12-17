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
package org.apache.camel.quarkus.component.infinispan.cluster.deployment;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.apache.camel.CamelContext;
import org.apache.camel.component.infinispan.remote.InfinispanRemoteManager;
import org.apache.camel.component.infinispan.remote.cluster.InfinispanRemoteClusterService;
import org.infinispan.commons.marshall.JavaSerializationMarshaller;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InfinispanClusterServiceMarshallerFullKeyTest {
    @RegisterExtension
    static final QuarkusExtensionTest CONFIG = new QuarkusExtensionTest()
            .setArchiveProducer(() -> ShrinkWrap.create(JavaArchive.class)
                    .addAsResource(
                            new StringAsset(
                                    """
                                            quarkus.infinispan-client.devservices.enabled=false
                                            quarkus.infinispan-client.devservices.create-default-client=false
                                            quarkus.camel.cluster.infinispan.hosts=localhost:11222
                                            quarkus.camel.cluster.infinispan.configuration-properties."infinispan.client.hotrod.marshaller"=org.infinispan.commons.marshall.JavaSerializationMarshaller
                                            """),
                            "application.properties"));

    @Inject
    CamelContext camelContext;

    @Test
    void marshallerFromFullPropertyKeyIsUsed() throws Exception {
        InfinispanRemoteClusterService service = camelContext.hasService(InfinispanRemoteClusterService.class);
        try (InfinispanRemoteManager manager = new InfinispanRemoteManager(camelContext,
                service.getConfiguration().getConfiguration())) {
            manager.start();
            assertEquals(JavaSerializationMarshaller.class, manager.getCacheContainer().getConfiguration().marshallerClass());
        }
    }
}
