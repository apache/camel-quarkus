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
package org.apache.camel.quarkus.component.spring.rabbitmq.it;

import jakarta.inject.Named;
import org.apache.camel.component.springrabbit.SpringRabbitMQComponent;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.springframework.amqp.rabbit.connection.AbstractConnectionFactory;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.PooledChannelConnectionFactory;
import org.springframework.amqp.rabbit.connection.ThreadChannelConnectionFactory;

public class SpringRabbitmqProducers {

    @Named("customHeaderFilterStrategySpringRabbitComponent")
    public SpringRabbitMQComponent headerFilterStrategyComponent() {
        SpringRabbitMQComponent comp = new SpringRabbitMQComponent();
        comp.setHeaderFilterStrategy(new CustomHeaderFilterStrategy());
        return comp;
    }

    @Named("confirmsSpringRabbitComponent")
    public SpringRabbitMQComponent confirmsComponent(
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_HOSTNAME) String hostname,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_PORT) int port,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_USERNAME) String username,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_PASSWORD) String password) {
        CachingConnectionFactory connectionFactory = new CachingConnectionFactory(hostname, port);
        connectionFactory.setUsername(username);
        connectionFactory.setPassword(password);
        connectionFactory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        return springRabbitComponent(connectionFactory);
    }

    @Named("pooledChannelSpringRabbitComponent")
    public SpringRabbitMQComponent pooledChannelComponent(
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_HOSTNAME) String hostname,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_PORT) int port,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_USERNAME) String username,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_PASSWORD) String password) {
        // Automatic recovery is enabled by default, so channels are AutorecoveringChannel instances
        return springRabbitComponent(
                new PooledChannelConnectionFactory(rabbitConnectionFactory(hostname, port, username, password, true)));
    }

    @Named("threadChannelSpringRabbitComponent")
    public SpringRabbitMQComponent threadChannelComponent(
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_HOSTNAME) String hostname,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_PORT) int port,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_USERNAME) String username,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_PASSWORD) String password) {
        // Automatic recovery is enabled by default, so channels are AutorecoveringChannel instances
        return springRabbitComponent(
                new ThreadChannelConnectionFactory(rabbitConnectionFactory(hostname, port, username, password, true)));
    }

    @Named("threadChannelNoRecoverySpringRabbitComponent")
    public SpringRabbitMQComponent threadChannelNoRecoveryComponent(
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_HOSTNAME) String hostname,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_PORT) int port,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_USERNAME) String username,
            @ConfigProperty(name = SpringRabbitmqResource.PARAMETER_PASSWORD) String password) {
        // Without automatic recovery, channels are ChannelN instances
        return springRabbitComponent(
                new ThreadChannelConnectionFactory(rabbitConnectionFactory(hostname, port, username, password, false)));
    }

    private static com.rabbitmq.client.ConnectionFactory rabbitConnectionFactory(String hostname, int port,
            String username, String password, boolean automaticRecovery) {
        com.rabbitmq.client.ConnectionFactory rabbitConnectionFactory = new com.rabbitmq.client.ConnectionFactory();
        rabbitConnectionFactory.setHost(hostname);
        rabbitConnectionFactory.setPort(port);
        rabbitConnectionFactory.setUsername(username);
        rabbitConnectionFactory.setPassword(password);
        rabbitConnectionFactory.setAutomaticRecoveryEnabled(automaticRecovery);
        return rabbitConnectionFactory;
    }

    private static SpringRabbitMQComponent springRabbitComponent(AbstractConnectionFactory connectionFactory) {
        SpringRabbitMQComponent comp = new SpringRabbitMQComponent();
        comp.setConnectionFactory(connectionFactory);
        return comp;
    }
}
