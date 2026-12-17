package com.example.dna.controller;

import com.example.dna.core.crispr.CrisprSearch;
import com.example.dna.core.crispr.CrisprSearch.OffTarget;
import com.example.dna.core.crispr.OffTargetFormat;
import com.example.dna.core.index.FmIndex;
import com.example.dna.core.index.MismatchSearch;
import com.example.dna.core.io.PackedSequence;
import com.example.dna.dto.CrisprRequest;
import com.example.dna.dto.SearchRequest;
import com.example.dna.genome.GenomeRegistry;
import com.example.dna.genome.GenomeRegistry.Genome;
import com.example.dna.job.JobService;
import com.example.dna.job.JobService.Job;
import com.example.dna.job.JobService.Work;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.net.URI;
import java.util.*;

/**
 * API v3: search preloaded, indexed genomes. Coordinates in JSON are 0-based
 * with an exclusive end; TSV export is 1-based, BED export 0-based (as in the CLI).
 *
 * <p>Small requests run immediately and answer 200 with the first page of rows.
 * Larger ones answer 202 with a job ID: follow /api/jobs/{id}/events (SSE) or
 * poll /api/jobs/{id}, then read /api/jobs/{id}/results.
 */
@RestController
@RequestMapping("/api")
@Tag(name = "Genome search (v3)", description = "Indexed genomes: exact, k-mismatch and CRISPR off-target search")
public class SearchController {

    private static final int PAGE_SIZE_MAX = 1000;

    private final GenomeRegistry genomes;
    private final JobService jobs;
    private final int syncBudget;

    public SearchController(GenomeRegistry genomes, JobService jobs,
                            @Value("${genomescan.jobs.sync-budget:100}") int syncBudget) {
        this.genomes = genomes;
        this.jobs = jobs;
        this.syncBudget = syncBudget;
    }

    @GetMapping("/genomes")
    @Operation(summary = "Indexed genomes", description = "Genomes available for search, with their sequences and index sizes")
    public List<Map<String, Object>> genomes() {
        return genomes.all().stream().map(g -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", g.name());
            m.put("length", g.length());
            m.put("indexBytes", g.indexBytes());
            m.put("indexBytesPerBase", Math.round(1000.0 * g.indexBytes() / Math.max(1, g.length())) / 1000.0);
            m.put("sequences", g.chromosomes().stream()
                    .map(c -> Map.of("name", c.name(), "length", c.textLength())).toList());
            return m;
        }).toList();
    }

    @PostMapping("/search")
    @Operation(summary = "Search patterns", description = "Exact or up to 4 mismatches; both strands by default. "
            + "200 with results if small, else 202 with a job ID.")
    public ResponseEntity<Map<String, Object>> search(@Valid @RequestBody SearchRequest req) {
        Genome genome = genomes.get(req.genome());
        int k = req.maxMismatches();
        List<String> patterns = req.patterns().stream().map(String::toUpperCase).toList();
        for (String p : patterns)
            if (k > p.length() / 5)
                throw new IllegalArgumentException("maxMismatches " + k + " is too many for a " + p.length()
                        + "-base pattern (at most length / 5): it would match most of the genome");
        Work work = progress -> {
            List<OffTarget> rows = new ArrayList<>();
            int done = 0;
            for (String p : patterns) {
                for (FmIndex chrom : genome.chromosomes())
                    for (MismatchSearch.Hit h : MismatchSearch.search(chrom, p, k))
                        if (req.strands().equals("both") || req.strands().charAt(0) == h.strand())
                            rows.add(toRow(p, chrom.name(), h));
                progress.accept(++done);
            }
            return rows;
        };
        return start(patterns.size(), k, work);
    }

    @PostMapping("/crispr")
    @Operation(summary = "CRISPR off-targets", description = "Sites where each spacer matches with up to k mismatches, "
            + "directly followed by the PAM (3', default NGG), on both strands. 200 if small, else 202 with a job ID.")
    public ResponseEntity<Map<String, Object>> crispr(@Valid @RequestBody CrisprRequest req) {
        Genome genome = genomes.get(req.genome());
        int k = req.maxMismatches();
        List<CrisprSearch.Guide> guides = req.guides().stream()
                .map(g -> new CrisprSearch.Guide(g.id() == null || g.id().isBlank() ? g.spacer().toUpperCase() : g.id(),
                        g.spacer().toUpperCase()))
                .toList();
        Work work = progress -> {
            List<OffTarget> rows = new ArrayList<>();
            int done = 0;
            for (CrisprSearch.Guide g : guides) {
                for (FmIndex chrom : genome.chromosomes()) rows.addAll(CrisprSearch.find(chrom, g, req.pam(), k));
                progress.accept(++done);
            }
            return rows;
        };
        return start(guides.size(), k, work);
    }

    @GetMapping("/jobs/{id}")
    @Operation(summary = "Job status")
    public Map<String, Object> job(@PathVariable String id) {
        return withLinks(jobs.get(id));
    }

    @GetMapping(value = "/jobs/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Job progress (SSE)", description = "'progress' events while running, then one 'done' event")
    public SseEmitter events(@PathVariable String id) {
        return jobs.events(id);
    }

    @GetMapping("/jobs/{id}/results")
    @Operation(summary = "Job results", description = "format=json (paged, 0-based), tsv (1-based) or bed (0-based); "
            + "tsv and bed return every row as a download")
    public ResponseEntity<?> results(@PathVariable String id,
                                     @RequestParam(defaultValue = "0") @Min(0) int page,
                                     @RequestParam(defaultValue = "100") @Min(1) @Max(PAGE_SIZE_MAX) int size,
                                     @RequestParam(defaultValue = "json") String format) throws IOException {
        Job job = jobs.get(id);
        if (job.status() == JobService.Status.FAILED)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Job failed: " + job.error());
        if (job.status() != JobService.Status.DONE)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Job is " + job.status() + "; results are not ready");
        switch (format) {
            case "json" -> {
                return ResponseEntity.ok(page(job, page, size));
            }
            case "tsv", "bed" -> {
                StringBuilder out = new StringBuilder();
                if (format.equals("tsv")) {
                    out.append(OffTargetFormat.TSV_HEADER).append('\n');
                    OffTargetFormat.tsv(job.rows(), out);
                } else {
                    OffTargetFormat.bed(job.rows(), out);
                }
                return ResponseEntity.ok()
                        .contentType(format.equals("tsv") ? MediaType.parseMediaType("text/tab-separated-values") : MediaType.TEXT_PLAIN)
                        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"genomescan-" + id + "." + format + "\"")
                        .body(out.toString());
            }
            default -> throw new IllegalArgumentException("format must be json, tsv or bed");
        }
    }

    // ─── Helpers ─────────────────────────────────────────────

    /** Run small requests now (cost: units × 10^k ≤ sync budget); queue the rest. */
    private ResponseEntity<Map<String, Object>> start(int units, int k, Work work) {
        if (units * Math.pow(10, k) <= syncBudget) {
            Job job = jobs.runNow(units, work);
            if (job.status() == JobService.Status.FAILED) throw new IllegalArgumentException(job.error());
            Map<String, Object> body = withLinks(job);
            body.putAll(page(job, 0, PAGE_SIZE_MAX));
            return ResponseEntity.ok(body);
        }
        Job job = jobs.submit(units, work);
        return ResponseEntity.accepted().location(URI.create("/api/jobs/" + job.id())).body(withLinks(job));
    }

    private static Map<String, Object> withLinks(Job job) {
        Map<String, Object> m = job.summary();
        String base = "/api/jobs/" + job.id();
        m.put("links", Map.of("status", base, "events", base + "/events", "results", base + "/results"));
        return m;
    }

    private static Map<String, Object> page(Job job, int page, int size) {
        List<OffTarget> rows = job.rows();
        int from = (int) Math.min((long) page * size, rows.size()), to = Math.min(from + size, rows.size());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("page", page);
        m.put("size", size);
        m.put("totalRows", rows.size());
        m.put("truncated", job.truncated());
        m.put("results", rows.subList(from, to));
        return m;
    }

    /** A plain-pattern hit as a row: target 5'→3' on the matched strand, mismatches in lower case. */
    private static OffTarget toRow(String pattern, String chrom, MismatchSearch.Hit h) {
        String site = h.strand() == '+' ? h.target() : PackedSequence.of(h.target()).reverseComplement().toString();
        StringBuilder target = new StringBuilder(site);
        for (int i = 0; i < pattern.length(); i++)
            if (site.charAt(i) != pattern.charAt(i)) target.setCharAt(i, Character.toLowerCase(site.charAt(i)));
        return new OffTarget(pattern, chrom, h.position(), h.position() + site.length(), h.strand(),
                h.mismatches(), target.toString(), "");
    }
}
