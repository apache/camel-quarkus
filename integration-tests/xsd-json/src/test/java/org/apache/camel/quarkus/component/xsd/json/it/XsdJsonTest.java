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

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;

@QuarkusTest
class XsdJsonTest {

    private static final String ORDER_RESPONSE_XML = """
            <getOrderResponse xmlns="http://example.com/orders"><order>
              <orderId>42</orderId><customer>Ann</customer>
              <item><sku>A</sku><quantity>2</quantity><price>9.95</price></item>
            </order></getOrderResponse>""";
    private static final String ORDER_RESPONSE_JSON = "{\"order\":{\"orderId\":\"42\",\"customer\":\"Ann\","
            + "\"item\":[{\"sku\":\"A\",\"quantity\":2,\"price\":9.95}]}}";
    private static final String GET_ORDER_XML = "<tns:getOrder xmlns:tns=\"http://example.com/orders\">"
            + "<tns:orderId>42</tns:orderId></tns:getOrder>";

    private static final String SHOP_ORDER_XML = "<s:order xmlns:s=\"urn:shop\" xmlns:c=\"urn:common\" version=\"1\">"
            + "<s:status>NEW</s:status>"
            + "<c:address country=\"GB\"><street>High Street</street></c:address>"
            + "<s:price currency=\"EUR\">9.95</s:price>"
            + "<s:gift>true</s:gift>"
            + "</s:order>";
    private static final String SHOP_ORDER_JSON = "{\"version\":1,\"status\":\"NEW\","
            + "\"address\":{\"country\":\"GB\",\"street\":\"High Street\"},"
            + "\"price\":{\"currency\":\"EUR\",\"value\":9.95},\"gift\":true}";

    @Test
    void wsdlUnmarshal() {
        post("wsdl-unmarshal", ORDER_RESPONSE_XML).statusCode(200).body(is(ORDER_RESPONSE_JSON));
    }

    @Test
    void wsdlMarshal() {
        post("wsdl-marshal", "{\"orderId\":\"42\"}").statusCode(200).body(endsWith(GET_ORDER_XML));
    }

    @Test
    void wsdlMarshalWithElementHeader() {
        post("wsdl-marshal", "{\"orderId\":\"43\"}", "element", "{http://example.com/orders}orderNotFound")
                .statusCode(200)
                .body(endsWith("<tns:orderNotFound xmlns:tns=\"http://example.com/orders\">"
                        + "<tns:orderId>43</tns:orderId></tns:orderNotFound>"));
    }

    @Test
    void wsdlIncludeRoot() {
        post("wsdl-unmarshal-include-root", GET_ORDER_XML)
                .statusCode(200)
                .body(is("{\"getOrder\":{\"orderId\":\"42\"}}"));
        post("wsdl-marshal-include-root", "{\"getOrder\":{\"orderId\":\"42\"}}")
                .statusCode(200)
                .body(endsWith(GET_ORDER_XML));
    }

    @Test
    void xsdWithImportUnmarshal() {
        post("xsd-unmarshal", SHOP_ORDER_XML).statusCode(200).body(is(SHOP_ORDER_JSON));
    }

    @Test
    void xsdWithImportMarshal() {
        // JSON fields are written in the order of the schema, so the result must unmarshal to the same JSON
        String xml = post("xsd-marshal", "{\"gift\":true,\"price\":{\"value\":9.95,\"currency\":\"EUR\"},"
                + "\"address\":{\"street\":\"High Street\",\"country\":\"GB\"},\"status\":\"NEW\",\"version\":1}")
                .statusCode(200)
                .extract().asString();
        post("xsd-unmarshal", xml).statusCode(200).body(is(SHOP_ORDER_JSON));
    }

    @Test
    void undeclaredElementIsRejected() {
        post("wsdl-unmarshal", "<getOrder xmlns=\"http://example.com/orders\"><unknown/></getOrder>")
                .statusCode(500)
                .body(containsString("unknown"));
    }

    @Test
    void undeclaredFieldIsRejected() {
        post("wsdl-marshal", "{\"orderId\":\"42\",\"unknown\":\"x\"}")
                .statusCode(500)
                .body(containsString("unknown"));
    }

    @Test
    void ignoreUnknown() {
        post("wsdl-unmarshal-ignore-unknown", "<getOrder xmlns=\"http://example.com/orders\" other=\"x\">"
                + "<unknown>x</unknown><orderId>42</orderId></getOrder>")
                .statusCode(200)
                .body(is("{\"orderId\":\"42\"}"));
        post("wsdl-marshal-ignore-unknown", "{\"unknown\":\"x\",\"orderId\":\"42\"}")
                .statusCode(200)
                .body(endsWith(GET_ORDER_XML));
    }

    @Test
    void attributePrefixAndTextName() {
        String json = post("xsd-unmarshal-custom-names", SHOP_ORDER_XML)
                .statusCode(200)
                .body(is("{\"_version\":1,\"status\":\"NEW\","
                        + "\"address\":{\"_country\":\"GB\",\"street\":\"High Street\"},"
                        + "\"price\":{\"_currency\":\"EUR\",\"text\":9.95},\"gift\":true}"))
                .extract().asString();
        String xml = post("xsd-marshal-custom-names", json).statusCode(200).extract().asString();
        post("xsd-unmarshal", xml).statusCode(200).body(is(SHOP_ORDER_JSON));
    }

    @Test
    void prettyPrint() {
        post("wsdl-unmarshal-pretty-print", ORDER_RESPONSE_XML)
                .statusCode(200)
                .body(matchesPattern("(?s)\\{\\R\\s+\"order\".*\\R\\s+\"orderId\": ?\"42\".*"));
        post("wsdl-marshal-pretty-print", "{\"orderId\":\"42\"}")
                .statusCode(200)
                .body(matchesPattern("(?s).*<tns:getOrder [^>]+>\\R\\s+<tns:orderId>42</tns:orderId>\\R</tns:getOrder>\\s*"));
    }

    @Test
    void fileSchemaWithImport(@TempDir Path dir) throws IOException {
        Files.createDirectory(dir.resolve("common"));
        copySchema("shop.xsd", dir);
        copySchema("common/common.xsd", dir);
        // Imports are resolved relative to the last '/' in the schema location
        String schema = "file:" + dir.resolve("shop.xsd").toString().replace('\\', '/');
        post("dynamic/unmarshal", SHOP_ORDER_XML, "schema", schema)
                .statusCode(200)
                .body(is(SHOP_ORDER_JSON));
    }

    @Test
    void schemaWithDoctypeIsRejected() {
        post("dynamic/unmarshal", "<root/>", "schema", "classpath:xsd-json/doctype.xsd")
                .statusCode(500)
                .body(containsString("a DOCTYPE is not allowed in a schema"));
    }

    private static ValidatableResponse post(String path, String body) {
        return post(path, body, Map.of());
    }

    private static ValidatableResponse post(String path, String body, String queryParam, String value) {
        return post(path, body, Map.of(queryParam, value));
    }

    private static ValidatableResponse post(String path, String body, Map<String, String> queryParams) {
        return RestAssured.given()
                .contentType(ContentType.TEXT)
                .queryParams(queryParams)
                .body(body)
                .post("/xsd-json/" + path)
                .then();
    }

    private static void copySchema(String name, Path dir) throws IOException {
        try (InputStream in = XsdJsonTest.class.getResourceAsStream("/xsd-json/" + name)) {
            Files.copy(in, dir.resolve(name));
        }
    }
}
