# Paymos Java SDK

[English](README.md) | [简体中文](README.zh-CN.md) | [Русский](README.ru.md) | [Español](README.es.md) | **Deutsch** | [Türkçe](README.tr.md)

Offizieller Java-17+-Client für die Paymos Merchant API. Bietet die vollständige Ressourcenabdeckung — Rechnungen, Rückerstattungen, Auszahlungen, Salden sowie statische Kunden-Wallets mit ihrem Feed bestätigter Einzahlungen — samt HMAC-Signierung, begrenzter Cursor-Iteration, strukturierter Fehlerbehandlung, sicherer Wiederholungsversuche und Webhook-Signaturprüfung anhand des unveränderten Request-Bodys.

[![Video ansehen: Paymos-API-Schnellstart in 10 Minuten — von der Sandbox bis zu signierten Webhooks](https://i.ytimg.com/vi/aHQfHszuRBo/maxresdefault.jpg)](https://www.youtube.com/watch?v=aHQfHszuRBo)

> **Video-Walkthrough (1:22, Untertitel in 6 Sprachen):** [Auf YouTube ansehen](https://www.youtube.com/watch?v=aHQfHszuRBo)

```xml
<dependency>
  <groupId>io.paymos</groupId>
  <artifactId>paymos-java</artifactId>
  <version>${paymos.version}</version>
</dependency>
```

Setzen Sie `paymos.version` auf das neueste Release auf [Maven Central](https://central.sonatype.com/artifact/io.paymos/paymos-java) — diese Seite pinnt keine feste Version, da sie bereits am Tag nach dem nächsten Release veraltet wäre.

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

### Produktpositionen (`products[]`)

Übergeben Sie eine optionale `products`-Liste (`1..50` `Invoice.InvoiceProduct`-Einträge) über `CreateInvoiceRequest.builder().products(...)`, um Positionen im Checkout anzuzeigen, oder lassen Sie `products` weg für eine kompatible reine Betragsrechnung (`amount-only`). Jedes `Invoice.InvoiceProduct` benötigt `title` (<= 200 Unicode-Skalarwerte), eine positive 32-Bit-Ganzzahl `quantity` und eine Dezimalzeichenkette `unitAmount` (in der Rechnungswährung); `description` (Klartext, <= 2000 Skalarwerte) ist optional, kann `null` sein und wird bei `null` nicht übertragen. Verwenden Sie den Konstruktor mit 4 Argumenten `new Invoice.InvoiceProduct(title, description, quantity, unitAmount)` mit Beschreibung oder den Konstruktor mit 3 Argumenten `new Invoice.InvoiceProduct(title, quantity, unitAmount)` für minimale Einträge.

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

- **Maßgeblicher `amount`:** `amount` ist der exakte Gesamtbetrag der Bestellung und wird niemals aus `sum(quantity * unitAmount)` neu berechnet.
- **Replay des ersten Erfolgs:** Der erste erfolgreiche Aufruf von `create` friert `order().products()` auf der Rechnung ein. Eine Wiederholung derselben `externalOrderId` mit unverändertem `(amount, currency, network)` liefert HTTP 200 mit dem ursprünglichen `Invoice` und `order().products()`, selbst wenn `products` geändert wurde; eine Änderung von `(amount, currency, network)` wirft eine `PaymosApiException` mit Status `409` (`invoice_idempotency_conflict`). Ältere Rechnungen und `amount-only`-Rechnungen liefern `order().products() == null`.
- **Webhooks:** Signierte Rechnungs-Webhooks enthalten kein `products`-Feld.

`iterate` bietet einen begrenzten, verzögerten (lazy) Cursor-Durchlauf. API-Fehler werfen `PaymosApiException` und bewahren Antwortstatus, Body, Problem-JSON, stabilen Fehlercode, Feld, Fehlerkategorie sowie den numerischen `Retry-After`-Wert.

### Katalog, Wechselkurse und Zahlungsmethoden

```java
// Öffentlicher Asset- und Netzwerkkatalog — GET /v1/catalog (ohne API-Key und HMAC-Header)
Catalog catalog = paymos.catalog.get();

// Wechselkurse — GET /v1/rates (Payment-Key pk_ oder Payout-Key rk_)
Rates rates = paymos.rates.get(
    RatesOptions.builder()
        .currency(List.of("USDT", "USDC"))
        .fiat(List.of("USD", "EUR"))
        .build());

// Projekt-Zahlungsmethoden und paymentWindowSeconds — GET /v1/projects/{project_id}/payment-methods (pk_-Schlüssel)
ProjectPaymentMethods methods = paymos.projects.paymentMethods("prj_...");
System.out.println(methods.paymentWindowSeconds() + "s, " + methods.items().size() + " methods");
```

### Auszahlungen, Gebührenschätzung und Idempotenz

Prüfen Sie mit einem Payout-Schlüssel (`rk_test_...` oder `rk_live_...`) verfügbare Netzwerke, Mindestbeträge, Gebühren und eine Warm/Cold-Schätzung vor der Auszahlung:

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
      "2.00")); // optionale Gebührenobergrenze maxFee
} catch (PaymosApiException e) {
  if (e.statusCode() == 409 && e.code().equals("withdrawal_fee_exceeded")) {
    System.out.println(e.actualFee() + " > " + e.maxFee());
  } else if (e.statusCode() == 409 && e.code().equals("withdrawal_idempotency_conflict")) {
    System.out.println(e.existingWithdrawalId() + ": " + e.conflictingFields());
  }
  throw e;
}

// Nach dem Broadcast enthalten Listeneinträge optional txHash() und explorerUrl()
Page<Withdrawal> page = paymos.withdrawals.list(
    WithdrawalListOptions.builder().limit(20).status(List.of(WithdrawalStatus.COMPLETED)).build());
for (Withdrawal item : page.items()) {
  System.out.println(item.withdrawalId() + " " + item.txHash() + " " + item.explorerUrl());
}
```

Mit `maxFee` lehnt der Server die Auszahlung per `409 withdrawal_fee_exceeded` (`e.actualFee()`, `e.maxFee()`) ab, falls die aktuelle Gebühr darüber liegt. `withdrawals.create` prüft Parameter bei Wiederholungen strikt: dieselbe `externalOrderId` mit identischen Parametern liefert HTTP `200` samt `Idempotent-Replayed: true`, während abweichende Parameter `PaymosApiException` (`409 withdrawal_idempotency_conflict`) mit `e.existingWithdrawalId()` und `e.conflictingFields()` auslösen.

Ein Zahlungskanal ist ein wiederverwendbarer Satz von Einzahlungsadressen für genau einen Zahler. Erstellen Sie ihn, lesen Sie seine Netzwerke aus und rufen Sie anschließend regelmäßig den Feed bestätigter Einzahlungen ab, wobei Sie den Cursor speichern:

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

Die parameterlose Überladung `read()` deckt den allerersten Abruf ab, bevor ein Cursor gespeichert wurde. Vier Punkte, über die man stolpert, wenn man annimmt statt nachliest. Das Wiederholen derselben `externalId` liefert **denselben** Kanal zurück — Status `200` statt `201`, und beide Antworten enthalten einen Kanal; der Aufruf bei jedem Checkout ist also sicher: Eine Wiederholung erzeugt weder ein Duplikat noch einen Fehler. `address()` eines Netzwerks bleibt `null`, bis die Bereitstellung abgeschlossen ist, und ändert sich danach nie wieder — `null` bedeutet „noch nicht bereit“, nicht „keine Adresse“. Ein `minimumDeposit()` von `null` bedeutet „derzeit kann kein Mindestbetrag angegeben werden“, niemals „kein Mindestbetrag“ — wer es als Null interpretiert, akzeptiert Einzahlungen unterhalb des aktuellen Minimums, die nie gutgeschrieben werden. Und `nextCursor()` ist niemals `null` und niemals leer, nicht einmal auf einer Seite ohne Einträge: Speichern Sie ihn und setzen Sie beim nächsten Abruf dort fort, statt bis `null` zu iterieren wie bei `iterate` für Listen. Eine solche Schleife läuft entweder endlos weiter oder bricht auf der ersten ruhigen Seite ab und lässt den Abgleich unbemerkt zurückfallen. `confirmedFrom` legt nur die Untergrenze für den allerersten Abruf fest; danach übernimmt der gespeicherte Cursor die Fortsetzung.

```java
WebhookVerifier verifier = new WebhookVerifier(System.getenv("PAYMOS_WEBHOOK_SECRET"));
WebhookEvent<JsonNode> event =
    verifier.constructEvent(signatureHeader, rawRequestBody, Instant.now());
```

Prüfen Sie die exakten rohen Request-Bytes noch vor dem JSON-Parsing. Geben Sie das API-Secret niemals in Browser- oder Mobile-Code preis.

Alle drei `payment_channel.deposit.*`-Events tragen ein vollständiges `PaymentChannelDeposit` im Feld `data`. Übergeben Sie es als viertes Argument, statt einen rohen `JsonNode` manuell zu dekodieren:

```java
WebhookEvent<PaymentChannelDeposit> event =
    verifier.constructEvent(
        signatureHeader, rawRequestBody, Instant.now(), PaymentChannelDeposit.class);
PaymentChannelDeposit deposit = event.data();

if (event.eventType().equals("payment_channel.deposit.confirmed") && deposit.isFinal()) {
  creditDeposit(deposit); // once per deposit.id(), shared with the feed
}
```

Sowohl der Feed als auch der Einzahlungs-Webhook melden dieselben Einzahlungen; daher laufen beide über eine einzige `creditDeposit`-Methode, die über die eigene `id()` der Einzahlung (`pcd_...`) dedupliziert wird. Eine Skizze mit JDBC (`credited_deposits.deposit_id` als Primärschlüssel; PostgreSQL-Syntax):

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

`eventId()` identifiziert eine einzelne Zustellung, keine Zahlung. Paymos erzeugt für jeden abonnierten Webhook-Endpunkt ein eigenes Event mit eigener `eventId()`, und jedes spätere Event zu derselben Rechnung oder Einzahlung erhält ebenfalls eine eigene `eventId()`. Speichern Sie `eventId()`, um erneut zugestellte Requests zu überspringen, verknüpfen Sie Guthaben und Auftragsabwicklung jedoch an die fachliche Identität: die Rechnung/Bestellung bei Rechnungs-Events und die Einzahlungs-`id()` bei Einzahlungs-Events. Schreiben Sie diesen Schlüssel in derselben Datenbanktransaktion wie die Bestell- oder Saldenänderung.

`confirming` und `reorged` sind rein hinweisend und können außerhalb der Reihenfolge eintreffen: Ein `confirming` kann nach dem `confirmed` derselben Einzahlung ankommen, und ein `reorged` kann durch ein späteres `confirmed` abgelöst werden. Schreiben Sie Beträge ausschließlich bei `payment_channel.deposit.confirmed` mit `isFinal() == true` gut und lassen Sie niemals zu, dass ein hinweisendes Event eine bereits als bestätigt bekannte Einzahlung zurücksetzt — eine Gutschrift schon bei `confirming` gibt Waren für Mittel frei, die ein Reorg noch zurückrollen kann.

Vollständige Dokumentation: https://paymos.io/de/docs/server-sdks

## 401 und 403 sind unterschiedliche Probleme

Ein **401** bedeutet, dass die Zugangsdaten fehlen, fehlerhaft formatiert sind oder nicht verifiziert werden können — korrigieren Sie den Schlüssel oder die Systemuhr für die Signierung und brechen Sie weitere Wiederholungen ab.

Ein **403** bedeutet, dass der Schlüssel akzeptiert wurde, aber etwas anderes die Anfrage abgelehnt hat. Dahinter verbergen sich zwei völlig verschiedene Situationen:

- **falscher Schlüsseltyp für diesen Aufruf** — `payout_key_required`, `payment_key_required`, `forbidden`;
- **der Schlüssel stimmt, aber der Konto- oder Projektstatus lehnt ab** — `whitelist_required`, `merchant_suspended`, `widget_inactive`, `terminal_not_enabled`, `not_sandbox`.

Wenn ein Kunde eine Auszahlungsadresse eingibt, die noch nicht auf der Whitelist steht, liegt der zweite Fall vor: Mit Ihren Zugangsdaten ist alles in Ordnung, und deswegen den Bereitschaftsdienst zu alarmieren wäre der falsche Schritt. Werten Sie immer zuerst den Fehler-`code` aus, bevor Sie Maßnahmen einleiten.

`PaymosApiException.kind()` liefert `"permission"` für 403 und `"authentication"` für 401. Beide bleiben derselbe Exception-Typ — nur die Kategorie-Zeichenkette unterscheidet sie.
