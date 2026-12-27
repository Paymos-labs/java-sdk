# Paymos Java SDK

**English** | [简体中文](README.zh-CN.md) | [Русский](README.ru.md) | [Español](README.es.md) | [Deutsch](README.de.md) | [Türkçe](README.tr.md)

Official Java 17+ client for the Paymos Merchant API. It provides the complete
resource surface — invoices, refunds, withdrawals, balances and static per-customer wallets
with their confirmed-deposit feed — HMAC signing, bounded cursor iteration, structured errors,
safe retries, and raw-body webhook verification.

[![Watch: Paymos API Quickstart in 10 Minutes — Sandbox to Signed Webhooks](https://i.ytimg.com/vi/aHQfHszuRBo/maxresdefault.jpg)](https://www.youtube.com/watch?v=aHQfHszuRBo)

> **Video walkthrough (1:22, subtitles in 6 languages):** [Watch on YouTube](https://www.youtube.com/watch?v=aHQfHszuRBo)

```xml
<dependency>
  <groupId>io.paymos</groupId>
  <artifactId>paymos-java</artifactId>
  <version>${paymos.version}</version>
</dependency>
```

Set `paymos.version` to the newest release on
[Maven Central](https://central.sonatype.com/artifact/io.paymos/paymos-java) — this
page does not pin one, because it would be a release behind the day after it shipped.

```java
import io.paymos.*;
import java.util.List;

PaymosClient paymos = new PaymosClient(
    System.getenv("PAYMOS_API_KEY"),
    System.getenv("PAYMOS_API_SECRET"));

// Compatible amount-only call (products omitted / null; 7-arg constructor unchanged)
Invoice invoice = paymos.invoices.create(
    CreateInvoiceRequest.builder()
        .projectId("prj_...")
        .amount("10.00")
        .currency("USD")
        .externalOrderId("order_123")
        .build());
```

### Product line items (`products[]`)

Pass an optional `products` list (`1..50` `Invoice.InvoiceProduct` items) via `CreateInvoiceRequest.builder().products(...)` to show line items on checkout, or omit `products` for a compatible `amount-only` invoice. Each `Invoice.InvoiceProduct` requires `title` (<= 200 Unicode scalar values), positive int32 `quantity`, and decimal string `unitAmount` (in the invoice currency); `description` (plain text, <= 2000 scalars) is optional and nullable and is omitted on the wire when `null`. Use the 4-argument constructor `new Invoice.InvoiceProduct(title, description, quantity, unitAmount)` with a description, or the 3-argument constructor `new Invoice.InvoiceProduct(title, quantity, unitAmount)` for minimal items.

```java
// 1-item invoice with optional description
Invoice singleInvoice = paymos.invoices.create(
    CreateInvoiceRequest.builder()
        .projectId("prj_...")
        .amount("47.00")
        .currency("USD")
        .externalOrderId("order_product_single")
        .products(List.of(
            new Invoice.InvoiceProduct(
                "Studio Pro",
                "One-month access",
                2,
                "24.50")))
        .build());

// Multi-item cart including a minimal 3-field item (no description)
Invoice cartInvoice = paymos.invoices.create(
    CreateInvoiceRequest.builder()
        .projectId("prj_...")
        .amount("59.00")
        .currency("USD")
        .externalOrderId("order_product_multi")
        .products(List.of(
            new Invoice.InvoiceProduct(
                "Studio Pro",
                "One-month access",
                2,
                "24.50"),
            new Invoice.InvoiceProduct("Priority Support", 1, "12.00")))
        .build());

List<Invoice.InvoiceProduct> orderProducts = cartInvoice.order().products();
if (orderProducts != null) {
  for (Invoice.InvoiceProduct item : orderProducts) {
    System.out.println(item.title() + " x" + item.quantity() + " @ " + item.unitAmount());
  }
}
```

- **Authoritative `amount`:** `amount` is the exact order total and is never recomputed from `sum(quantity * unitAmount)`.
- **First-success replay:** the first successful `create` freezes `order().products()` on the invoice. Replaying the same `externalOrderId` with unchanged `(amount, currency, network)` returns HTTP 200 with the original `Invoice` and `order().products()`, even if `products` changed; changing `(amount, currency, network)` throws `PaymosApiException` with status `409` (`invoice_idempotency_conflict`). Legacy and `amount-only` invoices return `order().products() == null`.
- **Webhooks:** signed invoice webhooks omit `products`.

`iterate` provides bounded lazy cursor traversal. API failures throw
`PaymosApiException`, retaining the response status, body, problem JSON, stable
error code, field, error kind, and numeric `Retry-After`.

### Discovery and exchange rates

```java
// Public asset and network catalog — GET /v1/catalog (no API key or HMAC headers)
Catalog catalog = paymos.catalog.get();

// Exchange rates — GET /v1/rates (Payment pk_ or Payout rk_ key)
Rates rates = paymos.rates.get(
    RatesOptions.builder()
        .currency(List.of("USDT", "USDC"))
        .fiat(List.of("USD", "EUR"))
        .build());

// Project payment methods and paymentWindowSeconds — GET /v1/projects/{project_id}/payment-methods (pk_ key)
ProjectPaymentMethods methods = paymos.projects.paymentMethods("prj_...");
System.out.println(methods.paymentWindowSeconds() + "s, " + methods.items().size() + " methods");
```

### Withdrawals, fee estimates, and idempotency

Use a Payout key (`rk_test_...` or `rk_live_...`) to inspect available networks, minimums, fees, and warm/cold destination estimates before creating a withdrawal:

```java
WithdrawalOptions options = paymos.withdrawals.options();
WithdrawalEstimate estimate = paymos.withdrawals.estimate(
    EstimateWithdrawalRequest.builder()
        .currency("USDT")
        .network("TRC20")
        .destinationAddress("TLa2f6VPqDgRE67v1736s7bJ8Ray5wYjU7")
        .amount("50.00")
        .build());
System.out.println(estimate.fee() + " (" + estimate.destinationState() + ") blockers=" + estimate.blockers());

try {
  Withdrawal withdrawal = paymos.withdrawals.create(new CreateWithdrawalRequest(
      "TLa2f6VPqDgRE67v1736s7bJ8Ray5wYjU7",
      "TRC20",
      "USDT",
      "50.00",
      "payout_2026_05_01_001",
      "2.00")); // optional maxFee ceiling
} catch (PaymosApiException e) {
  if (e.statusCode() == 409 && e.code().equals("withdrawal_fee_exceeded")) {
    System.out.println(e.actualFee() + " > " + e.maxFee());
  } else if (e.statusCode() == 409 && e.code().equals("withdrawal_idempotency_conflict")) {
    System.out.println(e.existingWithdrawalId() + ": " + e.conflictingFields());
  }
  throw e;
}

// Withdrawal list items include optional txHash() and explorerUrl() once broadcast
Page<Withdrawal> page = paymos.withdrawals.list(
    WithdrawalListOptions.builder().limit(20).status(List.of(WithdrawalStatus.COMPLETED)).build());
for (Withdrawal item : page.items()) {
  System.out.println(item.withdrawalId() + " " + item.txHash() + " " + item.explorerUrl());
}
```

Passing `maxFee` rejects a payout with `409 withdrawal_fee_exceeded` (`e.actualFee()`, `e.maxFee()`) when the live network fee exceeds your cap. `withdrawals.create` validates parameters strictly on replay: reusing `externalOrderId` with identical parameters returns HTTP `200` with `Idempotent-Replayed: true`, while changing parameters throws `PaymosApiException` (`409 withdrawal_idempotency_conflict`) exposing `e.existingWithdrawalId()` and `e.conflictingFields()`.

A payment channel is one payer's reusable set of deposit addresses. Create it,
read its rails, then poll the confirmed-deposit feed and persist the cursor:

```java
PaymentChannel channel = paymos.paymentChannels.create(
    new CreatePaymentChannelRequest("prj_...", "customer_42"));

for (PaymentChannelNetwork rail : channel.networks()) {
  if (rail.address() == null) continue; // this rail has not provisioned yet
  System.out.println(rail.network() + " " + rail.status() + " " + rail.address());
}

PaymentChannelDepositFeedPage feed = paymos.paymentChannelDeposits.read(
    PaymentChannelDepositFeedOptions.builder().cursor(savedCursor).limit(100).build());
for (PaymentChannelDeposit deposit : feed.items()) creditDeposit(deposit); // one credit per deposit.id()
saveCursor(feed.nextCursor());
```

The no-argument `read()` overload covers the very first poll, before any cursor
is stored. Four things that bite a caller who guesses. Repeating the same
`externalId` returns the **same** channel — `200` instead of `201`, and both
bodies are a channel, so calling this on every checkout is safe: a repeat is not
a duplicate and not an error. A rail's `address()` is null until that rail
finishes provisioning and never changes once set, so null means "not yet", not
"no address". A null `minimumDeposit()` means "we cannot quote a minimum right
now", never "there is no minimum" — reading it as zero is how a merchant accepts
a deposit that lands below the live minimum and is never credited. And
`nextCursor()` is never null and never empty, not even on a page with no items:
store it and resume from it, and never loop until it is null the way `iterate`
ends a list, because that loop either spins forever or stops on the first quiet
page and leaves reconciliation silently behind. `confirmedFrom` is the first
poll's lower bound only; afterwards the stored cursor is the resume mechanism.

```java
WebhookVerifier verifier = new WebhookVerifier(System.getenv("PAYMOS_WEBHOOK_SECRET"));
WebhookEvent<JsonNode> event =
    verifier.constructEvent(signatureHeader, rawRequestBody, Instant.now());
```

Verify the exact raw request bytes before parsing JSON. Never expose the API
secret to browser or mobile code.

The three `payment_channel.deposit.*` events each carry a full `PaymentChannelDeposit`
as their `data`, so pass it as the fourth argument instead of decoding a raw `JsonNode`:

```java
WebhookEvent<PaymentChannelDeposit> event =
    verifier.constructEvent(
        signatureHeader, rawRequestBody, Instant.now(), PaymentChannelDeposit.class);
PaymentChannelDeposit deposit = event.data();

if (event.eventType().equals("payment_channel.deposit.confirmed") && deposit.isFinal()) {
  creditDeposit(deposit); // once per deposit.id(), shared with the feed
}
```

The feed and the deposit webhook report the same deposits, so both go through one
`creditDeposit` keyed by the deposit's own `id()` (`pcd_...`). A sketch with JDBC
(`credited_deposits.deposit_id` is the primary key; PostgreSQL syntax):

```java
void creditDeposit(PaymentChannelDeposit deposit) throws SQLException {
  if (!deposit.isFinal() || !deposit.projectId().equals(MY_PROJECT_ID) || deposit.isTest() != MY_IS_TEST) {
    return;
  }
  try (Connection db = dataSource.getConnection()) {
    db.setAutoCommit(false);
    try {
      // The insert and the balance update commit together or not at all. A second
      // delivery, a second endpoint's copy, or a re-read feed page inserts nothing.
      int inserted;
      try (PreparedStatement insert = db.prepareStatement(
          "INSERT INTO credited_deposits (deposit_id, payer, amount) VALUES (?, ?, ?::numeric) "
              + "ON CONFLICT (deposit_id) DO NOTHING")) {
        insert.setString(1, deposit.id());
        insert.setString(2, deposit.paymentChannelExternalId());
        insert.setString(3, deposit.net());
        inserted = insert.executeUpdate();
      }
      if (inserted == 1) {
        try (PreparedStatement update = db.prepareStatement(
            "UPDATE balances SET amount = amount + ?::numeric WHERE payer = ?")) {
          update.setString(1, deposit.net());
          update.setString(2, deposit.paymentChannelExternalId());
          update.executeUpdate();
        }
      }
      db.commit();
    } catch (SQLException e) {
      db.rollback();
      throw e;
    }
  }
}
```

`eventId()` identifies one delivery, not one payment. Paymos creates a separate event,
with its own `eventId()`, for every webhook endpoint subscribed to the event, and every
later event about the same invoice or deposit has its own `eventId()` too. Store
`eventId()` to skip a redelivered request, but key money and fulfilment on the business
identity: the invoice/order for invoice events, the deposit `id()` for deposit events.
Write that key in the same database transaction as the order or balance change.

`confirming` and `reorged` are advisory and may arrive out of order: a `confirming`
can land after the `confirmed` for the same deposit, and a `reorged` can be
superseded by a later `confirmed`. Credit only on `payment_channel.deposit.confirmed`
with `isFinal()` true, and never let an advisory event regress a deposit already
known to be confirmed — crediting on `confirming` releases goods against money a
reorg can still take back.

Full documentation: https://paymos.io/docs/server-sdks

## 401 and 403 are different problems

A **401** means the credential is absent, malformed or unverifiable — fix the key or the signing
clock, and stop retrying.

A **403** means the credential was accepted and something else refused. It covers two very
different situations:

- **the key is wrong for this call** — `payout_key_required`, `payment_key_required`,
  `forbidden`;
- **the key is fine, the account or project state says no** — `whitelist_required`,
  `merchant_suspended`, `widget_inactive`, `terminal_not_enabled`, `not_sandbox`.

A customer entering a payout address that is not whitelisted yet is the second kind: nothing is
wrong with your credentials, and paging the on-call engineer about them is the wrong move. Always
switch on the error `code` before deciding what to do.

`PaymosApiException.kind()` returns `"permission"` for 403 and `"authentication"` for 401. Both
remain the same exception type — only the category string tells them apart.
