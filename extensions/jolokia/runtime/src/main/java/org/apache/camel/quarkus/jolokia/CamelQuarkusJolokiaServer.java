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
package org.apache.camel.quarkus.jolokia;

import java.io.IOException;

import org.jolokia.jvmagent.JolokiaServer;
import org.jolokia.jvmagent.JolokiaServerConfig;
import org.jolokia.server.core.config.ConfigKey;

public class CamelQuarkusJolokiaServer {
    private final JolokiaServerConfig config;
    private JolokiaServer server;

    CamelQuarkusJolokiaServer(JolokiaServerConfig config) {
        this.config = config;
    }

    public synchronized void start() {
        if (server == null) {
            JolokiaServer created;
            try {
                created = createServer();
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            created.start();
            server = created;
        } else {
            server.start();
        }
    }

    public synchronized void stop() {
        if (server != null) {
            JolokiaServer stopped = server;
            server = null;
            stopped.stop();
        }
    }

    private JolokiaServer createServer() throws IOException {
        if (config.getJolokiaConfig().containsKey(ConfigKey.LOGHANDLER_CLASS)) {
            return new JolokiaRecorder.CamelQuarkusJolokiaAgent(config);
        } else {
            return new JolokiaRecorder.CamelQuarkusJolokiaAgent(config, new CamelQuarkusJolokiaLogHandler());
        }
    }
}
