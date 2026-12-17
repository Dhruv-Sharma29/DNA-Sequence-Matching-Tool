package com.example.dna.controller;

import com.example.dna.core.index.FmIndex;
import com.example.dna.core.io.PackedSequence;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** API v3 against a small indexed test genome with planted sites. */
@SpringBootTest
class SearchApiTest {

    static final String SPACER = "GACGCATAAAGATGAGACGC";
    static final String PLUS_SITE = SPACER + "TGG";                    // chr1 at 1000, + strand, exact
    static final String MINUS_SITE = "GCGTCTCATCTTTATGCGTC";           // reverse complement of SPACER
    static String chr1, chr2;

    @DynamicPropertySource
    static void genomes(DynamicPropertyRegistry registry) {
        try {
            Random rnd = new Random(5);
            chr1 = random(rnd, 1000) + PLUS_SITE + random(rnd, 2000);
            // chr2: the spacer with 2 mismatches on the - strand, preceded on + by CCN (NGG on -)
            chr2 = random(rnd, 500) + "CCA" + "GCGTCTCATCTTTATcCGTg" + random(rnd, 500);
            Path dir = Files.createTempDirectory("genomescan-api").resolve("test");
            Files.createDirectories(dir);
            FmIndex.build("chr1", PackedSequence.of(chr1)).save(dir.resolve("chr1.fmi"));
            FmIndex.build("chr2", PackedSequence.of(chr2)).save(dir.resolve("chr2.fmi"));
            registry.add("genomescan.genomes-dir", () -> dir.getParent().toString());
            Path fasta = Files.createTempDirectory("genomescan-fasta");
            Files.writeString(fasta.resolve("chr1.fasta"), ">chr1\n" + chr1 + "\n");
            registry.add("genomescan.fasta-dir", fasta::toString);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String random(Random rnd, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append("ACGT".charAt(rnd.nextInt(4)));
        return sb.toString();
    }

    @Autowired WebApplicationContext ctx;
    MockMvc mvc;
    final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx).build();
    }

    MvcResult post(String path, String body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    @Test
    void listsGenomes() throws Exception {
        mvc.perform(get("/api/genomes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("test"))
                .andExpect(jsonPath("$[0].length").value(chr1.length() + chr2.length()))
                .andExpect(jsonPath("$[0].sequences[*].name", contains("chr1", "chr2")));
    }

    @Test
    void smallSearchAnswersImmediately() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genome\":\"test\",\"patterns\":[\"" + SPACER + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.totalRows").value(1))
                .andExpect(jsonPath("$.results[0].chrom").value("chr1"))
                .andExpect(jsonPath("$.results[0].start").value(1000))
                .andExpect(jsonPath("$.results[0].end").value(1020))
                .andExpect(jsonPath("$.results[0].strand").value("+"))
                .andExpect(jsonPath("$.results[0].target").value(SPACER));

        // the - strand copy on chr2 has 2 mismatches; strands="-" keeps only it
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genome\":\"test\",\"patterns\":[\"" + SPACER + "\"],\"maxMismatches\":2,\"strands\":\"-\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(1))
                .andExpect(jsonPath("$.results[0].chrom").value("chr2"))
                .andExpect(jsonPath("$.results[0].start").value(503))
                .andExpect(jsonPath("$.results[0].mismatches").value(2))
                .andExpect(jsonPath("$.results[0].target").value("cACGgATAAAGATGAGACGC"));
    }

    @Test
    void largeSearchBecomesAJobWithProgressAndPagedResults() throws Exception {
        StringBuilder patterns = new StringBuilder("\"" + SPACER + "\"");
        for (int i = 0; i < 19; i++) patterns.append(",\"").append(chr1, i * 100, i * 100 + 20).append('"');
        MvcResult accepted = post("/api/search", "{\"genome\":\"test\",\"maxMismatches\":1,\"patterns\":[" + patterns + "]}");
        assertEquals(202, accepted.getResponse().getStatus(), accepted.getResponse().getContentAsString());
        JsonNode body = json.readTree(accepted.getResponse().getContentAsString());
        String id = body.get("jobId").asString();
        assertEquals("/api/jobs/" + id, accepted.getResponse().getHeader("Location"));

        JsonNode status = null;
        for (int i = 0; i < 200; i++) {
            status = json.readTree(mvc.perform(get("/api/jobs/" + id)).andReturn().getResponse().getContentAsString());
            if (status.get("status").asString().equals("DONE")) break;
            Thread.sleep(25);
        }
        assertEquals("DONE", status.get("status").asString());
        assertEquals(20, status.get("done").asInt());
        int rows = status.get("rows").asInt();
        assertTrue(rows >= 20, "every pattern occurs at least once");

        mvc.perform(get("/api/jobs/" + id + "/results").param("page", "1").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(rows))
                .andExpect(jsonPath("$.results", hasSize(5)));
        String tsv = mvc.perform(get("/api/jobs/" + id + "/results").param("format", "tsv"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString(".tsv")))
                .andReturn().getResponse().getContentAsString();
        assertEquals(rows + 1, tsv.split("\n").length);
        assertTrue(tsv.startsWith("guide\tchrom\tstart\tend\tstrand\tmismatches\ttarget\tpam\n"));
        assertTrue(tsv.contains(SPACER + "\tchr1\t1001\t1020\t+\t0\t" + SPACER + "\t\n"), "TSV is 1-based");
        String bed = mvc.perform(get("/api/jobs/" + id + "/results").param("format", "bed"))
                .andReturn().getResponse().getContentAsString();
        assertTrue(bed.contains("chr1\t1000\t1020\t" + SPACER + "\t0\t+\n"), "BED is 0-based");

        // SSE for a finished job: one 'done' event, then the stream closes
        MvcResult sse = mvc.perform(get("/api/jobs/" + id + "/events")).andExpect(request().asyncStarted()).andReturn();
        String events = mvc.perform(asyncDispatch(sse)).andReturn().getResponse().getContentAsString();
        assertTrue(events.contains("event:done") && events.contains("\"status\":\"DONE\""), events);
    }

    @Test
    void crisprFindsBothStrandsWithMismatchesMarked() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/crispr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genome\":\"test\",\"guides\":[{\"id\":\"g1\",\"spacer\":\"" + SPACER + "\"}],\"maxMismatches\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.results[0].guide").value("g1"))
                .andExpect(jsonPath("$.results[0].chrom").value("chr1"))
                .andExpect(jsonPath("$.results[0].target").value(PLUS_SITE))
                .andExpect(jsonPath("$.results[1].chrom").value("chr2"))
                .andExpect(jsonPath("$.results[1].start").value(500))
                .andExpect(jsonPath("$.results[1].strand").value("-"))
                .andExpect(jsonPath("$.results[1].target").value("cACGgATAAAGATGAGACGCTGG"));
    }

    @Test
    void servesThePagesAndTheFastaForTheGenomeBrowser() throws Exception {
        for (String page : new String[]{"/index.html", "/learn.html", "/learn.css", "/v3.css", "/benchmarks.html", "/search.js", "/results/stats.json"})
            mvc.perform(get(page)).andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", containsString("no-cache")));   // updates are never served stale
        // igv.js reads the reference in byte ranges
        mvc.perform(get("/genomes/chr1.fasta").header("Range", "bytes=6-15"))
                .andExpect(status().isPartialContent())
                .andExpect(content().string(chr1.substring(0, 10)));
        mvc.perform(get("/genomes/missing.fasta.fai")).andExpect(status().isNotFound());
        mvc.perform(get("/no-such-page.js")).andExpect(status().isNotFound());
    }

    @Test
    void rejectsBadRequestsWithClearErrors() throws Exception {
        record Case(String path, String body, int status, String error) {}
        for (Case c : new Case[]{
                new Case("/api/search", "{\"genome\":\"nope\",\"patterns\":[\"" + SPACER + "\"]}", 404, "Unknown genome"),
                new Case("/api/search", "{\"genome\":\"test\",\"patterns\":[\"ACGT\"]}", 400, "8-64 bases"),
                new Case("/api/search", "{\"genome\":\"test\",\"patterns\":[\"ACGTNACGTA\"]}", 400, "8-64 bases"),
                new Case("/api/search", "{\"genome\":\"test\",\"patterns\":[\"ACGTACGTAC\"],\"maxMismatches\":3}", 400, "too many"),
                new Case("/api/search", "{\"genome\":\"test\",\"patterns\":[\"" + SPACER + "\"],\"strands\":\"x\"}", 400, "strands"),
                new Case("/api/search", "{\"genome\":\"test\",\"patterns\":[]}", 400, "at least one"),
                new Case("/api/search", "{not json", 400, "Malformed JSON"),
                new Case("/api/crispr", "{\"genome\":\"test\",\"guides\":[{\"spacer\":\"ACGT\"}]}", 400, "15-30 bases"),
                new Case("/api/crispr", "{\"genome\":\"test\",\"guides\":[{\"spacer\":\"" + SPACER + "\"}],\"pam\":\"NXG\"}", 400, "IUPAC")}) {
            MvcResult r = post(c.path(), c.body());
            assertEquals(c.status(), r.getResponse().getStatus(), c.body());
            assertTrue(r.getResponse().getContentAsString().contains(c.error()), r.getResponse().getContentAsString());
        }
        mvc.perform(get("/api/jobs/no-such-job")).andExpect(status().isNotFound());
        String id = json.readTree(post("/api/search", "{\"genome\":\"test\",\"patterns\":[\"" + SPACER + "\"]}")
                .getResponse().getContentAsString()).get("jobId").asString();
        mvc.perform(get("/api/jobs/" + id + "/results").param("format", "xml")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/jobs/" + id + "/results").param("size", "5000")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/jobs/" + id + "/results").param("page", "abc")).andExpect(status().isBadRequest());
    }
}
