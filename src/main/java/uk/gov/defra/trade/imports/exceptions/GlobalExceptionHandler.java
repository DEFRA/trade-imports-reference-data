package uk.gov.defra.trade.imports.exceptions;

import static uk.gov.defra.trade.imports.logging.LogFields.TRACE_ID;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import uk.gov.defra.trade.imports.logging.ExceptionWithoutInput;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

/**
 * Answers application exceptions with RFC 7807 problem details that carry the request's trace id.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ProblemDetail handleValidationException(MethodArgumentNotValidException ex) {
    log.warn("Validation error", ExceptionWithoutInput.standingInFor(ex));

    ProblemDetail problemDetail = problemDetail(
        HttpStatus.BAD_REQUEST,
        "Validation failed for one or more fields",
        "https://api.cdp.defra.cloud/problems/validation-error",
        "Validation Error"
    );

    Map<String, String> errors = new HashMap<>();
    for (FieldError error : ex.getBindingResult().getFieldErrors()) {
      errors.put(error.getField(), error.getDefaultMessage());
    }
    problemDetail.setProperty("errors", errors);

    return problemDetail;
  }

  @ExceptionHandler({
      ConstraintViolationException.class,
      HttpMessageNotReadableException.class,
      MethodArgumentTypeMismatchException.class
  })
  public ProblemDetail handleBadRequestException(Exception ex) {
    Throwable loggedCause =
        ex instanceof HttpMessageNotReadableException
                || ex instanceof MethodArgumentTypeMismatchException
            ? ExceptionWithoutInput.standingInFor(ex)
            : ex;
    log.warn("Bad request", loggedCause);

    return problemDetail(
        HttpStatus.BAD_REQUEST,
        "The request is not valid",
        "https://api.cdp.defra.cloud/problems/bad-request",
        "Bad Request"
    );
  }

  @ExceptionHandler(NotFoundException.class)
  public ProblemDetail handleNotFoundException(NotFoundException ex) {
    log.warn("Resource not found", ex);

    return problemDetail(
        HttpStatus.NOT_FOUND,
        ex.getMessage(),
        "https://api.cdp.defra.cloud/problems/not-found",
        "Resource Not Found"
    );
  }

  @ExceptionHandler(ConflictException.class)
  public ProblemDetail handleConflictException(ConflictException ex) {
    log.warn("Resource conflict", ex);

    return problemDetail(
        HttpStatus.CONFLICT,
        ex.getMessage(),
        "https://api.cdp.defra.cloud/problems/conflict",
        "Resource Conflict"
    );
  }

  @ExceptionHandler(MdmUnavailableException.class)
  public ProblemDetail handleMdmUnavailable(MdmUnavailableException ex) {
    log.warn("MDM unavailable", ex);
    return serviceUnavailable();
  }

  @ExceptionHandler(TokenEndpointUnavailableException.class)
  public ProblemDetail handleTokenEndpointUnavailable(TokenEndpointUnavailableException ex) {
    log.warn("Token endpoint unavailable", ex);
    return serviceUnavailable();
  }

  private ProblemDetail serviceUnavailable() {
    return problemDetail(
        HttpStatus.SERVICE_UNAVAILABLE,
        "Reference data is unavailable. Please try again later.",
        "https://api.cdp.defra.cloud/problems/service-unavailable",
        "Service Unavailable"
    );
  }

  @ExceptionHandler({
      RuntimeException.class,
      IllegalStateException.class,
      IllegalArgumentException.class
  })
  public ProblemDetail handleException(Exception ex) {
    log.error("Unexpected error", ex);

    return problemDetail(
        HttpStatus.INTERNAL_SERVER_ERROR,
        "An unexpected error occurred. Please try again later.",
        "https://api.cdp.defra.cloud/problems/internal-error",
        "Internal Server Error"
    );
  }

  private static ProblemDetail problemDetail(
      HttpStatus status, String detail, String type, String title) {
    ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
    problemDetail.setType(URI.create(type));
    problemDetail.setTitle(title);

    String traceId = MDC.get(TRACE_ID);
    if (traceId != null) {
      problemDetail.setProperty("traceId", traceId);
    }

    return problemDetail;
  }
}
