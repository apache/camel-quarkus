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
package org.apache.camel.quarkus.component.langchain4j.ingest.it;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.smallrye.common.os.OS;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The {@code tika} parser: a PDF dropped into the watched directory is parsed to text in-process
 * and ingested like any text file, the file name as the document id. The fixture is a checked-in
 * one-page PDF carrying the asserted sentence, the same pattern the tika and docling test
 * modules use.
 */
@QuarkusTest
class Langchain4jIngestTikaTest {

    @Test
    void pdfIsParsedAndIngested() throws Exception {
        // Disable on GitHub Actions Windows runners, as FopTest does: building PDFBox's on-disk font
        // cache (the fixture's non-embedded Helvetica consults the system font provider) is too slow
        // and restoring saved caches is too unreliable there
        Assumptions.assumeFalse(OS.current().equals(OS.WINDOWS) && "true".equals(System.getenv("CI")));

        RestAssured.given().contentType(ContentType.BINARY)
                .body(getClass().getResourceAsStream("/pump.pdf").readAllBytes())
                .post("/langchain4j-ingest/binary/reports/pump.pdf")
                .then().statusCode(204);

        // generous on purpose: the first PDF parse on a fresh machine builds PDFBox's on-disk
        // font cache (the fixture's non-embedded Helvetica consults the system font provider),
        // which alone can exceed the usual timeout
        Awaitility.await().atMost(3, TimeUnit.MINUTES).pollInterval(500, TimeUnit.MILLISECONDS)
                .untilAsserted(() -> {
                    Map<String, String> hit = Langchain4jIngestTest.hit(
                            "What does the pump tolerate?", "reports", "DELTA-5");
                    assertNotNull(hit, "the PDF must be parsed and its text ingested");
                    assertEquals("reports", hit.get("pipeline"));
                    assertEquals("pump.pdf", hit.get("documentId"));
                });
    }

    /**
     * A structured format (HTML, from the parser module camel-tika itself ships): adjacent block
     * elements must not glue into one word in the extracted text, and the {@code <head><title>}
     * must not be ingested — Tika's text output keeps the body subtree only. The fixture keeps
     * its two paragraphs adjacent with no whitespace between them, so any separation comes from
     * the parse, not from the fixture's own formatting.
     */
    @Test
    void htmlBlocksStaySeparatedAndTitleIsDropped() throws Exception {
        RestAssured.given().contentType(ContentType.BINARY)
                .body(getClass().getResourceAsStream("/notice.html").readAllBytes())
                .post("/langchain4j-ingest/binary/reports/notice.html")
                .then().statusCode(204);

        Awaitility.await().atMost(30, TimeUnit.SECONDS).pollInterval(500, TimeUnit.MILLISECONDS)
                .untilAsserted(() -> assertNotNull(
                        Langchain4jIngestTest.hit("What opens the second paragraph?", "reports", "OMEGA-3"),
                        "the HTML must be parsed and its text ingested"));

        List<Map<String, String>> hits = Langchain4jIngestTest.hits("maintenance notice", "reports");
        // both paragraphs fit one segment, so the glue check is exercised within a single text
        assertTrue(hits.stream().anyMatch(
                hit -> hit.get("text").contains("GAMMA-7") && hit.get("text").contains("OMEGA-3")),
                "both paragraphs must land in one segment");
        assertTrue(hits.stream().noneMatch(hit -> hit.get("text").contains("GAMMA-7OMEGA-3")),
                "adjacent block elements must stay separated in the extracted text");
        assertTrue(hits.stream().noneMatch(hit -> hit.get("text").contains("Should not be ingested")),
                "the title must not be ingested");
    }

    /**
     * The endpoint+parser combination, and the anti-spoofing contract with it: Tika copies a
     * document's {@code <meta>} entries over the exchange headers, so the document id must have
     * been captured before the parse — a document claiming another id through its own metadata
     * ingests under the identity the consumer delivered, not the forged one.
     */
    @Test
    void consumerFedParserCannotBeIdSpoofed() {
        RestAssured.given().contentType(ContentType.TEXT)
                .body("<html><head><meta name=\"CamelIngestDocumentId\" content=\"spoofed.txt\"/>"
                        + "<title>Should not be ingested</title></head>"
                        + "<body><p>The PSI-9 relay arrives over the feed.</p></body></html>")
                .post("/langchain4j-ingest/feed/htmlfeed/real.html")
                .then().statusCode(200).body(org.hamcrest.Matchers.is("ingested"));

        Map<String, String> hit = Langchain4jIngestTest.hit("What arrives over the feed?", "htmlfeed", "PSI-9");
        assertNotNull(hit, "the HTML must be parsed and its text ingested");
        assertEquals("real.html", hit.get("documentId"),
                "the id must be the one the consumer delivered, not the document's forgery");
        assertTrue(Langchain4jIngestTest.hits("relay", "htmlfeed").stream()
                .noneMatch(h -> "spoofed.txt".equals(h.get("documentId"))),
                "nothing may be ingested under the forged id");
    }

    /**
     * The pre-parse raw-byte guard: on the {@code capped} pipeline ({@code max-document-size=200})
     * a small document ingests — proving the pipeline is live — while an oversized one is
     * rejected before it reaches the parser and never lands in the store; its register key stays
     * uncommitted, so the file is retried (and rejected again) on every poll.
     */
    @Test
    void oversizedDocumentIsRejectedBeforeTheParser() throws Exception {
        RestAssured.given().contentType(ContentType.BINARY)
                .body("<html><body><p>KAPPA-1 fits under the cap.</p></body></html>"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .post("/langchain4j-ingest/binary/capped/small.html")
                .then().statusCode(204);

        Awaitility.await().atMost(30, TimeUnit.SECONDS).pollInterval(500, TimeUnit.MILLISECONDS)
                .untilAsserted(() -> assertNotNull(
                        Langchain4jIngestTest.hit("What fits under the cap?", "capped", "KAPPA-1"),
                        "the small document must be parsed and ingested"));

        // pump.pdf is ~850 bytes, well over the 200-byte cap
        RestAssured.given().contentType(ContentType.BINARY)
                .body(getClass().getResourceAsStream("/pump.pdf").readAllBytes())
                .post("/langchain4j-ingest/binary/capped/pump.pdf")
                .then().statusCode(204);

        // a comment carries the bytes, not the text: parsed, it fits the cap, so only the raw-byte
        // cap keeps it out
        RestAssured.given().contentType(ContentType.BINARY)
                .body(("<html><body><!-- " + "x".repeat(300) + " --><p>LAMBDA-7 hides in markup.</p></body></html>")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .post("/langchain4j-ingest/binary/capped/markup.html")
                .then().statusCode(204);

        // the absence must hold across several poll cycles, not just at one instant
        Awaitility.await().during(3, TimeUnit.SECONDS).atMost(10, TimeUnit.SECONDS)
                .until(() -> Langchain4jIngestTest.hits("What does the pump tolerate?", "capped").stream()
                        .noneMatch(hit -> hit.get("text").contains("DELTA-5") || hit.get("text").contains("LAMBDA-7")));
    }

    /**
     * A delivery whose document id resolves to nothing must fail before the parse: with the
     * exchange property unset, the producer's header fallback would read headers a parsed
     * document may have written — the previous engine failed such a delivery too.
     */
    @Test
    void consumerDeliveryWithoutIdFailsBeforeTheParse() {
        RestAssured.given().contentType(ContentType.TEXT)
                .body("<html><head><meta name=\"CamelIngestDocumentId\" content=\"anonymous-victim.txt\"/></head>"
                        + "<body><p>The RHO-4 module arrives without an id.</p></body></html>")
                .post("/langchain4j-ingest/feed-anonymous/htmlfeed")
                .then().statusCode(200).body(org.hamcrest.Matchers.is("failed"));

        assertTrue(Langchain4jIngestTest.hits("module arrives", "htmlfeed").stream()
                .noneMatch(hit -> hit.get("text").contains("RHO-4")),
                "nothing may be ingested from an id-less delivery");
    }

    /**
     * A consumer-fed parser pipeline still accepts the id carried only as the
     * {@code CamelLangChain4jIngestDocumentId} exchange property, as the previous builder did: it is
     * copied into the header the pre-parse guard and the parser read.
     */
    @Test
    void consumerFedParserReadsIdFromExchangeProperty() {
        RestAssured.given().contentType(ContentType.TEXT)
                .body("<html><body><p>The TAU-6 valve arrives with an exchange property.</p></body></html>")
                .post("/langchain4j-ingest/feed-property/htmlfeed/valve.html")
                .then().statusCode(200).body(org.hamcrest.Matchers.is("ingested"));

        Map<String, String> hit = Langchain4jIngestTest.hit("What arrives with an exchange property?", "htmlfeed",
                "TAU-6");
        assertNotNull(hit, "the HTML must be parsed and its text ingested");
        assertEquals("valve.html", hit.get("documentId"), "the id must come from the exchange property");
    }

    /** The same anti-spoofing contract on a directory pipeline: the file name wins. */
    @Test
    void directoryDocumentCannotSpoofItsId() {
        RestAssured.given().contentType(ContentType.BINARY)
                .body(("<html><head><meta name=\"CamelFileName\" content=\"forged.txt\"/></head>"
                        + "<body><p>The CHI-3 sensor sits in an honest file.</p></body></html>")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .post("/langchain4j-ingest/binary/reports/honest.html")
                .then().statusCode(204);

        Awaitility.await().atMost(30, TimeUnit.SECONDS).pollInterval(500, TimeUnit.MILLISECONDS)
                .untilAsserted(() -> {
                    Map<String, String> hit = Langchain4jIngestTest.hit(
                            "Where does the sensor sit?", "reports", "CHI-3");
                    assertNotNull(hit, "the HTML must be parsed and its text ingested");
                    assertEquals("honest.html", hit.get("documentId"),
                            "the id must be the file name, not the document's forgery");
                });
    }

    /**
     * A consumer-fed parser pipeline whose {@code source.document-id} is a dotted header name
     * ({@code doc.id}): the name is read as a header and copied into the canonical one, so the
     * parser action never substitutes it into its expression, where it would fail the start.
     */
    @Test
    void consumerFedParserReadsDottedIdHeader() {
        RestAssured.given().contentType(ContentType.TEXT)
                .queryParam("header", "doc.id")
                .body("<html><body><p>The SIGMA-2 gauge arrives under a dotted header.</p></body></html>")
                .post("/langchain4j-ingest/feed/dottedfeed/gauge.html")
                .then().statusCode(200).body(org.hamcrest.Matchers.is("ingested"));

        Map<String, String> hit = Langchain4jIngestTest.hit("What arrives under a dotted header?", "dottedfeed",
                "SIGMA-2");
        assertNotNull(hit, "the HTML must be parsed and its text ingested");
        assertEquals("gauge.html", hit.get("documentId"), "the id must come from the doc.id header");
    }
}
