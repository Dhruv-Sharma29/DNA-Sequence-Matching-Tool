package com.example.dna.exception;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlobalExceptionHandlerTest {

    @Test
    void bug6_unexpectedErrorDetailsAreNotSentToClient() {
        var res = new GlobalExceptionHandler().handleGeneric(new RuntimeException("jdbc:secret@host"));
        assertEquals(500, res.getStatusCode().value());
        assertEquals("Internal server error", res.getBody().error());
    }
}
