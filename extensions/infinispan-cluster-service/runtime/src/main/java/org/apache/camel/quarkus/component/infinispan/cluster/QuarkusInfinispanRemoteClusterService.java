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
package org.apache.camel.quarkus.component.infinispan.cluster;

import java.util.HashMap;
import java.util.Map;

import org.apache.camel.component.infinispan.InfinispanUtil;
import org.apache.camel.component.infinispan.remote.cluster.InfinispanRemoteClusterService;
import org.apache.camel.util.ObjectHelper;
import org.infinispan.commons.marshall.ProtoStreamMarshaller;

/**
 * Defaults the Hot Rod client marshaller to {@link ProtoStreamMarshaller} unless the user configured one.
 */
class QuarkusInfinispanRemoteClusterService extends InfinispanRemoteClusterService {
    private static final String MARSHALLER_KEY = "marshaller";
    private static final String HOTROD_MARSHALLER_KEY = "infinispan.client.hotrod." + MARSHALLER_KEY;

    @Override
    protected void doInit() throws Exception {
        if (!isMarshallerConfigured()) {
            Map<String, String> properties = new HashMap<>();
            if (getConfigurationProperties() != null) {
                properties.putAll(getConfigurationProperties());
            }
            properties.put(HOTROD_MARSHALLER_KEY, ProtoStreamMarshaller.class.getName());
            setConfigurationProperties(properties);
        }
        super.doInit();
    }

    private boolean isMarshallerConfigured() throws Exception {
        Map<String, String> properties = getConfigurationProperties();
        if (properties != null && (properties.containsKey(HOTROD_MARSHALLER_KEY) || properties.containsKey(MARSHALLER_KEY))) {
            return true;
        }

        String configurationUri = getConfigurationUri();
        return ObjectHelper.isNotEmpty(configurationUri)
                && InfinispanUtil.loadProperties(getCamelContext(), configurationUri).containsKey(HOTROD_MARSHALLER_KEY);
    }
}
