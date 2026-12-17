package com.example.dna.config;

import com.example.dna.core.online.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the core (Spring-free) algorithms as beans. The bean names are the
 * keys MatcherService receives in its strategy map and the API's algo values.
 */
@Configuration
public class AlgorithmConfig {
    @Bean("NAIVE")        StringMatchingStrategy naive()       { return new NaiveStrategy(); }
    @Bean("KMP")          StringMatchingStrategy kmp()         { return new KmpStrategy(); }
    @Bean("RABIN-KARP")   StringMatchingStrategy rabinKarp()   { return new RabinKarpStrategy(); }
    @Bean("BOYER-MOORE")  StringMatchingStrategy boyerMoore()  { return new BoyerMooreStrategy(); }
    @Bean("Z-ALGORITHM")  StringMatchingStrategy zAlgorithm()  { return new ZAlgorithmStrategy(); }
    @Bean("AHO-CORASICK") StringMatchingStrategy ahoCorasick() { return new AhoCorasickStrategy(); }
}
