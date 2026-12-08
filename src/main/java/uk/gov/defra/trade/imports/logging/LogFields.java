package uk.gov.defra.trade.imports.logging;

/**
 * The keys of the key-value pairs a log line carries its context in, each a field CDP keeps.
 */
public final class LogFields {

  public static final String TENANT_MESSAGE = "tenant.message";
  public static final String HTTP_REQUEST_METHOD = "http.request.method";
  public static final String URL_PATH = "url.path";
  public static final String TRACE_ID = "trace.id";
  public static final String EVENT_CATEGORY = "event.category";
  public static final String EVENT_ACTION = "event.action";
  public static final String EVENT_OUTCOME = "event.outcome";
  public static final String EVENT_DURATION = "event.duration";
  public static final String HTTP_RESPONSE_STATUS_CODE = "http.response.status_code";

  private LogFields() {}
}
