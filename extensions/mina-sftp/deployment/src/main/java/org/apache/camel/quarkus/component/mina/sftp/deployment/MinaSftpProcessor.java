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
package org.apache.camel.quarkus.component.mina.sftp.deployment;

import java.util.Set;

import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.RemovedResourceBuildItem;
import io.quarkus.deployment.builditem.nativeimage.RuntimeInitializedClassBuildItem;
import io.quarkus.maven.dependency.ArtifactKey;

class MinaSftpProcessor {

    private static final String FEATURE = "camel-mina-sftp";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    RemovedResourceBuildItem removeFileSystemProviderService() {
        // Remove the FileSystemProvider service file from sshd-sftp to prevent ServiceLoader
        // from finding SftpFileSystemProvider which is marked with @Delete
        return new RemovedResourceBuildItem(
                ArtifactKey.fromString("org.apache.sshd:sshd-sftp"),
                Set.of("META-INF/services/java.nio.file.spi.FileSystemProvider"));
    }

    @BuildStep
    void runtimeInitializedClasses(BuildProducer<RuntimeInitializedClassBuildItem> runtimeInitializedClass) {
        // MinaSftpOperations has Pattern static fields that should be initialized at runtime
        runtimeInitializedClass
                .produce(
                        new RuntimeInitializedClassBuildItem("org.apache.camel.component.file.remote.mina.MinaSftpOperations"));
        // MinaSftpServerKeyVerifier resolves the default known_hosts path from user.home in a static field
        runtimeInitializedClass
                .produce(new RuntimeInitializedClassBuildItem(
                        "org.apache.camel.component.file.remote.mina.MinaSftpServerKeyVerifier"));
    }

}
