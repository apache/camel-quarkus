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
package org.apache.camel.quarkus.component.xml.it;

import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import io.quarkus.test.junit.DisabledOnIntegrationTest;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.Matchers.is;

@QuarkusTest
public class XsltTest {
    private static final String BODY = "<mail><subject>Hey</subject><body>Hello world!</body></mail>";

    private static Stream<Arguments> matrix() {
        return Stream.of(
                Arguments.of("xslt", "string"),
                Arguments.of("xslt", "bytes"),
                Arguments.of("xslt", "dom"),
                Arguments.of("xslt", "file"),
                Arguments.of("xslt-saxon", "string"),
                Arguments.of("xslt-saxon", "bytes"),
                Arguments.of("xslt-saxon", "dom"),
                Arguments.of("xslt-saxon", "file"));
    }

    @ParameterizedTest
    @MethodSource("matrix")
    public void xslt(String component, String output) throws Exception {
        final String actual = RestAssured.given()
                .body(BODY)
                .post("/xml/" + component + "?output=" + output)
                .then()
                .statusCode(200)
                .extract().body().asString().trim().replaceAll(">\\s+<", "><");

        if (output.equals("dom")) {
            Assertions.assertEquals(
                    "<classpath-xsl subject=\"Hey\"><cheese><mail><subject>Hey</subject><body>Hello world!</body></mail></cheese></classpath-xsl>",
                    actual);
        } else {
            Assertions.assertEquals(
                    "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><classpath-xsl subject=\"Hey\"><cheese><mail><subject>Hey</subject><body>Hello world!</body></mail></cheese></classpath-xsl>",
                    actual);
        }

        if (output.equals("file")) {
            Assertions.assertEquals(
                    "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><classpath-xsl subject=\"Hey\"><cheese><mail><subject>Hey</subject><body>Hello world!</body></mail></cheese></classpath-xsl>",
                    Files.readString(Path.of("target/xsltme.xml"), Charset.forName("ISO-8859-1")).replaceAll(">\\s+<", "><")
                            .replaceAll("[\\n\\r]", ""));
        }
    }

    @Test
    public void saxonStAX() {
        final String actual = RestAssured.given()
                .body(BODY)
                .post("/xml/stax")
                .then()
                .statusCode(200)
                .extract().body().asString().trim().replaceAll(">\\s+<", "><");

        Assertions.assertEquals(
                "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><classpath-xsl subject=\"Hey\"><cheese><mail><subject>Hey</subject><body>Hello world!</body></mail></cheese></classpath-xsl>",
                actual);
    }

    @ParameterizedTest
    @CsvSource(value = { "xslt,''", "xslt,classpath:", "xslt-saxon,''", "xslt-saxon,classpath:" })
    public void xsltClasspathScheme(String component, String scheme) {
        final String actual = RestAssured.given()
                .queryParam("scheme", scheme)
                .body(BODY)
                .post("/xml/" + component + "/classpath-scheme")
                .then()
                .statusCode(200)
                .extract().body().asString().trim().replaceAll(">\\s+<", "><");

        Assertions.assertEquals(
                "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><classpath-scheme-xsl subject=\"Hey\"><cheese><mail><subject>Hey</subject><body>Hello world!</body></mail></cheese></classpath-scheme-xsl>",
                actual);
    }

    @Test
    public void xsltSourceBody() {
        final String actual = RestAssured.given()
                .body(BODY)
                .post("/xml/xslt-source-body")
                .then()
                .statusCode(200)
                .extract().body().asString().trim().replaceAll(">\\s+<", "><");

        Assertions.assertEquals(
                "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><classpath-xsl subject=\"Hey\"><cheese><mail><subject>Hey</subject><body>Hello world!</body></mail></cheese></classpath-xsl>",
                actual);
    }

    @Test
    public void xsltExternalEntityInSourceBodyIsNotResolved() throws Exception {
        final String secret = "TOP-SECRET-CONTENT";
        final Path secretFile = Files.createTempFile("xslt-secret", ".txt");
        try {
            Files.writeString(secretFile, secret);

            final String actual = RestAssured.given()
                    .body("<?xml version='1.0'?><!DOCTYPE mail [<!ENTITY xxe SYSTEM '" + secretFile.toUri() + "'>]>"
                            + "<mail><subject>&xxe;</subject><body>Hello world!</body></mail>")
                    .post("/xml/xslt-source-body")
                    .then()
                    .extract().body().asString();

            Assertions.assertFalse(actual.contains(secret), "The external entity was resolved into the transformation result");
        } finally {
            Files.deleteIfExists(secretFile);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "extension-function", "extension-function-app" })
    public void xsltExtensionFunction(String stylesheet) {
        final String actual = RestAssured.given()
                .body(BODY)
                .post("/xml/xslt-extension-function/" + stylesheet)
                .then()
                .statusCode(200)
                .extract().body().asString().trim().replaceAll(">\\s+<", "><");

        Assertions.assertEquals(
                "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><extension-function-xsl>Hey-Hello world!</extension-function-xsl>",
                actual);
    }

    @Test
    @DisabledOnIntegrationTest("xslt-saxon extension function does not be supported in native mode")
    public void saxonExtensionFunction() {
        final String actual = RestAssured.given()
                .body(BODY)
                .post("/xml/xslt-saxon-extension-function")
                .then()
                .statusCode(200)
                .extract().body().asString().trim().replaceAll(">\\s+<", "><");

        Assertions.assertEquals(
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Test1>3</Test1><Test2>abccde</Test2><Test3>xyz</Test3>",
                actual);
    }

    @ParameterizedTest
    @ValueSource(strings = { "xslt", "xslt-saxon" })
    public void xsltCustomURIResolver(String component) {
        final String actual = RestAssured.given()
                .body(BODY)
                .post("/xml/" + component + "/custom-uri-resolver")
                .then()
                .statusCode(200)
                .extract().body().asString().trim().replaceAll(">\\s+<", "><");

        Assertions.assertEquals(
                "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>" + XsltProducers.EXPECTED_XML_CONSTANT,
                actual);
    }

    @ParameterizedTest
    @ValueSource(strings = { "xslt", "xslt-saxon" })
    public void xsltInclude(String component) {
        final String actual = RestAssured.given()
                .body(BODY)
                .post("/xml/" + component + "/include")
                .then()
                .statusCode(200)
                .extract().body().asString().trim().replaceAll(">\\s+<", "><");

        Assertions.assertEquals(
                "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><classpath-xsl subject=\"Hey\"><cheese><mail><subject>Hey</subject><body>Hello world!</body></mail></cheese></classpath-xsl>",
                actual);
    }

    @ParameterizedTest
    @ValueSource(strings = { "xslt", "xslt-saxon" })
    @DisabledOnIntegrationTest("forwarding xslt error and warn messages does not be supported in native mode")
    public void xsltTerminate(String component) {
        RestAssured.given()
                .body("<staff><programmer><name>Daisy Duck</name><dob></dob></programmer></staff>")
                .post("/xml/" + component + "/terminate")
                .then()
                .statusCode(200)
                .body(is("Error: DOB is an empty string!"));
    }

    @Test
    public void htmlTransform() throws Exception {
        String html = IOUtils.toString(getClass().getResourceAsStream("/test.html"), Charset.forName("UTF-8"));

        final String actual = RestAssured.given()
                .contentType(ContentType.HTML)
                .accept(ContentType.TEXT)
                .body(html)
                .post("/xml/html-transform")
                .then()
                .statusCode(200)
                .extract().body().asString().trim().replaceAll(">\\s+<", "><");

        Assertions.assertEquals(
                "<html><head><META http-equiv=\"Content-Type\" content=\"text/html; charset=ISO-8859-1\"><title>Title</title></head><body><h1>Title</h1><p>Paragraph Contents</p></body></html>",
                actual);
    }

    @Test
    public void htmlToText() throws Exception {
        String html = IOUtils.toString(getClass().getResourceAsStream("/test.html"), Charset.forName("UTF-8"));

        final String actual = RestAssured.given()
                .contentType(ContentType.HTML)
                .accept(ContentType.TEXT)
                .body(html)
                .post("/xml/html-to-text")
                .then()
                .statusCode(200)
                .extract().body().asString().trim();

        Assertions.assertEquals(
                "= Title" + System.lineSeparator()
                        + System.lineSeparator()
                        + "Paragraph Contents",
                actual);
    }

    @Test
    public void xpathLanguage() {
        // Tests a simple xpath driven content based router
        RestAssured.given()
                .contentType(ContentType.XML)
                .body("<orders><order><id>1</id><country>UK</country><total>2.54</total></order></orders>")
                .post("/xml/xpath")
                .then()
                .statusCode(200)
                .body(is("Country UK"));

        RestAssured.given()
                .contentType(ContentType.XML)
                .body("<orders><order><id>1</id><country>FR</country><total>9.99</total></order></orders>")
                .post("/xml/xpath")
                .then()
                .statusCode(200)
                .body(is("Invalid country code"));
    }

    @Test
    public void xtokenizeLanguage() {
        String expectedResult = "<c:child some_attr='a' anotherAttr='a' xmlns:c=\"urn:c\"></c:child>,<c:child some_attr='b' anotherAttr='b' xmlns:c=\"urn:c\"></c:child>";
        String xml = "<?xml version='1.0' encoding='UTF-8'?>"
                + "<c:parent xmlns:c='urn:c'>"
                + "<c:child some_attr='a' anotherAttr='a'>"
                + "</c:child>"
                + "<c:child some_attr='b' anotherAttr='b'>"
                + "</c:child>"
                + "</c:parent>";

        // Tests a simple xpath driven content based router
        RestAssured.given()
                .contentType(ContentType.XML)
                .body(xml)
                .post("/xml/xtokenize")
                .then()
                .statusCode(200)
                .body(is(expectedResult));
    }
}
