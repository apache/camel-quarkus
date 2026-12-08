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
package org.apache.camel.quarkus.component.kamelet.graal;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import org.apache.camel.Processor;

/**
 * {@code DelegatingSchemaResolver} creates schema resolvers through factories that reference the resolver classes of
 * camel-jackson, camel-jackson-avro, camel-jackson-protobuf and their Jackson 3 counterparts directly. Any of them
 * may be absent, which fails the native image analysis. The substitutions make the factories report every resolver
 * as missing, so {@code DelegatingSchemaResolver} falls back to loading the resolver class by name. The deployment
 * registers the resolver classes that are present for reflection.
 */
final class SchemaResolverSubstitutions {
}

@TargetClass(className = "org.apache.camel.component.kamelet.utils.format.schema.SchemaResolverFactory$Format")
final class Target_SchemaResolverFactory_Format {
}

@TargetClass(className = "org.apache.camel.component.kamelet.utils.format.schema.Jackson2SchemaResolvers")
final class Target_Jackson2SchemaResolvers {
    @Substitute
    Processor doCreate(Target_SchemaResolverFactory_Format format, String schema, String contentClass) {
        throw new NoClassDefFoundError("Schema resolvers are loaded by class name in native mode");
    }
}

@TargetClass(className = "org.apache.camel.component.kamelet.utils.format.schema.Jackson3SchemaResolvers")
final class Target_Jackson3SchemaResolvers {
    @Substitute
    Processor doCreate(Target_SchemaResolverFactory_Format format, String schema, String contentClass) {
        throw new NoClassDefFoundError("Schema resolvers are loaded by class name in native mode");
    }
}
