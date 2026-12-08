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
package org.apache.camel.quarkus.component.mapstruct.it.mapper.cat;

import org.apache.camel.quarkus.component.mapstruct.it.model.Cat;
import org.apache.camel.quarkus.component.mapstruct.it.model.Dog;
import org.mapstruct.Mapper;

// Test with alternative class and package names (will be instantiated via ServiceLoader)
@Mapper(implementationName = "CamelQuarkusCatMapper", implementationPackage = "org.test.mapper")
public interface CatMapper {
    // Test hand-written mapping logic
    default Cat dogToCat(Dog dog) {
        return new Cat(dog.getDogId(), dog.getName(), dog.getAge(), vocalization(dog));
    }

    // Test that helper methods are not registered as type converters
    private static String vocalization(Dog dog) {
        return "meow";
    }
}
