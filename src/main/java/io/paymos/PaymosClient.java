package io.paymos;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** HMAC-authenticated client for all Paymos Merchant API resources. */
public final class PaymosClient {
  /** Injectable HTTP boundary used for testing and custom transports. */
  public interface Transport {
    /** Sends one fully prepared HTTP request. */
    Response send(
        String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout)
        throws Exception;
  }

  /** Transport response preserving status, body, and multi-value headers. */
  public record Response(int status, String body, Map<String, List<String>> headers) {
    public Response {
      Objects.requireNonNull(body, "Response body is required");
      headers = headers == null ? Map.of() : Map.copyOf(headers);
    }
  }

  private static final ObjectMapper JSON = JsonSupport.MAPPER;
  private final String apiKey;
  private final String apiSecret;
  private final String baseUrl;
  private final Transport transport;
  private final Clock clock;
  private final int maxRetries;
  private final Duration baseDelay;
  private final Duration timeout;

  /** Public catalog operations. */
  public final CatalogResource catalog;

  /** Exchange rate operations. */
  public final RatesResource rates;

  /** Project discovery operations. */
  public final ProjectsResource projects;

  /** Invoice operations. */
  public final Invoices invoices;

  /** Withdrawal operations. */
  public final Withdrawals withdrawals;

  /** Invoice refund operations. */
  public final Refunds refunds;

  /** Payment channel operations. */
  public final PaymentChannels paymentChannels;

  /** Payment channel deposit feed operations. */
  public final PaymentChannelDeposits paymentChannelDeposits;

  /** Balance operations. */
  public final Balances balances;

  /** Merchant API system operations. */
  public final SystemResource system;

  /** Creates a client using the production base URL and safe retry defaults. */
  public PaymosClient(String apiKey, String apiSecret) {
    this(
        apiKey,
        apiSecret,
        "https://api.paymos.io",
        defaultTransport(),
        Clock.systemUTC(),
        2,
        Duration.ofMillis(150),
        Duration.ofSeconds(30));
  }

  /**
   * Creates a client against a non-default API origin, keeping every other default.
   *
   * <p>Without this overload the only constructor that accepts a base URL also demands a {@link
   * Transport}, a {@link Clock} and the full retry/timeout set — and the default transport is
   * private, so pointing the SDK at a sandbox, a staging host or a corporate proxy meant
   * reimplementing HTTP by hand. Every other Paymos SDK exposes the base URL as one option.
   */
  public PaymosClient(String apiKey, String apiSecret, String baseUrl) {
    this(
        apiKey,
        apiSecret,
        baseUrl,
        defaultTransport(),
        Clock.systemUTC(),
        2,
        Duration.ofMillis(150),
        Duration.ofSeconds(30));
  }

  /** Creates a client with explicit transport, clock, retry, and timeout options. */
  public PaymosClient(
      String apiKey,
      String apiSecret,
      String baseUrl,
      Transport transport,
      Clock clock,
      int maxRetries,
      Duration baseDelay,
      Duration timeout) {
    require(apiKey, "API key");
    require(apiSecret, "API secret");
    String normalizedBaseUrl = validateBaseUrl(baseUrl);
    if (maxRetries < 0 || maxRetries > 10)
      throw new IllegalArgumentException("maxRetries must be between 0 and 10");
    if (baseDelay == null || baseDelay.isNegative())
      throw new IllegalArgumentException("Base retry delay cannot be negative");
    if (timeout == null || timeout.isNegative() || timeout.isZero())
      throw new IllegalArgumentException("Timeout must be positive");

    this.apiKey = apiKey;
    this.apiSecret = apiSecret;
    this.baseUrl = normalizedBaseUrl;
    this.transport = Objects.requireNonNull(transport, "Transport is required");
    this.clock = Objects.requireNonNull(clock, "Clock is required");
    this.maxRetries = maxRetries;
    this.baseDelay = baseDelay;
    this.timeout = timeout;
    catalog = new CatalogResource();
    rates = new RatesResource();
    projects = new ProjectsResource();
    invoices = new Invoices();
    withdrawals = new Withdrawals();
    refunds = new Refunds();
    paymentChannels = new PaymentChannels();
    paymentChannelDeposits = new PaymentChannelDeposits();
    balances = new Balances();
    system = new SystemResource();
  }

  private <T> T request(
      String method, String path, String query, Object payload, JavaType responseType) {
    return request(method, path, query, payload, responseType, true);
  }

  private <T> T request(
      String method,
      String path,
      String query,
      Object payload,
      JavaType responseType,
      boolean authenticated) {
    final String body;
    try {
      body = payload == null ? "" : JSON.writeValueAsString(payload);
    } catch (Exception error) {
      throw new PaymosException("Paymos request payload cannot be serialized", error);
    }
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);

    for (int attempt = 0; attempt <= maxRetries; attempt++) {
      Map<String, String> headers;
      if (authenticated) {
        String timestamp = Long.toString(clock.instant().getEpochSecond());
        headers =
            Map.of(
                "Authorization",
                RequestSigner.authorizationHeader(
                    apiKey, apiSecret, timestamp, method, path, query, body),
                "X-Request-Timestamp",
                timestamp,
                "Content-Type",
                "application/json",
                "Accept",
                "application/json",
                "User-Agent",
                "paymos-java/" + SdkVersion.VALUE);
      } else {
        headers =
            Map.of("Accept", "application/json", "User-Agent", "paymos-java/" + SdkVersion.VALUE);
      }

      Response response;
      try {
        response =
            transport.send(method, URI.create(baseUrl + path + query), headers, bytes, timeout);
      } catch (InterruptedException error) {
        Thread.currentThread().interrupt();
        throw new PaymosException("Paymos request interrupted", error);
      } catch (Exception error) {
        if (attempt < maxRetries && safe(method)) {
          sleep(backoff(attempt));
          continue;
        }
        throw new PaymosException("Paymos request failed", error);
      }

      if (attempt < maxRetries
          && (response.status == 429 || (response.status >= 500 && safe(method)))) {
        sleep(retryDelay(response.headers, attempt));
        continue;
      }
      if (response.status < 200 || response.status >= 300)
        throw new PaymosApiException(
            response.status, response.body, HttpHeaders.of(response.headers, (a, b) -> true));
      if (response.body.isEmpty())
        throw new PaymosException("Paymos API returned an empty response");

      try {
        return JSON.readValue(response.body, responseType);
      } catch (Exception error) {
        throw new PaymosException("Paymos API returned invalid JSON", error);
      }
    }
    throw new IllegalStateException("Unreachable retry state");
  }

  private Duration retryDelay(Map<String, List<String>> headers, int attempt) {
    String value =
        headers.entrySet().stream()
            .filter(entry -> entry.getKey().equalsIgnoreCase("Retry-After"))
            .flatMap(entry -> entry.getValue().stream())
            .findFirst()
            .orElse("");
    try {
      long seconds = Long.parseLong(value);
      if (seconds >= 0) return Duration.ofSeconds(seconds);
    } catch (NumberFormatException | ArithmeticException ignored) {
      // Retry-After may instead be an RFC 7231 HTTP date.
    }
    try {
      Duration delay =
          Duration.between(
              clock.instant(),
              ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant());
      return delay.isNegative() ? Duration.ZERO : delay;
    } catch (DateTimeParseException ignored) {
      return backoff(attempt);
    }
  }

  private Duration backoff(int attempt) {
    return baseDelay.multipliedBy(1L << attempt);
  }

  private static boolean safe(String method) {
    return Set.of("GET", "HEAD", "OPTIONS").contains(method.toUpperCase(Locale.ROOT));
  }

  private static void sleep(Duration value) {
    try {
      Thread.sleep(value.toMillis());
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new PaymosException("Paymos retry interrupted", error);
    }
  }

  private static Transport defaultTransport() {
    HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    return transport(client);
  }

  // Package-visible so the full-body deadline and cancellation can be tested without a server.
  static Transport transport(HttpClient client) {
    return (method, uri, headers, body, timeout) -> {
      HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(timeout);
      headers.forEach(builder::header);
      builder.method(
          method,
          body.length == 0
              ? HttpRequest.BodyPublishers.noBody()
              : HttpRequest.BodyPublishers.ofByteArray(body));
      CompletableFuture<HttpResponse<String>> pending =
          client.sendAsync(
              builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
      try {
        // HttpRequest.timeout may stop timing at headers. Bound the complete body as well.
        HttpResponse<String> response = pending.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
        return new Response(response.statusCode(), response.body(), response.headers().map());
      } catch (TimeoutException error) {
        pending.cancel(true);
        throw new HttpTimeoutException("Paymos HTTP response body deadline exceeded");
      } catch (InterruptedException error) {
        pending.cancel(true);
        throw error;
      } catch (ExecutionException error) {
        if (error.getCause() instanceof Exception cause) throw cause;
        throw error;
      }
    };
  }

  /** Invoice resource operations. */
  public final class Invoices {
    /** Creates an invoice. */
    public Invoice create(CreateInvoiceRequest payload) {
      Objects.requireNonNull(payload);
      // The server reads quantity as a positive int32; int already stops at its maximum.
      if (payload.products() != null
          && payload.products().stream().anyMatch(product -> product.quantity() < 1)) {
        throw new IllegalArgumentException("products[].quantity must be between 1 and 2147483647");
      }
      return request(
          "POST", "/v1/invoices", "", Objects.requireNonNull(payload), type(Invoice.class));
    }

    /** Gets an invoice by ID. */
    public Invoice get(String id) {
      id(id);
      return request(
          "GET",
          "/v1/invoices/" + RequestSigner.encodePathSegment(id),
          "",
          null,
          type(Invoice.class));
    }

    /** Lists one cursor page of invoices without filters. */
    public Page<InvoiceListItem> list() {
      return list(InvoiceListOptions.empty());
    }

    /** Lists one cursor page of invoices. */
    public Page<InvoiceListItem> list(InvoiceListOptions options) {
      JavaType pageType =
          JSON.getTypeFactory().constructParametricType(Page.class, InvoiceListItem.class);
      return request("GET", "/v1/invoices", RequestSigner.buildQuery(options), null, pageType);
    }

    /** Iterates invoice items with a strict maximum-page bound. */
    public Iterable<InvoiceListItem> iterate(InvoiceListOptions options, int maxPages) {
      InvoiceListOptions initial = options == null ? InvoiceListOptions.empty() : options;
      return cursor(
          this::list,
          initial,
          InvoiceListOptions::cursor,
          InvoiceListOptions::withCursor,
          maxPages);
    }

    /** Cancels an invoice with an audit reason. */
    public Invoice cancel(String id, String reason) {
      id(id);
      reason(reason);
      return request(
          "POST",
          "/v1/invoices/" + RequestSigner.encodePathSegment(id) + "/cancel",
          "",
          Map.of("reason", reason),
          type(Invoice.class));
    }

    /** Confirms a currency and network for a white-label payment flow. */
    public Invoice confirmPayment(String id, String currency, String network) {
      id(id);
      require(currency, "Currency");
      require(network, "Network");
      return request(
          "POST",
          "/v1/invoices/" + RequestSigner.encodePathSegment(id) + "/confirm-payment",
          "",
          Map.of("currency", currency, "network", network),
          type(Invoice.class));
    }

    /** Simulates a sandbox invoice payment stage. */
    public Invoice simulatePayment(String id, String stage) {
      id(id);
      if (!Set.of("paid", "overpaid", "underpay", "cancel", "paid_late").contains(stage))
        throw new IllegalArgumentException("Invalid stage");
      return request(
          "POST",
          "/v1/sandbox/invoices/" + RequestSigner.encodePathSegment(id) + "/simulate-payment",
          "",
          Map.of("stage", stage),
          type(Invoice.class));
    }
  }

  /** Withdrawal resource operations. */
  public final class Withdrawals {
    /** Gets effective withdrawal options and limits. Requires a Payout key. */
    public WithdrawalOptions options() {
      return request("GET", "/v1/withdrawals/options", "", null, type(WithdrawalOptions.class));
    }

    /** Statelessly estimates fees, debit, and blockers for a withdrawal. Requires a Payout key. */
    public WithdrawalEstimate estimate(EstimateWithdrawalRequest payload) {
      return request(
          "POST",
          "/v1/withdrawals/estimate",
          "",
          Objects.requireNonNull(payload),
          type(WithdrawalEstimate.class));
    }

    /** Creates a withdrawal. */
    public Withdrawal create(CreateWithdrawalRequest payload) {
      return request(
          "POST", "/v1/withdrawals", "", Objects.requireNonNull(payload), type(Withdrawal.class));
    }

    /** Gets a withdrawal by ID. */
    public Withdrawal get(String id) {
      id(id);
      return request(
          "GET",
          "/v1/withdrawals/" + RequestSigner.encodePathSegment(id),
          "",
          null,
          type(Withdrawal.class));
    }

    /** Lists one cursor page of withdrawals without filters. */
    public Page<Withdrawal> list() {
      return list(WithdrawalListOptions.empty());
    }

    /** Lists one cursor page of withdrawals. */
    public Page<Withdrawal> list(WithdrawalListOptions options) {
      JavaType pageType =
          JSON.getTypeFactory().constructParametricType(Page.class, Withdrawal.class);
      return request("GET", "/v1/withdrawals", RequestSigner.buildQuery(options), null, pageType);
    }

    /** Iterates withdrawal items with a strict maximum-page bound. */
    public Iterable<Withdrawal> iterate(WithdrawalListOptions options, int maxPages) {
      WithdrawalListOptions initial = options == null ? WithdrawalListOptions.empty() : options;
      return cursor(
          this::list,
          initial,
          WithdrawalListOptions::cursor,
          WithdrawalListOptions::withCursor,
          maxPages);
    }

    /** Cancels a withdrawal with an audit reason. */
    public Withdrawal cancel(String id, String reason) {
      id(id);
      reason(reason);
      return request(
          "POST",
          "/v1/withdrawals/" + RequestSigner.encodePathSegment(id) + "/cancel",
          "",
          Map.of("reason", reason),
          type(Withdrawal.class));
    }

    /** Simulates completion of a sandbox withdrawal. */
    public Withdrawal simulateCompletion(String id) {
      id(id);
      return request(
          "POST",
          "/v1/sandbox/withdrawals/" + RequestSigner.encodePathSegment(id) + "/simulate-completion",
          "",
          null,
          type(Withdrawal.class));
    }
  }

  /** Invoice refund resource operations. Requires a Payment key. */
  public final class Refunds {
    /** Sets a terminal sandbox refund status using the scoped Payment credential. */
    public Refund simulate(String id, String status) {
      id(id);
      if (status == null || !Set.of("completed", "failed", "cancelled").contains(status)) {
        throw new IllegalArgumentException("A terminal refund simulation status is required");
      }
      return request(
          "POST",
          "/v1/sandbox/refunds/" + RequestSigner.encodePathSegment(id) + "/simulate",
          "",
          Map.of("status", status),
          type(Refund.class));
    }

    /**
     * Creates a server-calculated refund, or returns the refund saved under the same key. Keep the
     * same invoice, mode and external order ID when replaying an uncertain outcome.
     */
    public Refund create(String invoiceId, RefundMode mode, String externalOrderId) {
      require(invoiceId, "Invoice ID");
      Objects.requireNonNull(mode, "Refund mode is required");
      require(externalOrderId, "External order ID");
      return request(
          "POST",
          "/v1/refunds",
          "",
          Map.of("invoice_id", invoiceId, "mode", mode, "external_order_id", externalOrderId),
          type(Refund.class));
    }

    /** Gets a refund by its withdrawal ID. */
    public Refund get(String id) {
      id(id);
      return request(
          "GET",
          "/v1/refunds/" + RequestSigner.encodePathSegment(id),
          "",
          null,
          type(Refund.class));
    }

    /** Lists one cursor page of refunds without filters. */
    public Page<Refund> list() {
      return list(RefundListOptions.empty());
    }

    /** Lists one cursor page of refunds. Period bounds use RFC 3339 timestamps. */
    public Page<Refund> list(RefundListOptions options) {
      JavaType pageType = JSON.getTypeFactory().constructParametricType(Page.class, Refund.class);
      return request("GET", "/v1/refunds", RequestSigner.buildQuery(options), null, pageType);
    }

    /** Iterates refunds with a strict maximum-page bound. */
    public Iterable<Refund> iterate(RefundListOptions options, int maxPages) {
      RefundListOptions initial = options == null ? RefundListOptions.empty() : options;
      return cursor(
          this::list, initial, RefundListOptions::cursor, RefundListOptions::withCursor, maxPages);
    }
  }

  /** Payment channel resource operations. */
  public final class PaymentChannels {
    /**
     * Creates a payment channel, or returns the one that already exists.
     *
     * <p>The project and external id together are the idempotency key: a repeat answers 200 with
     * the existing channel instead of 201 with a duplicate. Both are a channel, so a caller never
     * inspects the status code.
     */
    public PaymentChannel create(CreatePaymentChannelRequest payload) {
      return request(
          "POST",
          "/v1/payment-channels",
          "",
          Objects.requireNonNull(payload),
          type(PaymentChannel.class));
    }

    /** Gets a payment channel by ID. */
    public PaymentChannel get(String id) {
      id(id);
      return request(
          "GET",
          "/v1/payment-channels/" + RequestSigner.encodePathSegment(id),
          "",
          null,
          type(PaymentChannel.class));
    }

    /** Lists one cursor page of payment channels without filters. */
    public Page<PaymentChannel> list() {
      return list(PaymentChannelListOptions.empty());
    }

    /** Lists one cursor page of payment channels. */
    public Page<PaymentChannel> list(PaymentChannelListOptions options) {
      JavaType pageType =
          JSON.getTypeFactory().constructParametricType(Page.class, PaymentChannel.class);
      return request(
          "GET", "/v1/payment-channels", RequestSigner.buildQuery(options), null, pageType);
    }

    /**
     * Iterates payment channels with a strict maximum-page bound.
     *
     * <p>This list is an ordinary keyset page whose cursor is null on the last page, so the
     * iteration terminates. The deposit feed is not like this and has no iterator.
     */
    public Iterable<PaymentChannel> iterate(PaymentChannelListOptions options, int maxPages) {
      PaymentChannelListOptions initial =
          options == null ? PaymentChannelListOptions.empty() : options;
      return cursor(
          this::list,
          initial,
          PaymentChannelListOptions::cursor,
          PaymentChannelListOptions::withCursor,
          maxPages);
    }

    /** Stops a channel accepting payments and returns the updated channel. */
    public PaymentChannel block(String id) {
      id(id);
      return request(
          "POST",
          "/v1/payment-channels/" + RequestSigner.encodePathSegment(id) + "/block",
          "",
          null,
          type(PaymentChannel.class));
    }

    /** Lets a channel accept payments again and returns the updated channel. */
    public PaymentChannel unblock(String id) {
      id(id);
      return request(
          "POST",
          "/v1/payment-channels/" + RequestSigner.encodePathSegment(id) + "/unblock",
          "",
          null,
          type(PaymentChannel.class));
    }

    /** Simulates a sandbox deposit into a payment channel. Sandbox credentials only. */
    public PaymentChannelDeposit simulateDeposit(String id, SimulateDepositRequest payload) {
      id(id);
      return request(
          "POST",
          "/v1/sandbox/payment-channels/"
              + RequestSigner.encodePathSegment(id)
              + "/simulate-deposit",
          "",
          Objects.requireNonNull(payload),
          type(PaymentChannelDeposit.class));
    }
  }

  /** Payment channel deposit resource operations. */
  public final class PaymentChannelDeposits {
    /** Gets a payment channel deposit by ID. */
    public PaymentChannelDeposit get(String id) {
      id(id);
      return request(
          "GET",
          "/v1/payment-channel-deposits/" + RequestSigner.encodePathSegment(id),
          "",
          null,
          type(PaymentChannelDeposit.class));
    }

    /** Reads one page of the confirmed-deposit feed without filters. */
    public PaymentChannelDepositFeedPage read() {
      return read(PaymentChannelDepositFeedOptions.empty());
    }

    /**
     * Reads ONE page of the confirmed-deposit feed.
     *
     * <p>Called read rather than list, and deliberately without an iterator: the feed has no end,
     * and a helper that looped until the cursor emptied would either never stop or, worse, stop on
     * the first quiet page and leave a merchant's reconciliation silently behind. Store {@link
     * PaymentChannelDepositFeedPage#nextCursor()} after every poll and resume from it.
     */
    public PaymentChannelDepositFeedPage read(PaymentChannelDepositFeedOptions options) {
      return request(
          "GET",
          "/v1/payment-channel-deposits",
          RequestSigner.buildQuery(options),
          null,
          type(PaymentChannelDepositFeedPage.class));
    }
  }

  /** Public catalog resource operations. Anonymous — does not send HMAC headers. */
  public final class CatalogResource {
    /** Gets the public asset and network catalog without HMAC authentication headers. */
    public Catalog get() {
      return request("GET", "/v1/catalog", "", null, type(Catalog.class), false);
    }
  }

  /** Exchange rate resource operations. Accepts either Payment or Payout keys. */
  public final class RatesResource {
    /** Gets current exchange rates using server defaults. */
    public Rates get() {
      return get(RatesOptions.empty());
    }

    /** Gets current exchange rates filtered by optional repeatable currencies and fiats. */
    public Rates get(RatesOptions options) {
      String query = RequestSigner.buildQuery(options);
      return request("GET", "/v1/rates", query, null, type(Rates.class));
    }
  }

  /** Project discovery resource operations. Requires a Payment key. */
  public final class ProjectsResource {
    /** Gets configured payment methods and checkout bounds for a project. */
    public ProjectPaymentMethods paymentMethods(String projectId) {
      id(projectId);
      return request(
          "GET",
          "/v1/projects/" + RequestSigner.encodePathSegment(projectId) + "/payment-methods",
          "",
          null,
          type(ProjectPaymentMethods.class));
    }
  }

  /** Balance resource operations. */
  public final class Balances {
    /** Gets available balances grouped by currency. Requires a Payout key. */
    public List<Balance> get() {
      JavaType listType = JSON.getTypeFactory().constructCollectionType(List.class, Balance.class);
      return request("GET", "/v1/balances", "", null, listType);
    }
  }

  /** System resource operations. Anonymous — does not send HMAC headers. */
  public final class SystemResource {
    /** Gets server time anonymously without HMAC authentication headers. */
    public ServerTime time() {
      return request("GET", "/v1/time", "", null, type(ServerTime.class), false);
    }
  }

  private static JavaType type(Class<?> value) {
    return JSON.getTypeFactory().constructType(value);
  }

  private static void id(String value) {
    require(value, "Resource ID");
    String trimmed = value.strip();
    if (trimmed.equals(".") || trimmed.equals(".."))
      throw new IllegalArgumentException("Resource ID must not be a dot path segment");
  }

  private static void reason(String value) {
    if (value == null || value.isBlank() || value.length() > 500)
      throw new IllegalArgumentException("Cancellation reason must contain 1 to 500 characters");
  }

  private static void require(String value, String name) {
    if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
  }

  private static String validateBaseUrl(String baseUrl) {
    require(baseUrl, "Base URL");
    for (int i = 0; i < baseUrl.length(); i++) {
      char ch = baseUrl.charAt(i);
      if (ch <= 0x20
          || ch == 0x7F
          || ch == '%'
          || ch == '?'
          || ch == '#'
          || ch == '@'
          || ch == '\\') {
        throw new IllegalArgumentException(
            "Base URL must contain only scheme and authority without userinfo, query, fragment, or"
                + " percent-encoding");
      }
    }
    URI parsedBase = URI.create(baseUrl);
    String rawAuthority = parsedBase.getRawAuthority();
    String rawPath = parsedBase.getRawPath();
    if (!parsedBase.isAbsolute()
        || parsedBase.isOpaque()
        || rawAuthority == null
        || rawAuthority.isEmpty()
        || rawAuthority.endsWith(":")
        || rawAuthority.indexOf('%') >= 0
        || rawAuthority.indexOf('@') >= 0
        || parsedBase.getRawUserInfo() != null
        || parsedBase.getHost() == null
        || parsedBase.getHost().isEmpty()
        || parsedBase.getRawQuery() != null
        || parsedBase.getRawFragment() != null
        || rawPath == null
        || !(rawPath.isEmpty() || rawPath.equals("/"))) {
      throw new IllegalArgumentException("Base URL must be an absolute origin without a path");
    }
    if (parsedBase.getPort() == 0 || parsedBase.getPort() > 65535) {
      throw new IllegalArgumentException("Base URL port must be between 1 and 65535");
    }
    String scheme =
        parsedBase.getScheme() == null ? "" : parsedBase.getScheme().toLowerCase(Locale.ROOT);
    String host = parsedBase.getHost().toLowerCase(Locale.ROOT);
    boolean loopback = host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]");
    // The API secret signs every request, so this scheme decides whether that credential is
    // readable in transit. HTTPS in production; plain HTTP only against a loopback host, which is
    // what a local integration test points at. Mirrors the Rust SDK's validate_base_url.
    if (!scheme.equals("https") && !(scheme.equals("http") && loopback)) {
      throw new IllegalArgumentException(
          "Base URL must use HTTPS (HTTP is allowed only for loopback tests)");
    }
    return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
  }

  private interface PageFetcher<T, O> {
    Page<T> fetch(O options);
  }

  private interface CursorReader<O> {
    String read(O options);
  }

  private interface CursorWriter<O> {
    O write(O options, String cursor);
  }

  private static <T, O> Iterable<T> cursor(
      PageFetcher<T, O> fetch,
      O initial,
      CursorReader<O> readCursor,
      CursorWriter<O> writeCursor,
      int maxPages) {
    if (maxPages < 1) throw new IllegalArgumentException("maxPages must be positive");
    return () ->
        new Iterator<>() {
          private O options = initial;
          private Iterator<T> items = Collections.emptyIterator();
          private final Set<String> seen = new HashSet<>();
          private int pages;
          private boolean done;

          {
            String initialCursor = readCursor.read(initial);
            if (initialCursor != null && !initialCursor.isEmpty()) {
              seen.add(initialCursor);
            }
          }

          @Override
          public boolean hasNext() {
            while (!items.hasNext() && !done && pages < maxPages) {
              Page<T> page = fetch.fetch(options);
              pages++;
              items = page.items().iterator();
              String next = page.nextCursor();
              if (next == null || next.isEmpty()) {
                done = true;
              } else {
                if (!seen.add(next))
                  throw new PaymosException("Paymos API returned a repeated pagination cursor");
                options = writeCursor.write(options, next);
              }
            }
            return items.hasNext();
          }

          @Override
          public T next() {
            if (!hasNext()) throw new NoSuchElementException();
            return items.next();
          }
        };
  }
}
