package com.fatih.bgremover.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

class ApiExceptionHandlerTest {
    @Test
    void handleMultipartErrors_returnsBadRequestForMissingPart() {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        MissingServletRequestPartException ex = new MissingServletRequestPartException("file");

        ResponseEntity<?> response = handler.handleMultipartErrors(ex);

        assertEquals(400, response.getStatusCode().value());
    }

    @Test
    void handleInvalidJson_returnsBadRequest() {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException("bad json");

        ResponseEntity<?> response = handler.handleInvalidJson(ex);

        assertEquals(400, response.getStatusCode().value());
    }
}
