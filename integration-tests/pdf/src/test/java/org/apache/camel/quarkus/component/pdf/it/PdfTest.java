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
package org.apache.camel.quarkus.component.pdf.it;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.smallrye.certs.Format;
import io.smallrye.certs.junit5.Certificate;
import io.smallrye.certs.junit5.Certificates;
import io.smallrye.common.os.OS;
import org.apache.commons.io.FileUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Certificates(baseDir = "target/certs", certificates = {
        @Certificate(name = "pdf", password = "secret", formats = { Format.PKCS12 }),
})
@QuarkusTest
class PdfTest {

    @BeforeEach
    public void beforeEach() {
        // Disable tests on GitHub Actions Windows runners. Font cache building is too slow and restoring saved caches is too unreliable
        Assumptions.assumeFalse(OS.current().equals(OS.WINDOWS) && "true".equals(System.getenv("CI")));
    }

    @Order(1)
    @Test
    public void createFromTextShouldReturnANewPdfDocument() throws IOException {
        byte[] bytes = RestAssured.given().contentType(ContentType.TEXT)
                .body("content to be included in the created pdf document").post("/pdf/createFromText").then().statusCode(201)
                .extract().asByteArray();

        PDDocument doc = Loader.loadPDF(bytes);
        PDFTextStripper pdfTextStripper = new PDFTextStripper();
        String text = pdfTextStripper.getText(doc);
        assertEquals(1, doc.getNumberOfPages());
        assertTrue(text.contains("content to be included in the created pdf document"));
        doc.close();
    }

    @Order(2)
    @Test
    public void appendTextShouldReturnAnUpdatedPdfDocument() throws IOException {
        byte[] bytes = RestAssured.given().contentType(ContentType.TEXT).body("another line that should be appended")
                .put("/pdf/appendText").then().statusCode(200).extract().asByteArray();

        PDDocument doc = Loader.loadPDF(bytes);
        PDFTextStripper pdfTextStripper = new PDFTextStripper();
        String text = pdfTextStripper.getText(doc);
        assertEquals(2, doc.getNumberOfPages());
        assertTrue(text.contains("content to be included in the created pdf document"));
        assertTrue(text.contains("another line that should be appended"));
        doc.close();
    }

    @Order(3)
    @Test
    public void extractTextShouldReturnUpdatedText() {
        String pdfText = RestAssured.get("/pdf/extractText").then().statusCode(200).extract().asString();

        assertTrue(pdfText.contains("content to be included in the created pdf document"));
        assertTrue(pdfText.contains("another line that should be appended"));
    }

    @Test
    public void extractTextWithIdentityHFont() throws IOException {
        // PDType0Font embeds the font with the Identity-H encoding, a predefined CMap which FontBox loads by name
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument();
                InputStream font = PdfTest.class
                        .getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(doc, page)) {
                content.beginText();
                content.setFont(PDType0Font.load(doc, font), 12);
                content.newLineAtOffset(50, 700);
                content.showText("Identity-H encoded text");
                content.endText();
            }
            doc.save(pdf);
        }

        RestAssured.given()
                .contentType(ContentType.BINARY)
                .body(pdf.toByteArray())
                .post("/pdf/extractText")
                .then()
                .statusCode(200)
                .body(containsString("Identity-H encoded text"));
    }

    @Test
    public void merge() throws IOException {
        byte[] bytesFirstPDF = RestAssured.given().contentType(ContentType.TEXT)
                .body("first content").post("/pdf/createFromText").then().statusCode(201)
                .extract().asByteArray();
        Path firstPdfPath = Files.createTempFile("firstPdf", ".pdf");
        Files.write(firstPdfPath, bytesFirstPDF);
        byte[] bytesSecondPDF = RestAssured.given().contentType(ContentType.TEXT)
                .body("second content").post("/pdf/createFromText").then().statusCode(201)
                .extract().asByteArray();
        Path secondPdfPath = Files.createTempFile("secondPdf", ".pdf");
        Files.write(secondPdfPath, bytesSecondPDF);

        byte[] bytesMergedPDF = RestAssured.given()
                .queryParam("firstPdf", firstPdfPath.toString())
                .queryParam("secondPdf", secondPdfPath.toString())
                .post("/pdf/merge").then().statusCode(201)
                .extract().asByteArray();

        PDDocument doc = Loader.loadPDF(bytesMergedPDF);
        PDFTextStripper pdfTextStripper = new PDFTextStripper();
        String text = pdfTextStripper.getText(doc);
        assertEquals(2, doc.getNumberOfPages());
        assertTrue(text.contains("first content\nsecond content"));

        doc.close();
    }

    @Test
    public void mergeWithComplexPdf() throws IOException {
        InputStream pageLabelPdfStream = PdfTest.class.getResourceAsStream("/test_pagelabels.pdf");
        Path firstPdfPath = Files.createTempFile("firstPdf", ".pdf");
        FileUtils.copyInputStreamToFile(pageLabelPdfStream, firstPdfPath.toFile());

        InputStream complexPdfStream = PdfTest.class.getResourceAsStream(
                "/pdf-with-several-different-contents.pdf");
        Path secondPdfPath = Files.createTempFile("secondPdf", ".pdf");
        FileUtils.copyInputStreamToFile(complexPdfStream, secondPdfPath.toFile());
        byte[] bytesMergedPDF = RestAssured.given()
                .queryParam("firstPdf", firstPdfPath.toString())
                .queryParam("secondPdf", secondPdfPath.toString())
                .post("/pdf/merge").then().statusCode(201)
                .extract().asByteArray();

        PDDocument doc = Loader.loadPDF(bytesMergedPDF);
        PDFTextStripper pdfTextStripper = new PDFTextStripper();
        String text = pdfTextStripper.getText(doc);
        assertEquals(15, doc.getNumberOfPages());
        assertTrue(text.contains("A shape"));

        doc.close();
    }

    @Test
    public void encryptDecrypt() throws IOException {
        final String ownerPassword = "p4ssw0rd";
        final String userPassword = "2s3cr3t!";

        // Encrypt
        byte[] bytes = RestAssured.given()
                .contentType(ContentType.TEXT)
                .queryParam("ownerPassword", ownerPassword)
                .queryParam("userPassword", userPassword)
                .body("content to be included in the created pdf document")
                .post("/pdf/encrypt/standard")
                .then()
                .statusCode(201)
                .extract()
                .asByteArray();

        // Test loading the PDF without credentials
        Assertions.assertThrows(InvalidPasswordException.class, () -> Loader.loadPDF(bytes));

        // Decrypt
        RestAssured.given()
                .contentType(ContentType.BINARY)
                .queryParam("password", ownerPassword)
                .body(bytes)
                .post("/pdf/decrypt/standard")
                .then()
                .statusCode(200)
                .body(containsString("content to be included in the created pdf document"));
    }

    @Test
    public void encryptDecryptPublicKey() {
        final String content = "content to be encrypted for a certificate recipient";

        byte[] bytes = RestAssured.given()
                .contentType(ContentType.TEXT)
                .body(content)
                .post("/pdf/encrypt/publicKey")
                .then()
                .statusCode(200)
                .extract()
                .asByteArray();

        Assertions.assertThrows(IOException.class, () -> Loader.loadPDF(bytes));

        RestAssured.given()
                .contentType(ContentType.BINARY)
                .body(bytes)
                .post("/pdf/decrypt/publicKey")
                .then()
                .statusCode(200)
                .body(containsString(content));
    }

    @Test
    public void cmykToRgb() {
        RestAssured.get("/pdf/cmykToRgb")
                .then()
                .statusCode(200)
                .body(is("231f20"));
    }
}
