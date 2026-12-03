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
package org.apache.camel.quarkus.component.xsd.json.it;

import org.apache.camel.builder.RouteBuilder;

public class XsdJsonRoutes extends RouteBuilder {

    private static final String WSDL = "classpath:xsd-json/orders.wsdl";
    private static final String XSD = "classpath:xsd-json/shop.xsd";

    @Override
    public void configure() {
        from("direct:wsdl-unmarshal")
                .unmarshal().xsdJson(WSDL);

        from("direct:wsdl-marshal")
                .marshal(dataFormat().xsdJson().schema(WSDL).element("getOrder").end())
                .convertBodyTo(String.class);

        from("direct:wsdl-unmarshal-include-root")
                .unmarshal(dataFormat().xsdJson().schema(WSDL).includeRoot(true).end());

        from("direct:wsdl-marshal-include-root")
                .marshal(dataFormat().xsdJson().schema(WSDL).includeRoot(true).end())
                .convertBodyTo(String.class);

        from("direct:xsd-unmarshal")
                .unmarshal().xsdJson(XSD);

        from("direct:xsd-marshal")
                .marshal(dataFormat().xsdJson().schema(XSD).element("{urn:shop}order").end())
                .convertBodyTo(String.class);

        from("direct:xsd-unmarshal-custom-names")
                .unmarshal(dataFormat().xsdJson().schema(XSD).attributePrefix("_").textName("text").end());

        from("direct:xsd-marshal-custom-names")
                .marshal(dataFormat().xsdJson().schema(XSD).element("order").attributePrefix("_").textName("text").end())
                .convertBodyTo(String.class);

        from("direct:wsdl-unmarshal-ignore-unknown")
                .unmarshal(dataFormat().xsdJson().schema(WSDL).ignoreUnknown(true).end());

        from("direct:wsdl-marshal-ignore-unknown")
                .marshal(dataFormat().xsdJson().schema(WSDL).element("getOrder").ignoreUnknown(true).end())
                .convertBodyTo(String.class);

        from("direct:wsdl-unmarshal-pretty-print")
                .unmarshal(dataFormat().xsdJson().schema(WSDL).prettyPrint(true).end());

        from("direct:wsdl-marshal-pretty-print")
                .marshal(dataFormat().xsdJson().schema(WSDL).element("getOrder").prettyPrint(true).end())
                .convertBodyTo(String.class);
    }
}
