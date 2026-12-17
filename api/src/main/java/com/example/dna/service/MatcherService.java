package com.example.dna.service;

import com.example.dna.core.io.PackedSequence;
import com.example.dna.core.online.AhoCorasickStrategy;
import com.example.dna.core.online.KmpStrategy;
import com.example.dna.core.online.MatchResult;
import com.example.dna.core.online.StringMatchingStrategy;
import com.example.dna.model.SearchHistory;
import com.example.dna.repository.SearchHistoryRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service layer for DNA pattern matching operations.
 *
 * Uses the Strategy Pattern: the core algorithms are registered as beans in
 * AlgorithmConfig and injected as a Map keyed by their bean name.
 * This eliminates the switch-case and makes adding new algorithms trivial.
 */
@Service
public class MatcherService {

    private final Map<String, StringMatchingStrategy> strategies;
    private final SearchHistoryRepository historyRepository;

    /**
     * Spring auto-injects all beans implementing StringMatchingStrategy,
     * keyed by their @Component name (e.g. "KMP", "NAIVE").
     */
    public MatcherService(Map<String, StringMatchingStrategy> strategies,
                          SearchHistoryRepository historyRepository) {
        this.strategies = strategies;
        this.historyRepository = historyRepository;
    }

    /** Single-pattern convenience overload. */
    public List<MatchResult> runSelected(String text, String pattern, String algo) {
        return runSelected(text, List.of(pattern), algo);
    }

    /**
     * Run the selected algorithm. If algo = "ALL", runs all registered algorithms.
     * More than one pattern is only supported by AHO-CORASICK.
     */
    public List<MatchResult> runSelected(String text, List<String> patterns, String algo) {
        if (patterns.size() == 1 && "ALL".equalsIgnoreCase(algo))
            return runAll(text, patterns.get(0));

        PackedSequence cleanText = cleanSequence(text);
        List<String> cleanPatterns = patterns.stream().map(MatcherService::cleanPattern).toList();
        requireNonEmpty(cleanText, cleanPatterns);

        MatchResult result;
        if (cleanPatterns.size() > 1) {
            if (!"AHO-CORASICK".equalsIgnoreCase(algo))
                throw new IllegalArgumentException("Multiple patterns are only supported by AHO-CORASICK");
            result = ((AhoCorasickStrategy) strategies.get("AHO-CORASICK"))
                    .searchMultiple(cleanText, cleanPatterns.toArray(String[]::new));
        } else {
            StringMatchingStrategy strategy = strategies.get(algo.toUpperCase());
            if (strategy == null)
                throw new IllegalArgumentException("Unknown algorithm: " + algo
                        + ". Available: " + strategies.keySet());
            result = strategy.search(cleanText, cleanPatterns.get(0));
        }

        int patternLength = cleanPatterns.stream().mapToInt(String::length).max().orElse(0);
        saveHistory(result, cleanText.length(), patternLength);
        return List.of(result);
    }

    /** Run all registered algorithms for benchmarking */
    public List<MatchResult> runAll(String text, String pattern) {
        PackedSequence cleanText = cleanSequence(text);
        String cleanPattern = cleanPattern(pattern);
        requireNonEmpty(cleanText, List.of(cleanPattern));

        List<MatchResult> results = strategies.values().stream()
                .sorted(Comparator.comparing(StringMatchingStrategy::getName))
                .map(s -> s.search(cleanText, cleanPattern))
                .toList();

        results.forEach(r -> saveHistory(r, cleanText.length(), cleanPattern.length()));
        return results;
    }

    // ─── DNA Utility Methods ─────────────────────────────────

    public String complement(String dna) {
        return dna.toUpperCase().chars()
                .mapToObj(c -> String.valueOf(switch ((char) c) {
                    case 'A' -> 'T'; case 'T' -> 'A';
                    case 'C' -> 'G'; case 'G' -> 'C';
                    default -> 'N';
                })).collect(Collectors.joining());
    }

    public String reverseComplement(String dna) {
        return new StringBuilder(complement(dna)).reverse().toString();
    }

    public double gcContent(String dna) {
        dna = dna.toUpperCase();
        long gc = dna.chars().filter(c -> c == 'G' || c == 'C').count();
        return dna.isEmpty() ? 0 : (gc * 100.0 / dna.length());
    }

    public int hammingDistance(String s1, String s2) {
        s1 = s1.toUpperCase();
        s2 = s2.toUpperCase();
        if (s1.length() != s2.length())
            throw new IllegalArgumentException("Sequences must be equal length for Hamming distance");
        int dist = 0;
        for (int i = 0; i < s1.length(); i++)
            if (s1.charAt(i) != s2.charAt(i)) dist++;
        return dist;
    }

    /** Levenshtein distance with two rolling rows: O(n·m) time, O(min(n, m)) memory. */
    public int editDistance(String s1, String s2) {
        if (s1.length() < s2.length()) { String t = s1; s1 = s2; s2 = t; }
        int m = s2.length();
        int[] prev = new int[m + 1], cur = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= s1.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= m; j++)
                cur[j] = s1.charAt(i - 1) == s2.charAt(j - 1)
                        ? prev[j - 1]
                        : 1 + Math.min(prev[j - 1], Math.min(prev[j], cur[j - 1]));
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[m];
    }

    public int[] getLPS(String pattern) {
        return KmpStrategy.buildLPS(pattern.toUpperCase());
    }

    public Map<String, Integer> kmerFrequency(String dna, int k) {
        dna = dna.toUpperCase();
        Map<String, Integer> freq = new TreeMap<>();
        for (int i = 0; i <= dna.length() - k; i++)
            freq.merge(dna.substring(i, i + k), 1, Integer::sum);
        return freq;
    }

    public List<String> detectMutations(String original, String mutated) {
        original = original.toUpperCase();
        mutated = mutated.toUpperCase();
        List<String> mutations = new ArrayList<>();
        int len = Math.min(original.length(), mutated.length());
        for (int i = 0; i < len; i++)
            if (original.charAt(i) != mutated.charAt(i))
                mutations.add(String.format("pos%d:%c>%c", i + 1, original.charAt(i), mutated.charAt(i)));
        return mutations;
    }

    // ─── Helpers ─────────────────────────────────────────────

    /**
     * Pack pasted text without shifting coordinates: drop only formatting
     * (whitespace, digits); PackedSequence keeps every other non-ACGT symbol
     * in place as N, so it never matches.
     */
    private static PackedSequence cleanSequence(String input) {
        return PackedSequence.of(input.replaceAll("[\\s\\d]", ""));
    }

    private static String cleanPattern(String input) {
        String p = input.toUpperCase().replaceAll("[\\s\\d]", "");
        if (!p.matches("[ACGT]*"))
            throw new IllegalArgumentException(
                    "Pattern may only contain A, C, G, T (send \"patterns\" as a list for multiple patterns)");
        return p;
    }

    private static void requireNonEmpty(CharSequence text, List<String> patterns) {
        if (text.isEmpty() || patterns.isEmpty() || patterns.stream().anyMatch(String::isEmpty))
            throw new IllegalArgumentException("Text and pattern must contain valid DNA bases (A, T, C, G)");
    }

    private void saveHistory(MatchResult result, int textLength, int patternLength) {
        try {
            SearchHistory history = new SearchHistory();
            history.setAlgorithm(result.getName());
            history.setTextLength(textLength);
            history.setPatternLength(patternLength);
            history.setMatchCount(result.getPositions().size());
            history.setComparisons(result.getComparisons());
            history.setTimeNs(result.getTimeNs());
            history.setTimestamp(LocalDateTime.now());
            historyRepository.save(history);
        } catch (Exception ignored) {
            // Don't let history persistence failures break the main flow
        }
    }
}
