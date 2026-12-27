# Paymos Java SDK

[English](README.md) | [简体中文](README.zh-CN.md) | [Русский](README.ru.md) | [Español](README.es.md) | [Deutsch](README.de.md) | **Türkçe**

Paymos Merchant API için resmî Java 17+ istemcisi. Faturalar, iadeler, çekimler, bakiyeler ve onaylı yatırma akışıyla müşteriye özel statik cüzdanlar dâhil eksiksiz kaynak desteğinin yanı sıra HMAC imzalama, sınırlı imleç (cursor) yineleme, yapılandırılmış hatalar, güvenli yeniden denemeler ve ham istek gövdesi üzerinden webhook doğrulama sunar.

[![İzleyin: 10 Dakikada Paymos API Hızlı Başlangıç — Sandbox'tan İmzalı Webhook'lara](https://i.ytimg.com/vi/aHQfHszuRBo/maxresdefault.jpg)](https://www.youtube.com/watch?v=aHQfHszuRBo)

> **Video anlatım (1:22, 6 dilde altyazılı):** [YouTube'da izleyin](https://www.youtube.com/watch?v=aHQfHszuRBo)

```xml
<dependency>
  <groupId>io.paymos</groupId>
  <artifactId>paymos-java</artifactId>
  <version>${paymos.version}</version>
</dependency>
```

`paymos.version` değerini [Maven Central](https://central.sonatype.com/artifact/io.paymos/paymos-java) üzerindeki en güncel sürüme ayarlayın — bu sayfa belirli bir sürümü sabitlemez, çünkü yayınlandıktan bir gün sonra geride kalacaktır.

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

### Ürün kalemleri (`products[]`)

Ödeme sayfasında ürün kalemlerini göstermek için `CreateInvoiceRequest.builder().products(...)` üzerinden isteğe bağlı `products` listesini (`1..50` adet `Invoice.InvoiceProduct` öğesi) geçin veya uyumlu, yalnızca tutar içeren (`amount-only`) bir fatura için `products` alanını atlayın. Her `Invoice.InvoiceProduct` için `title` (<= 200 Unicode skaler değeri), pozitif 32 bit tam sayı `quantity` ve ondalık dize `unitAmount` (fatura para biriminde) zorunludur; `description` (düz metin, <= 2000 skaler) isteğe bağlıdır, `null` alabilir ve `null` olduğunda istek gövdesine dâhil edilmez. Açıklamalı kalemler için 4 argümanlı `new Invoice.InvoiceProduct(title, description, quantity, unitAmount)` yapıcısını, en sade kalemler için 3 argümanlı `new Invoice.InvoiceProduct(title, quantity, unitAmount)` yapıcısını kullanın.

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

- **Yetkili `amount`:** `amount`, siparişin kesin toplam tutarıdır ve asla `sum(quantity * unitAmount)` üzerinden yeniden hesaplanmaz.
- **İlk başarı tekrarı:** İlk başarılı `create` çağrısı, fatura üzerindeki `order().products()` alanını sabitler. Aynı `externalOrderId` değerini değişmemiş `(amount, currency, network)` ile yeniden göndermek, `products` değişmiş olsa bile orijinal `Invoice` ve `order().products()` ile HTTP 200 döndürür; `(amount, currency, network)` alanlarını değiştirmek ise `409` (`invoice_idempotency_conflict`) durum kodlu `PaymosApiException` fırlatır. Eski ve `amount-only` faturalar `order().products() == null` döndürür.
- **Webhook'lar:** İmzalı fatura webhook'ları `products` alanını içermez.

`iterate`, sınırlı ve tembel (lazy) imleç gezintisi sağlar. API hataları `PaymosApiException` fırlatır ve yanıt durumunu, gövdesini, sorun JSON'unu, sabit hata kodunu, alan adını, hata türünü ve sayısal `Retry-After` değerini korur.

### Katalog, kurlar ve ödeme yöntemleri

```java
// Herkese açık varlık ve ağ kataloğu — GET /v1/catalog (API anahtarı veya HMAC başlığı olmadan)
Catalog catalog = paymos.catalog.get();

// Güncel kurlar — GET /v1/rates (Payment pk_ veya Payout rk_ anahtarı)
Rates rates = paymos.rates.get(
    RatesOptions.builder()
        .currency(List.of("USDT", "USDC"))
        .fiat(List.of("USD", "EUR"))
        .build());

// Proje ödeme yöntemleri ve paymentWindowSeconds — GET /v1/projects/{project_id}/payment-methods (pk_ anahtarı)
ProjectPaymentMethods methods = paymos.projects.paymentMethods("prj_...");
System.out.println(methods.paymentWindowSeconds() + "s, " + methods.items().size() + " methods");
```

### Çekimler, komisyon tahmini ve idempotans

Çekim oluşturmadan önce bir Payout anahtarıyla (`rk_test_...` veya `rk_live_...`) uygun ağları, alt limitleri, komisyonları ve `warm`/`cold` hedef tahminini kontrol edin:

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
      "2.00")); // isteğe bağlı komisyon tavanı maxFee
} catch (PaymosApiException e) {
  if (e.statusCode() == 409 && e.code().equals("withdrawal_fee_exceeded")) {
    System.out.println(e.actualFee() + " > " + e.maxFee());
  } else if (e.statusCode() == 409 && e.code().equals("withdrawal_idempotency_conflict")) {
    System.out.println(e.existingWithdrawalId() + ": " + e.conflictingFields());
  }
  throw e;
}

// Çekim ağa yayınlandıktan sonra liste öğelerinde txHash() ve explorerUrl() yer alır
Page<Withdrawal> page = paymos.withdrawals.list(
    WithdrawalListOptions.builder().limit(20).status(List.of(WithdrawalStatus.COMPLETED)).build());
for (Withdrawal item : page.items()) {
  System.out.println(item.withdrawalId() + " " + item.txHash() + " " + item.explorerUrl());
}
```

`maxFee` tanımlandığında canlı ağ komisyonu tavanı aşarsa işlem `409 withdrawal_fee_exceeded` (`e.actualFee()`, `e.maxFee()`) ile reddedilir. `withdrawals.create` tekrarda parametreleri sıkı biçimde doğrular: aynı `externalOrderId` ve birebir aynı parametrelerle tekrar çağrı HTTP `200` ile `Idempotent-Replayed: true` döndürür; farklı parametrelerde `PaymosApiException` (`409 withdrawal_idempotency_conflict`, `e.existingWithdrawalId()` ve `e.conflictingFields()`) fırlatılır.

Ödeme kanalı, tek bir ödeyiciye ait yeniden kullanılabilir yatırma adresleri kümesidir. Kanalı oluşturun, ağlarını okuyun, ardından onaylı yatırma akışını düzenli olarak sorgulayıp imleci kaydedin:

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

Argümansız `read()` aşırı yüklemesi, henüz hiçbir imleç kaydedilmeden yapılan ilk sorguyu kapsar. Varsayımla hareket eden entegratörlerin takıldığı dört nokta vardır. Aynı `externalId` ile tekrar çağrı yapmak **aynı** kanalı döndürür — `201` yerine `200` döner ve her iki yanıt gövdesi de kanaldır; bu nedenle her ödeme adımında çağırmak güvenlidir, tekrar çağrı ne kopya oluşturur ne de hata verir. Bir ağın `address()` değeri, o ağın provizyonu tamamlanana kadar `null` kalır ve atandıktan sonra asla değişmez; dolayısıyla `null`, "adres yok" değil "henüz hazır değil" anlamına gelir. `null` bir `minimumDeposit()` değeri hiçbir zaman "alt limit yok" demek değildir, "şu anda minimum tutar belirlenemiyor" demektir — bunu sıfır gibi okumak, üye iş yerinin canlı minimum tutarın altında kalan ve asla hesaba geçmeyecek bir yatırmayı kabul etmesine yol açar. Ayrıca `nextCursor()`, öğe içermeyen bir sayfada bile asla `null` ve asla boş değildir: bunu saklayın ve sonraki sorguda buradan devam edin; `iterate` metodunun bir listeyi bitirdiği gibi `null` olana kadar döngü kurmayın, çünkü böyle bir döngü ya sonsuza dek döner ya da ilk boş sayfada durarak mutabakatı sessizce geride bırakır. `confirmedFrom` yalnızca ilk sorgunun alt sınırıdır; sonrasında devam etme mekanizması saklanan imleçtir.

```java
WebhookVerifier verifier = new WebhookVerifier(System.getenv("PAYMOS_WEBHOOK_SECRET"));
WebhookEvent<JsonNode> event =
    verifier.constructEvent(signatureHeader, rawRequestBody, Instant.now());
```

JSON ayrıştırmadan önce tam olarak ham istek baytlarını doğrulayın. API gizli anahtarını asla tarayıcı veya mobil uygulama kodunda açığa çıkarmayın.

Üç `payment_channel.deposit.*` olayının her biri `data` alanında tam bir `PaymentChannelDeposit` taşır; ham bir `JsonNode` çözümlemek yerine bunu dördüncü argüman olarak geçin:

```java
WebhookEvent<PaymentChannelDeposit> event =
    verifier.constructEvent(
        signatureHeader, rawRequestBody, Instant.now(), PaymentChannelDeposit.class);
PaymentChannelDeposit deposit = event.data();

if (event.eventType().equals("payment_channel.deposit.confirmed") && deposit.isFinal()) {
  creditDeposit(deposit); // once per deposit.id(), shared with the feed
}
```

Yatırma akışı ve yatırma webhook'u aynı yatırma işlemlerini bildirir; bu nedenle her ikisi de yatırma işleminin kendi `id()` (`pcd_...`) değeriyle anahtarlanan tek bir `creditDeposit` metodundan geçmelidir. JDBC ile örnek bir taslak (`credited_deposits.deposit_id` birincil anahtardır; PostgreSQL söz dizimi):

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

`eventId()` tek bir ödemeyi değil, tek bir teslimatı tanımlar. Paymos, olaya abone olan her webhook uç noktası için kendi `eventId()` değerine sahip ayrı bir olay oluşturur ve aynı fatura ya da yatırmaya ilişkin sonraki her olayın da kendi `eventId()` değeri olur. Yeniden gönderilen bir isteği atlamak için `eventId()` değerini saklayın, ancak bakiye kaydını ve sipariş teslimini iş kimliğine bağlayın: fatura olayları için fatura/sipariş, yatırma olayları için yatırma `id()` değeri. Bu anahtarı sipariş veya bakiye güncellemesiyle aynı veritabanı işlemi (transaction) içinde yazın.

`confirming` ve `reorged` bilgilendirme amaçlıdır ve sırasız ulaşabilir: aynı yatırma için `confirming`, `confirmed` olayından sonra gelebilir ve bir `reorged` olayı daha sonraki bir `confirmed` ile geçersiz kılınabilir. Yalnızca `isFinal()` değeri `true` olan `payment_channel.deposit.confirmed` olayında bakiye ekleyin ve bilgilendirme amaçlı bir olayın zaten onaylandığını bildiğiniz bir yatırmayı geri almasına asla izin vermeyin — `confirming` aşamasında bakiye eklemek, bir zincir yeniden düzenlemesinin (reorg) hâlâ geri alabileceği fonlar karşılığında ürün teslim etmek anlamına gelir.

Tam dokümantasyon: https://paymos.io/tr/docs/server-sdks

## 401 ve 403 farklı sorunlardır

**401**, kimlik bilgisinin eksik, bozuk veya doğrulanamaz olduğu anlamına gelir — anahtarı ya da imzalama saatini düzeltin ve yeniden denemeyi durdurun.

**403**, kimlik bilgisinin kabul edildiği ancak başka bir kuralın isteği reddettiği anlamına gelir. Çok farklı iki durumu kapsar:

- **bu çağrı için yanlış anahtar türü kullanılmıştır** — `payout_key_required`, `payment_key_required`, `forbidden`;
- **anahtar doğrudur ancak hesap veya proje durumu izin vermemektedir** — `whitelist_required`, `merchant_suspended`, `widget_inactive`, `terminal_not_enabled`, `not_sandbox`.

Bir müşterinin henüz beyaz listede (whitelist) olmayan bir çekim adresi girmesi ikinci duruma girer: kimlik bilgilerinizde hiçbir sorun yoktur ve bunun için nöbetçi mühendisi uyandırmak yanlış bir adımdır. Ne yapacağınıza karar vermeden önce her zaman hata `code` değerine göre dallanın.

`PaymosApiException.kind()`, 403 için `"permission"`, 401 için `"authentication"` döndürür. Her ikisi de aynı istisna türü olarak kalır — onları yalnızca kategori dizesi ayırır.
