package com.example.dna.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"genomescan.limits.searches-per-minute=2", "genomescan.limits.max-body-bytes=300"})
class RequestLimitFilterTest {

    @Autowired WebApplicationContext ctx;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx).addFilters(ctx.getBean(RequestLimitFilter.class)).build();
    }

    @Test
    void searchesArePerClientRateLimited() throws Exception {
        String body = "{\"genome\":\"none\",\"patterns\":[\"ACGTACGTAC\"]}";
        for (int i = 0; i < 2; i++) // allowed through (404: no genomes are configured here)
            mvc.perform(post("/api/search").with(r -> { r.setRemoteAddr("10.0.0.1"); return r; })
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
        mvc.perform(post("/api/search").with(r -> { r.setRemoteAddr("10.0.0.1"); return r; })
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"));
        mvc.perform(post("/api/search").with(r -> { r.setRemoteAddr("10.0.0.2"); return r; })
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
    }

    @Test
    void oversizedBodiesAreRejectedBeforeParsing() throws Exception {
        mvc.perform(post("/api/match").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"" + "A".repeat(400) + "\",\"pattern\":\"A\",\"algo\":\"KMP\"}"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.success").value(false));
    }
}
