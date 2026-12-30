package io.paymos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

final class DiscoveryAndPayoutControlsTest {
  private static final ObjectMapper JSON = new ObjectMapper();

  private static JsonNode vectors() throws Exception {
    return JSON.readTree(Files.readString(Path.of("conformance/contract.json"))).path("vectors");
  }

  @Test
  void catalogGetIsAnonymousAndSupportsForwardCompatibleValues() throws Exception {
    JsonNode catalogVector = vectors().path("catalog").path("get").path("response");
    String futureCatalog =
        """
        {
          "min_invoice_usd": "1.00",
          "max_invoice_usd": "1000000.00",
          "fiat_currencies": ["USD", "EUR"],
          "items": [
            {
              "currency": "NATIVE",
              "network": "FUTURE_L3",
              "chain_id": 999999,
              "token_decimals": 18,
              "withdrawal_amount_precision": 18,
              "contract_address": null,
              "deposit_status": "maintenance_v2",
              "withdrawal_status": "deprecated_v2",
              "min_deposit": null,
              "min_withdrawal": null
            }
          ]
        }
        """;
    Recorder recorder =
        new Recorder(
            new Stub(200, JSON.writeValueAsString(catalogVector), false),
            new Stub(200, futureCatalog, false));
    PaymosClient client = client(recorder);

    Catalog catalog = client.catalog.get();
    assertEquals("GET /v1/catalog", recorder.targets.get(0));
    assertEquals("1.00", catalog.minInvoiceUsd());
    assertEquals("1000000.00", catalog.maxInvoiceUsd());
    assertEquals(List.of("USD", "EUR"), catalog.fiatCurrencies());
    assertEquals(1, catalog.items().size());
    CatalogItem item = catalog.items().get(0);
    assertEquals("USDT", item.currency());
    assertEquals("TRC20", item.network());
    assertEquals(728126428L, item.chainId());
    assertEquals(6, item.tokenDecimals());
    assertEquals(6, item.withdrawalAmountPrecision());
    assertEquals("TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t", item.contractAddress());
    assertEquals("available", item.depositStatus());
    assertEquals("available", item.withdrawalStatus());
    assertEquals("1", item.minDeposit());
    assertEquals("1", item.minWithdrawal());

    Catalog future = client.catalog.get();
    CatalogItem futureItem = future.items().get(0);
    assertEquals("FUTURE_L3", futureItem.network());
    assertEquals("maintenance_v2", futureItem.depositStatus());
    assertEquals("deprecated_v2", futureItem.withdrawalStatus());
    assertNull(futureItem.contractAddress());
    assertNull(futureItem.minDeposit());
    assertNull(futureItem.minWithdrawal());
    recorder.assertDrained();
  }

  @Test
  void ratesGetSignsSortedRepeatableQueryFilters() throws Exception {
    String ratesJson =
        JSON.writeValueAsString(vectors().path("rates").path("get").path("response"));
    Recorder recorder =
        new Recorder(new Stub(200, ratesJson, true), new Stub(200, ratesJson, true));
    PaymosClient client = client(recorder);

    Rates defaults = client.rates.get();
    assertEquals("GET /v1/rates", recorder.targets.get(0));
    assertEquals(1, defaults.items().size());
    assertEquals("USDT", defaults.items().get(0).currency());
    assertEquals("USD", defaults.items().get(0).fiat());
    assertEquals("1", defaults.items().get(0).rate());
    assertEquals(1766700000L, defaults.items().get(0).asOf());

    Rates filtered =
        client.rates.get(
            RatesOptions.builder()
                .currency(List.of("USDT", "USDC"))
                .fiat(List.of("USD", "EUR"))
                .build());
    assertEquals(
        "GET /v1/rates?currency=USDC&currency=USDT&fiat=EUR&fiat=USD", recorder.targets.get(1));
    assertEquals("1", filtered.items().get(0).rate());
    recorder.assertDrained();
  }

  @Test
  void projectPaymentMethodsEncodesProjectIdAndDecodesContract() throws Exception {
    String contractJson =
        JSON.writeValueAsString(
            vectors().path("projects").path("payment_methods").path("response"));
    String futureJson =
        """
        {
          "project_id": "prj/1 a",
          "is_test": true,
          "min_invoice_usd": "2.00",
          "max_invoice_usd": "5000.00",
          "max_deposit_usd": null,
          "customer_fee_percent": 50,
          "payment_window_seconds": 3600,
          "fiat_currencies": ["USD"],
          "items": [
            {
              "currency": "TON",
              "network": "FUTURE_TON_V2",
              "chain_id": -239,
              "token_decimals": 9,
              "contract_address": null,
              "status": "scheduled_pause",
              "min_deposit": null
            }
          ]
        }
        """;
    Recorder recorder =
        new Recorder(new Stub(200, contractJson, true), new Stub(200, futureJson, true));
    PaymosClient client = client(recorder);

    ProjectPaymentMethods methods = client.projects.paymentMethods("prj_1");
    assertEquals("GET /v1/projects/prj_1/payment-methods", recorder.targets.get(0));
    assertEquals("prj_1", methods.projectId());
    assertFalse(methods.isTest());
    assertEquals("1.00", methods.minInvoiceUsd());
    assertEquals("1000000.00", methods.maxInvoiceUsd());
    assertEquals("50000.00", methods.maxDepositUsd());
    assertEquals(0, methods.customerFeePercent());
    assertEquals(1800, methods.paymentWindowSeconds());
    assertEquals(List.of("USD", "EUR"), methods.fiatCurrencies());
    assertEquals("USDT", methods.items().get(0).currency());
    assertEquals("TRC20", methods.items().get(0).network());
    assertEquals(728126428L, methods.items().get(0).chainId());
    assertEquals(6, methods.items().get(0).tokenDecimals());
    assertEquals("TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t", methods.items().get(0).contractAddress());
    assertEquals("available", methods.items().get(0).status());
    assertEquals("1", methods.items().get(0).minDeposit());

    ProjectPaymentMethods encoded = client.projects.paymentMethods("prj/1 a");
    assertEquals("GET /v1/projects/prj%2F1%20a/payment-methods", recorder.targets.get(1));
    assertTrue(encoded.isTest());
    assertNull(encoded.maxDepositUsd());
    assertEquals(50, encoded.customerFeePercent());
    assertEquals(3600, encoded.paymentWindowSeconds());
    assertEquals("FUTURE_TON_V2", encoded.items().get(0).network());
    assertEquals("scheduled_pause", encoded.items().get(0).status());
    assertNull(encoded.items().get(0).contractAddress());
    assertNull(encoded.items().get(0).minDeposit());

    assertThrows(IllegalArgumentException.class, () -> client.projects.paymentMethods(" "));
    recorder.assertDrained();
  }

  @Test
  void withdrawalOptionsDecodesAvailablePausedAndLimits() throws Exception {
    String contractJson =
        JSON.writeValueAsString(vectors().path("withdrawals").path("options").path("response"));
    String pausedJson =
        """
        {
          "is_test": true,
          "items": [
            {
              "currency": "USDT",
              "network": "FUTURE_CHAIN",
              "chain_id": 777777,
              "token_decimals": 18,
              "withdrawal_amount_precision": 6,
              "status": "paused_v2"
            }
          ],
          "limits": {
            "max_amount_usd": null,
            "max_active": null,
            "free_slots": null,
            "whitelist_required": true
          }
        }
        """;
    Recorder recorder =
        new Recorder(new Stub(200, contractJson, true), new Stub(200, pausedJson, true));
    PaymosClient client = client(recorder);

    WithdrawalOptions options = client.withdrawals.options();
    assertEquals("GET /v1/withdrawals/options", recorder.targets.get(0));
    assertFalse(options.isTest());
    WithdrawalOptionItem item = options.items().get(0);
    assertEquals("USDT", item.currency());
    assertEquals("TRC20", item.network());
    assertEquals(728126428L, item.chainId());
    assertEquals(6, item.tokenDecimals());
    assertEquals(6, item.withdrawalAmountPrecision());
    assertEquals("available", item.status());
    assertEquals("1", item.minAmount());
    assertEquals("0.85", item.fee());
    assertEquals("1.7", item.coldDestinationFee());
    assertEquals("50000.00", options.limits().maxAmountUsd());
    assertEquals(20, options.limits().maxActive());
    assertEquals(19, options.limits().freeSlots());
    assertFalse(options.limits().whitelistRequired());

    WithdrawalOptions paused = client.withdrawals.options();
    assertTrue(paused.isTest());
    assertEquals("FUTURE_CHAIN", paused.items().get(0).network());
    assertEquals("paused_v2", paused.items().get(0).status());
    assertNull(paused.items().get(0).minAmount());
    assertNull(paused.items().get(0).fee());
    assertNull(paused.items().get(0).coldDestinationFee());
    assertNull(paused.limits().maxAmountUsd());
    assertNull(paused.limits().maxActive());
    assertNull(paused.limits().freeSlots());
    assertTrue(paused.limits().whitelistRequired());
    recorder.assertDrained();
  }

  @Test
  void withdrawalEstimateSerializesOptionalFieldsAndDecodesBlockers() throws Exception {
    JsonNode estimateVector = vectors().path("withdrawals").path("estimate");
    String blockedJson =
        """
        {
          "currency": "USDT",
          "network": "FUTURE_NET",
          "token_decimals": 18,
          "withdrawal_amount_precision": 6,
          "min_amount": "0.000001",
          "fee": "0.5",
          "cold_destination_fee": null,
          "destination_state": "future_probe_state",
          "priced_blind": true,
          "binding": false,
          "estimated_at": 1766700001,
          "amount": null,
          "recipient_amount": null,
          "total_debit": null,
          "available_balance": "10.000001",
          "sufficient_balance": null,
          "blockers": ["whitelist_required", "future_policy_blocker"]
        }
        """;
    Recorder recorder =
        new Recorder(
            new Stub(200, JSON.writeValueAsString(estimateVector.path("response")), true),
            new Stub(200, blockedJson, true));
    PaymosClient client = client(recorder);

    WithdrawalEstimate full =
        client.withdrawals.estimate(
            EstimateWithdrawalRequest.builder()
                .currency("USDT")
                .network("TRC20")
                .destinationAddress("TF5sU8ARfUXFwxrdHoQbnU8iEtmkuG8Mpk")
                .amount("10")
                .build());
    assertEquals("POST /v1/withdrawals/estimate", recorder.targets.get(0));
    assertEquals(estimateVector.path("body"), JSON.readTree(recorder.bodies.get(0)));
    assertEquals("USDT", full.currency());
    assertEquals("TRC20", full.network());
    assertEquals(6, full.tokenDecimals());
    assertEquals(6, full.withdrawalAmountPrecision());
    assertEquals("1", full.minAmount());
    assertEquals("1.7", full.fee());
    assertEquals("1.7", full.coldDestinationFee());
    assertEquals("cold", full.destinationState());
    assertFalse(full.pricedBlind());
    assertFalse(full.binding());
    assertEquals(1766700000L, full.estimatedAt());
    assertEquals("10", full.amount());
    assertEquals("10", full.recipientAmount());
    assertEquals("11.7", full.totalDebit());
    assertEquals("240.5", full.availableBalance());
    assertEquals(Boolean.TRUE, full.sufficientBalance());
    assertEquals(List.of(), full.blockers());

    WithdrawalEstimate minimal =
        client.withdrawals.estimate(new EstimateWithdrawalRequest("USDT", "FUTURE_NET"));
    JsonNode minimalWire = JSON.readTree(recorder.bodies.get(1));
    assertEquals(2, minimalWire.size());
    assertFalse(minimalWire.has("destination_address"));
    assertFalse(minimalWire.has("amount"));
    assertEquals("future_probe_state", minimal.destinationState());
    assertTrue(minimal.pricedBlind());
    assertNull(minimal.amount());
    assertNull(minimal.recipientAmount());
    assertNull(minimal.totalDebit());
    assertNull(minimal.sufficientBalance());
    assertEquals(List.of("whitelist_required", "future_policy_blocker"), minimal.blockers());

    assertThrows(IllegalArgumentException.class, () -> new EstimateWithdrawalRequest(" ", "TRC20"));
    recorder.assertDrained();
  }

  @Test
  void createWithdrawalSerializesOptionalMaxFeeAndPreservesLegacyConstructor() throws Exception {
    JsonNode controlsBody = vectors().path("withdrawals").path("create_controls").path("body");
    String withdrawalJson =
        """
        {
          "withdrawal_id": "wdr_1",
          "external_order_id": "payout-order-1",
          "status": "created",
          "is_final": false,
          "is_test": true,
          "amount": "10",
          "fee": "0.85",
          "currency": "USDT",
          "network": "TRC20",
          "destination_address": "TLa2f6VPqDgRE67v1736s7bJ8Ray5wYjU7",
          "created_at": 1700000000
        }
        """;
    Recorder recorder =
        new Recorder(new Stub(201, withdrawalJson, true), new Stub(201, withdrawalJson, true));
    PaymosClient client = client(recorder);

    client.withdrawals.create(
        new CreateWithdrawalRequest(
            "TLa2f6VPqDgRE67v1736s7bJ8Ray5wYjU7", "TRC20", "USDT", "10", "payout-order-1", "1.00"));
    assertEquals(controlsBody, JSON.readTree(recorder.bodies.get(0)));

    CreateWithdrawalRequest legacy =
        new CreateWithdrawalRequest(
            "TLa2f6VPqDgRE67v1736s7bJ8Ray5wYjU7", "TRC20", "USDT", "10", "payout-order-2");
    assertNull(legacy.maxFee());
    client.withdrawals.create(legacy);
    assertFalse(JSON.readTree(recorder.bodies.get(1)).has("max_fee"));

    ObjectMapper snakeCaseOnly =
        new ObjectMapper().setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
    assertFalse(snakeCaseOnly.readTree(snakeCaseOnly.writeValueAsString(legacy)).has("max_fee"));

    assertThrows(
        IllegalArgumentException.class,
        () -> new CreateWithdrawalRequest("TLa", "TRC20", "USDT", "10", "ord_1", " "));
    recorder.assertDrained();
  }

  @Test
  void withdrawalListDecodesOptionalTxHashAndExplorerUrl() throws Exception {
    String listJson =
        """
        {
          "items": [
            {
              "withdrawal_id": "wdr_done",
              "external_order_id": "ord_1",
              "status": "completed",
              "is_final": true,
              "is_test": false,
              "amount": "10.00",
              "fee": "0.85",
              "currency": "USDT",
              "network": "TRC20",
              "destination_address": "TLa2f6VPqDgRE67v1736s7bJ8Ray5wYjU7",
              "tx_hash": "0xabc123",
              "explorer_url": "https://tronscan.org/#/transaction/0xabc123",
              "created_at": 1700000000,
              "completed_at": 1700000050
            },
            {
              "withdrawal_id": "wdr_pending",
              "external_order_id": "ord_2",
              "status": "created",
              "is_final": false,
              "is_test": false,
              "amount": "20.00",
              "currency": "USDT",
              "network": "BEP20",
              "destination_address": "0x1234",
              "created_at": 1700000010
            }
          ],
          "next_cursor": null
        }
        """;
    Recorder recorder = new Recorder(new Stub(200, listJson, true));
    Page<Withdrawal> page = client(recorder).withdrawals.list();

    assertEquals(2, page.items().size());
    assertEquals("0xabc123", page.items().get(0).txHash());
    assertEquals("https://tronscan.org/#/transaction/0xabc123", page.items().get(0).explorerUrl());
    assertNull(page.items().get(1).txHash());
    assertNull(page.items().get(1).explorerUrl());
    recorder.assertDrained();
  }

  @Test
  void problemDetailsExtensionsDecodeAndRemainSerializable() throws Exception {
    JsonNode problems = vectors().path("problem_details");
    String feeExceeded = JSON.writeValueAsString(problems.path("withdrawal_fee_exceeded"));
    String conflict = JSON.writeValueAsString(problems.path("withdrawal_idempotency_conflict"));
    String malformed =
        "{\"type\":\"about:blank\",\"title\":\"Conflict\",\"status\":400,\"detail\":\"mismatch\",\"code\":\"x\",\"actual_fee\":\"1.7\"}";
    Recorder recorder =
        new Recorder(
            new Stub(409, feeExceeded, true),
            new Stub(409, conflict, true),
            new Stub(409, malformed, true));
    PaymosClient client = client(recorder);

    PaymosApiException feeError =
        assertThrows(
            PaymosApiException.class,
            () ->
                client.withdrawals.create(
                    new CreateWithdrawalRequest("TLa", "TRC20", "USDT", "10", "ord_1", "1.0")));
    assertEquals(409, feeError.statusCode());
    assertEquals("conflict", feeError.kind());
    assertEquals("withdrawal_fee_exceeded", feeError.code());
    assertEquals("1.7", feeError.actualFee());
    assertEquals("1.0", feeError.maxFee());
    assertNull(feeError.existingWithdrawalId());
    assertEquals(List.of(), feeError.conflictingFields());

    PaymosApiException conflictError =
        assertThrows(
            PaymosApiException.class,
            () ->
                client.withdrawals.create(
                    new CreateWithdrawalRequest("TLa", "TRC20", "USDT", "10", "ord_1")));
    assertEquals(409, conflictError.statusCode());
    assertEquals("conflict", conflictError.kind());
    assertEquals("withdrawal_idempotency_conflict", conflictError.code());
    assertEquals("wdr_74BPZFhr9qy9Uz2fbRkdJX", conflictError.existingWithdrawalId());
    assertEquals(List.of("amount", "network"), conflictError.conflictingFields());
    assertNull(conflictError.actualFee());
    assertNull(conflictError.maxFee());

    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
      output.writeObject(conflictError);
    }
    PaymosApiException restored;
    try (ObjectInputStream input =
        new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      restored = (PaymosApiException) input.readObject();
    }
    assertEquals("wdr_74BPZFhr9qy9Uz2fbRkdJX", restored.existingWithdrawalId());
    assertEquals(List.of("amount", "network"), restored.conflictingFields());

    PaymosApiException malformedError =
        assertThrows(PaymosApiException.class, () -> client.withdrawals.options());
    assertEquals("", malformedError.code());
    assertNull(malformedError.actualFee());
    assertNull(malformedError.maxFee());
    assertNull(malformedError.existingWithdrawalId());
    assertEquals(List.of(), malformedError.conflictingFields());
    recorder.assertDrained();
  }

  @Test
  void baseUrlEnforcesCanonicalOriginValidation() {
    List<String> validUrls =
        List.of(
            "https://api.paymos.io",
            "https://api.paymos.io/",
            "https://sandbox.paymos.io:8443/",
            "http://localhost:8080",
            "http://localhost:8080/",
            "http://127.0.0.1:8080",
            "http://127.0.0.1:8080/",
            "http://[::1]:8080",
            "http://[::1]:8080/");
    for (String validUrl : validUrls) {
      PaymosClient client = new PaymosClient("pk_test_key", "sk_test_secret", validUrl);
      assertTrue(client.catalog != null);
    }

    List<String> invalidUrls =
        List.of(
            "",
            "   ",
            "http://api.paymos.io",
            "http://example.com:8080",
            "ftp://api.paymos.io",
            "https://",
            "https://:443",
            "https://api.paymos.io:",
            "https:api.paymos.io",
            "https://api.paymos.io/v1",
            "https://api.paymos.io/proxy",
            "https://api.paymos.io//",
            "https://api.paymos.io///",
            "http://127.0.0.1:8080/v1",
            "http://127.0.0.1:8080///",
            "https://api.paymos.io/.",
            "https://api.paymos.io/a/..",
            "https://api.paymos.io?foo=bar",
            "https://api.paymos.io/?foo=bar",
            "https://api.paymos.io?",
            "https://api.paymos.io#frag",
            "https://api.paymos.io/#frag",
            "https://api.paymos.io#",
            "https://user:pass@api.paymos.io",
            "https://user@api.paymos.io",
            "https://:pass@api.paymos.io",
            "https://@api.paymos.io",
            "http://user:pass@127.0.0.1:8080",
            "https://%6c%6f%63%61%6c%68%6f%73%74",
            "http://%6c%6f%63%61%6c%68%6f%73%74:8080",
            "https://api.paymos.io%2e",
            "http://[::1%25eth0]:8080",
            "https://api.paymos.io\\v1",
            "https://api.paymos.io\r\n");
    for (String badUrl : invalidUrls) {
      assertThrows(
          IllegalArgumentException.class,
          () -> new PaymosClient("pk_test_key", "sk_test_secret", badUrl),
          "Expected rejection for baseUrl: " + badUrl);
    }
  }

  private static PaymosClient client(Recorder recorder) {
    return new PaymosClient(
        "pk_test_key",
        "sk_test_secret",
        "https://api.paymos.io",
        recorder,
        Clock.fixed(Instant.ofEpochSecond(1700000000), ZoneOffset.UTC),
        0,
        Duration.ZERO,
        Duration.ofSeconds(30));
  }

  private record Stub(int status, String body, boolean expectAuthenticated) {}

  private static final class Recorder implements PaymosClient.Transport {
    private final Deque<Stub> stubs;
    final List<String> targets = new ArrayList<>();
    final List<String> bodies = new ArrayList<>();

    Recorder(Stub... stubs) {
      this.stubs = new ArrayDeque<>(List.of(stubs));
    }

    @Override
    public PaymosClient.Response send(
        String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout)
        throws Exception {
      String rawPath = uri.getRawPath();
      String rawQuery = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
      String textBody = new String(body, StandardCharsets.UTF_8);
      targets.add(method + " " + rawPath + rawQuery);
      bodies.add(textBody);
      assertEquals("paymos-java/" + SdkVersion.VALUE, headers.get("User-Agent"));
      Stub stub = stubs.removeFirst();
      if (stub.expectAuthenticated()) {
        String timestamp = headers.get("X-Request-Timestamp");
        assertEquals("1700000000", timestamp);
        String bodyHash =
            body.length == 0
                ? ""
                : HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        String canonical =
            timestamp + "\n" + method + "\n" + rawPath + "\n" + rawQuery + "\n" + bodyHash;
        Mac mac = Mac.getInstance("HmacSHA256");
        byte[] secretBytes = "sk_test_secret".getBytes(StandardCharsets.UTF_8);
        mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
        byte[] signed = mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getEncoder().encodeToString(signed);
        assertEquals("HMAC-SHA256 pk_test_key:" + signature, headers.get("Authorization"));
      } else {
        assertFalse(headers.containsKey("Authorization"));
        assertFalse(headers.containsKey("X-Request-Timestamp"));
      }
      return new PaymosClient.Response(stub.status(), stub.body(), Map.of());
    }

    void assertDrained() {
      assertTrue(stubs.isEmpty(), "Unused stubbed responses remain");
    }
  }
}
