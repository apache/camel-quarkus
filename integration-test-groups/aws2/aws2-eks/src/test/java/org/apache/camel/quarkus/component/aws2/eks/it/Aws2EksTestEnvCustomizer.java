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
package org.apache.camel.quarkus.component.aws2.eks.it;

import java.util.stream.Collectors;

import org.apache.camel.quarkus.test.support.aws2.Aws2TestEnvContext;
import org.apache.camel.quarkus.test.support.aws2.Aws2TestEnvCustomizer;
import org.apache.camel.quarkus.test.support.aws2.Service;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.ec2.model.Filter;
import software.amazon.awssdk.services.ec2.model.Subnet;

public class Aws2EksTestEnvCustomizer implements Aws2TestEnvCustomizer {

    @Override
    public Service[] awsServices() {
        return new Service[] { Service.EKS };
    }

    @Override
    public void customize(Aws2TestEnvContext envContext) {
        if (envContext.isMockBackend()) {
            // Floci validates that subnets exist, so use those from its default VPC
            Ec2Client ec2Client = envContext.client(Service.EC2, Ec2Client::builder);
            String subnets = ec2Client.describeSubnets(b -> b.filters(Filter.builder()
                    .name("default-for-az")
                    .values("true")
                    .build()))
                    .subnets()
                    .stream()
                    .map(Subnet::subnetId)
                    .sorted()
                    .limit(2)
                    .collect(Collectors.joining(","));
            envContext.property("aws.eks.subnets", subnets);
        }
    }
}
