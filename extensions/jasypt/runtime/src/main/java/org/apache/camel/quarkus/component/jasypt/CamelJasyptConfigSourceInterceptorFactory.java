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
package org.apache.camel.quarkus.component.jasypt;

import java.util.List;
import java.util.OptionalInt;

import io.quarkus.runtime.configuration.ConfigUtils;
import io.smallrye.config.ConfigSourceInterceptor;
import io.smallrye.config.ConfigSourceInterceptorContext;
import io.smallrye.config.ConfigSourceInterceptorFactory;
import io.smallrye.config.ConfigValue;
import io.smallrye.config.Priorities;
import org.jasypt.properties.PropertyValueEncryptionUtils;

/**
 * Custom {@link ConfigSourceInterceptorFactory} to preserve the default camel-jasypt UX where a property value
 * can be defined like {@code secret.config=ENC(encrypted-string)}.
 * SmallRye config requires the secret key handler to be specified on the config value. This interceptor fulfils that
 * requirement for the user automatically.
 */
public class CamelJasyptConfigSourceInterceptorFactory implements ConfigSourceInterceptorFactory {
    @Override
    public ConfigSourceInterceptor getInterceptor(ConfigSourceInterceptorContext context) {
        return new ConfigSourceInterceptor() {
            @Override
            public ConfigValue getValue(ConfigSourceInterceptorContext context, String name) {
                if (!isConfigPropertyResolvable(name)) {
                    return null;
                }

                ConfigValue configValue = context.proceed(name);
                if (configValue != null) {
                    String value = configValue.getValue();
                    if (PropertyValueEncryptionUtils.isEncryptedValue(value)) {
                        return configValue.withValue("${camel-jasypt::%s}".formatted(value));
                    }
                }
                return configValue;
            }
        };
    }

    @Override
    public OptionalInt getPriority() {
        return OptionalInt.of(Priorities.LIBRARY);
    }

    protected boolean isConfigPropertyResolvable(String name) {
        return isActiveProfileProperty(name);
    }

    /**
     * Whether a config property name applies to the active profiles: it has no profile prefix, or one of the profiles
     * in its {@code %profile.} or {@code %profile1,profile2.} prefix is active.
     */
    static boolean isActiveProfileProperty(String name) {
        // Check if the config property name is prefixed with a profile
        if (name.startsWith("%")) {
            int firstDotPos = name.indexOf('.');
            if (firstDotPos > 1) {
                // Determine whether one of the config profiles in the prefix matches an active profile
                List<String> activeProfiles = ConfigUtils.getProfiles();
                for (String profile : name.substring(1, firstDotPos).split(",")) {
                    if (activeProfiles.contains(profile.trim())) {
                        return true;
                    }
                }
            }
            // The profile is not active, or the config is invalid and cannot be resolved
            return false;
        }
        // No profile prefix so assume resolvable
        return true;
    }
}
