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
package org.apache.camel.quarkus.component.pdf;

import java.security.Provider;
import java.security.Security;

import io.quarkus.runtime.annotations.Recorder;
import org.apache.pdfbox.pdmodel.encryption.SecurityProvider;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

@Recorder
public class PdfRecorder {
    /**
     * PDFBox creates its own BouncyCastleProvider instance for public-key encryption. Native mode only accepts JCE
     * providers that were registered and verified at build time, so point PDFBox at the registered instance.
     */
    public void configureSecurityProvider() {
        Provider provider = Security.getProvider(BouncyCastleProvider.PROVIDER_NAME);
        if (provider != null) {
            SecurityProvider.setProvider(provider);
        }
    }
}
