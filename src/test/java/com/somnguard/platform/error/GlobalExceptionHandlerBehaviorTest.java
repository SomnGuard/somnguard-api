package com.somnguard.platform.error;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class GlobalExceptionHandlerBehaviorTest {

    @Test
    void fallsBackToRequestIdHeaderWhenTraceIdHeaderIsBlank() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader("X-Trace-Id")).thenReturn("  ");
        when(request.getHeader("X-Request-Id")).thenReturn(" request-123 ");

        ResponseEntity<ErrorResponse> response = new GlobalExceptionHandler(request)
                .handleIllegalArgument(new IllegalArgumentException("invalid input"));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("request-123", response.getBody().error().trace_id());
    }

    @Test
    void usesMdcTraceIdWhenRequestIsUnavailable() {
        MDC.put("traceId", "mdc-trace-456");
        try {
            ResponseEntity<ErrorResponse> response = new GlobalExceptionHandler()
                    .handleIllegalArgument(new IllegalArgumentException("invalid input"));

            assertEquals("mdc-trace-456", response.getBody().error().trace_id());
        } finally {
            MDC.remove("traceId");
        }
    }

    @Test
    void distinguishesDeviceAssignmentConflictsFromOtherIntegrityConflicts() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();

        ResponseEntity<ErrorResponse> assignment = handler.handleDataIntegrity(
                new DataIntegrityViolationException("duplicate device_assignment"));
        ResponseEntity<ErrorResponse> other = handler.handleDataIntegrity(
                new DataIntegrityViolationException("duplicate global key"));

        assertEquals(HttpStatus.CONFLICT, assignment.getStatusCode());
        assertEquals("DEVICE_CONFLICT", assignment.getBody().error().code());
        assertEquals(HttpStatus.CONFLICT, other.getStatusCode());
        assertEquals("DATA_CONFLICT", other.getBody().error().code());
    }
}
