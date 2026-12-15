package uk.gov.defra.trade.imports.exceptions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static uk.gov.defra.trade.imports.logging.LogFields.TRACE_ID;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.asWrittenByEcsEncoder;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.assertLogsStandInFor;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.assertOneLine;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.assertOneLineWithFieldsAndCause;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.keyValues;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import jakarta.validation.ConstraintViolationException;
import java.lang.reflect.Method;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler exceptionHandler;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler();
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void handleValidationException_shouldReturnBadRequestWithFieldErrors() {
        String traceId = "test-trace-123";
        MDC.put(TRACE_ID, traceId);

        MethodArgumentNotValidException exception = createValidationException(
            new FieldError("notification", "origin", "must not be null"),
            new FieldError("notification", "commodity", "must not be blank")
        );

        ProblemDetail problemDetail = exceptionHandler.handleValidationException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Validation Error");
        assertThat(problemDetail.getDetail()).isEqualTo("Validation failed for one or more fields");
        assertThat(problemDetail.getType()).isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/validation-error"));
        assertThat(problemDetail.getProperties()).containsKey("traceId");
        assertThat(problemDetail.getProperties().get("traceId")).isEqualTo(traceId);

        @SuppressWarnings("unchecked")
        Map<String, String> errors = (Map<String, String>) problemDetail.getProperties().get("errors");
        assertThat(errors).hasSize(2);
        assertThat(errors.get("origin")).isEqualTo("must not be null");
        assertThat(errors.get("commodity")).isEqualTo("must not be blank");
    }

    @Test
    void handleValidationException_shouldHandleNullTraceId() {
        MethodArgumentNotValidException exception = createValidationException(
            new FieldError("notification", "origin", "must not be null")
        );

        ProblemDetail problemDetail = exceptionHandler.handleValidationException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        Map<String, Object> properties = problemDetail.getProperties();
        if (properties != null) {
            assertThat(properties).doesNotContainKey("traceId");
        }
    }

    @Test
    void handleNotFoundException_shouldReturnNotFound() {
        String traceId = "test-trace-456";
        MDC.put(TRACE_ID, traceId);
        NotFoundException exception = new NotFoundException("Notification with id 12345 not found");

        ProblemDetail problemDetail = exceptionHandler.handleNotFoundException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Resource Not Found");
        assertThat(problemDetail.getDetail()).isEqualTo("Notification with id 12345 not found");
        assertThat(problemDetail.getType()).isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/not-found"));
        assertThat(problemDetail.getProperties()).containsKey("traceId");
        assertThat(problemDetail.getProperties().get("traceId")).isEqualTo(traceId);
    }

    @Test
    void handleNotFoundException_shouldHandleNullTraceId() {
        NotFoundException exception = new NotFoundException("Resource not found");

        ProblemDetail problemDetail = exceptionHandler.handleNotFoundException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
        Map<String, Object> properties = problemDetail.getProperties();
        if (properties != null) {
            assertThat(properties).doesNotContainKey("traceId");
        }
    }

    @Test
    void handleConflictException_shouldReturnConflict() {
        String traceId = "test-trace-789";
        MDC.put(TRACE_ID, traceId);
        ConflictException exception = new ConflictException("Notification with reference DRAFT.IMP.2026.001 already exists");

        ProblemDetail problemDetail = exceptionHandler.handleConflictException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Resource Conflict");
        assertThat(problemDetail.getDetail()).isEqualTo("Notification with reference DRAFT.IMP.2026.001 already exists");
        assertThat(problemDetail.getType()).isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/conflict"));
        assertThat(problemDetail.getProperties()).containsKey("traceId");
        assertThat(problemDetail.getProperties().get("traceId")).isEqualTo(traceId);
    }

    @Test
    void handleConflictException_shouldHandleNullTraceId() {
        ConflictException exception = new ConflictException("Resource conflict");

        ProblemDetail problemDetail = exceptionHandler.handleConflictException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
        Map<String, Object> properties = problemDetail.getProperties();
        if (properties != null) {
            assertThat(properties).doesNotContainKey("traceId");
        }
    }

    @Test
    void handleException_shouldReturnInternalServerError_forRuntimeException() {
        String traceId = "test-trace-999";
        MDC.put(TRACE_ID, traceId);
        RuntimeException exception = new RuntimeException("Unexpected database error");

        ProblemDetail problemDetail = exceptionHandler.handleException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Internal Server Error");
        assertThat(problemDetail.getDetail()).isEqualTo("An unexpected error occurred. Please try again later.");
        assertThat(problemDetail.getType()).isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/internal-error"));
        assertThat(problemDetail.getProperties()).containsKey("traceId");
        assertThat(problemDetail.getProperties().get("traceId")).isEqualTo(traceId);
    }

    @Test
    void handleException_shouldReturnInternalServerError_forIllegalStateException() {
        IllegalStateException exception = new IllegalStateException("Invalid state");

        ProblemDetail problemDetail = exceptionHandler.handleException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
    }

    @Test
    void handleException_shouldReturnInternalServerError_forIllegalArgumentException() {
        IllegalArgumentException exception = new IllegalArgumentException("Invalid argument");

        ProblemDetail problemDetail = exceptionHandler.handleException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
    }

    @Test
    void handleException_shouldHandleNullTraceId() {
        RuntimeException exception = new RuntimeException("Error");

        ProblemDetail problemDetail = exceptionHandler.handleException(exception);

        assertThat(problemDetail).isNotNull();
        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        Map<String, Object> properties = problemDetail.getProperties();
        if (properties != null) {
            assertThat(properties).doesNotContainKey("traceId");
        }
    }

    @Test
    void handleBadRequestException_shouldReturnBadRequest() {
        MDC.put(TRACE_ID, "test-trace-400");
        ConstraintViolationException exception =
            new ConstraintViolationException("size: must be less than or equal to 100", Set.of());

        ProblemDetail problemDetail = exceptionHandler.handleBadRequestException(exception);

        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Bad Request");
        assertThat(problemDetail.getDetail()).isEqualTo("The request is not valid");
        assertThat(problemDetail.getType())
            .isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/bad-request"));
        assertThat(problemDetail.getProperties()).containsEntry("traceId", "test-trace-400");
    }

    @Test
    void handleBadRequestException_shouldLogOneWarningWithAFixedMessageAndTheThrowable_whenAConstraintIsViolated() {
        ConstraintViolationException exception =
            new ConstraintViolationException("size: must be less than or equal to 100", Set.of());

        List<ILoggingEvent> lines = loggedBy(
            GlobalExceptionHandler.class, () -> exceptionHandler.handleBadRequestException(exception));

        assertOneLineWithFieldsAndCause(
            lines,
            Level.WARN,
            "Bad request",
            Map.of(),
            ConstraintViolationException.class,
            "size: must be less than or equal to 100");
    }

    @Test
    void handleBadRequestException_shouldLogTheStandInWithoutTheParserMessage_whenTheBodyIsUnreadable() {
        HttpMessageNotReadableException exception = new HttpMessageNotReadableException(
            "JSON parse error: Unrecognized token 'Alice'", (HttpInputMessage) null);

        List<ILoggingEvent> lines = loggedBy(
            GlobalExceptionHandler.class, () -> exceptionHandler.handleBadRequestException(exception));

        ILoggingEvent line = assertOneLine(lines, Level.WARN, "Bad request");
        assertThat(keyValues(line)).isEmpty();
        assertLogsStandInFor(line, HttpMessageNotReadableException.class);
    }

    @Test
    void handleBadRequestException_shouldLogTheStandInAndNoValue_whenARequestParameterHasTheWrongType() {
        MethodArgumentTypeMismatchException exception = typeMismatchException("rejected-token-value");

        ILoggingEvent line = assertOneLine(
            loggedBy(GlobalExceptionHandler.class,
                () -> exceptionHandler.handleBadRequestException(exception)),
            Level.WARN,
            "Bad request");

        assertThat(keyValues(line)).isEmpty();
        assertLogsStandInFor(line, MethodArgumentTypeMismatchException.class);
        assertThat(asWrittenByEcsEncoder(line).toString()).doesNotContain("rejected-token-value");
    }

    @Test
    void handleValidationException_shouldLogTheStandInAndNoRejectedValue() {
        MethodArgumentNotValidException exception = createValidationException(
            new FieldError(
                "notification", "origin", "rejected-origin-value", false, null, null, "must not be null"));

        ILoggingEvent line = assertOneLine(
            loggedBy(GlobalExceptionHandler.class,
                () -> exceptionHandler.handleValidationException(exception)),
            Level.WARN,
            "Validation error");

        assertThat(keyValues(line)).isEmpty();
        assertLogsStandInFor(line, MethodArgumentNotValidException.class);
        assertThat(asWrittenByEcsEncoder(line).toString()).doesNotContain("rejected-origin-value");
    }

    @Test
    void handleNotFoundException_shouldLogOneWarningWithAFixedMessageAndTheThrowable() {
        NotFoundException exception = new NotFoundException("Notification with id 12345 not found");

        List<ILoggingEvent> lines = loggedBy(
            GlobalExceptionHandler.class, () -> exceptionHandler.handleNotFoundException(exception));

        assertOneLineWithFieldsAndCause(
            lines,
            Level.WARN,
            "Resource not found",
            Map.of(),
            NotFoundException.class,
            "Notification with id 12345 not found");
    }

    @Test
    void handleConflictException_shouldLogOneWarningWithAFixedMessageAndTheThrowable() {
        ConflictException exception = new ConflictException("Notification already exists");

        List<ILoggingEvent> lines = loggedBy(
            GlobalExceptionHandler.class, () -> exceptionHandler.handleConflictException(exception));

        assertOneLineWithFieldsAndCause(
            lines,
            Level.WARN,
            "Resource conflict",
            Map.of(),
            ConflictException.class,
            "Notification already exists");
    }

    @Test
    void handleMdmUnavailable_shouldLogOneWarningWithAFixedMessageAndTheThrowable() {
        MdmUnavailableException exception =
            new MdmUnavailableException("MDM returned no body for commodities request for [0102]");

        List<ILoggingEvent> lines = loggedBy(
            GlobalExceptionHandler.class, () -> exceptionHandler.handleMdmUnavailable(exception));

        assertOneLineWithFieldsAndCause(
            lines,
            Level.WARN,
            "MDM unavailable",
            Map.of(),
            MdmUnavailableException.class,
            "MDM returned no body for commodities request for [0102]");
    }

    @Test
    void handleTokenEndpointUnavailable_shouldLogOneWarningWithAFixedMessageAndTheThrowable() {
        TokenEndpointUnavailableException exception =
            new TokenEndpointUnavailableException(
                "Token endpoint unavailable", new RuntimeException("503"));

        List<ILoggingEvent> lines = loggedBy(
            GlobalExceptionHandler.class,
            () -> exceptionHandler.handleTokenEndpointUnavailable(exception));

        assertOneLineWithFieldsAndCause(
            lines,
            Level.WARN,
            "Token endpoint unavailable",
            Map.of(),
            TokenEndpointUnavailableException.class,
            "Token endpoint unavailable");
    }

    @Test
    void handleException_shouldLogOneErrorWithAFixedMessageAndTheThrowable() {
        RuntimeException exception = new RuntimeException("Unexpected database error");

        List<ILoggingEvent> lines = loggedBy(
            GlobalExceptionHandler.class, () -> exceptionHandler.handleException(exception));

        assertOneLineWithFieldsAndCause(
            lines,
            Level.ERROR,
            "Unexpected error",
            Map.of(),
            RuntimeException.class,
            "Unexpected database error");
    }

    @Test
    void handleMdmUnavailable_shouldReturnServiceUnavailable() {
        MDC.put(TRACE_ID, "test-trace-503");
        MdmUnavailableException exception =
            new MdmUnavailableException("MDM returned no body for commodities request for [0102]");

        ProblemDetail problemDetail = exceptionHandler.handleMdmUnavailable(exception);

        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Service Unavailable");
        assertThat(problemDetail.getDetail())
            .isEqualTo("Reference data is unavailable. Please try again later.");
        assertThat(problemDetail.getType())
            .isEqualTo(URI.create("https://api.cdp.defra.cloud/problems/service-unavailable"));
        assertThat(problemDetail.getProperties()).containsEntry("traceId", "test-trace-503");
    }

    @Test
    void handleTokenEndpointUnavailable_shouldReturnServiceUnavailable() {
        MDC.put(TRACE_ID, "test-trace-token-503");
        TokenEndpointUnavailableException exception =
            new TokenEndpointUnavailableException(
                "Token endpoint unavailable", new RuntimeException("503"));

        ProblemDetail problemDetail = exceptionHandler.handleTokenEndpointUnavailable(exception);

        assertThat(problemDetail.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        assertThat(problemDetail.getTitle()).isEqualTo("Service Unavailable");
        assertThat(problemDetail.getDetail())
            .isEqualTo("Reference data is unavailable. Please try again later.");
        assertThat(problemDetail.getProperties()).containsEntry("traceId", "test-trace-token-503");
    }

    private MethodArgumentTypeMismatchException typeMismatchException(String value) {
        try {
            MethodParameter methodParameter = new MethodParameter(this.getClass().getDeclaredMethod("setUp"), -1);
            return new MethodArgumentTypeMismatchException(
                value, Long.class, "concurrencyToken", methodParameter, new NumberFormatException(value));
        } catch (NoSuchMethodException e) {
            throw new RuntimeException("Failed to create test MethodParameter", e);
        }
    }

    private MethodArgumentNotValidException createValidationException(FieldError... fieldErrors) {
        try {
            Method testMethod = this.getClass().getDeclaredMethod("setUp");
            MethodParameter methodParameter = new MethodParameter(testMethod, -1);

            BindingResult bindingResult = mock(BindingResult.class);
            when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldErrors));

            return new MethodArgumentNotValidException(methodParameter, bindingResult);
        } catch (NoSuchMethodException e) {
            throw new RuntimeException("Failed to create test MethodParameter", e);
        }
    }
}
