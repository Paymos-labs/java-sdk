# Paymos Java SDK

[English](README.md) | [简体中文](README.zh-CN.md) | **Русский** | [Español](README.es.md) | [Deutsch](README.de.md) | [Türkçe](README.tr.md)

Официальный клиент на Java 17+ для Paymos Merchant API. Охватывает все ресурсы платформы — счета, возвраты, выводы, балансы, а также статические кошельки для клиентов и ленту подтверждённых депозитов — с HMAC-подписью запросов, ограниченным обходом курсоров, структурированными ошибками, безопасными повторами и проверкой подписи вебхуков по сырому телу запроса.

[![Видео: быстрый старт с Paymos API за 10 минут — от песочницы до подписанных вебхуков](https://i.ytimg.com/vi/aHQfHszuRBo/maxresdefault.jpg)](https://www.youtube.com/watch?v=aHQfHszuRBo)

> **Видеообзор (1:22, субтитры на 6 языках):** [Смотреть на YouTube](https://www.youtube.com/watch?v=aHQfHszuRBo)

```xml
<dependency>
  <groupId>io.paymos</groupId>
  <artifactId>paymos-java</artifactId>
  <version>${paymos.version}</version>
</dependency>
```

Укажите в `paymos.version` актуальный релиз из [Maven Central](https://central.sonatype.com/artifact/io.paymos/paymos-java) — на этой странице конкретный номер не закреплён, чтобы не отставать от нового релиза на следующий же день после выхода.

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

### Позиции товаров (`products[]`)

Передайте необязательный список `products` (`1..50` элементов `Invoice.InvoiceProduct`) через `CreateInvoiceRequest.builder().products(...)`, чтобы отобразить состав заказа на странице оплаты, или пропустите `products` для совместимого счёта только с суммой (`amount-only`). Для каждого `Invoice.InvoiceProduct` обязательны `title` (не больше 200 скалярных значений Unicode), положительное `int32`-значение `quantity` и десятичная строка `unitAmount` (в валюте счёта). Необязательное nullable-поле `description` (обычный текст, не больше 2000 скаляров) не отправляется в запросе, если равно `null`. Для позиции с описанием используйте конструктор с 4 аргументами `new Invoice.InvoiceProduct(title, description, quantity, unitAmount)`, а для минимальной позиции без описания — конструктор с 3 аргументами `new Invoice.InvoiceProduct(title, quantity, unitAmount)`.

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

- **Итоговая сумма берётся из `amount`:** `amount` задаёт точную сумму заказа и никогда не пересчитывается из `sum(quantity * unitAmount)`.
- **Повтор после первого успешного создания:** первый успешный вызов `create` фиксирует `order().products()` на счёте. Повторный запрос с тем же `externalOrderId` и неизменными `(amount, currency, network)` вернёт HTTP 200 с исходными `Invoice` и `order().products()`, даже если список `products` изменился. Если поменять `(amount, currency, network)`, SDK выбросит `PaymosApiException` со статусом `409` (`invoice_idempotency_conflict`). Старые счета и счета `amount-only` возвращают `order().products() == null`.
- **Вебхуки:** подписанные вебхуки по счетам не содержат поле `products`.

Метод `iterate` реализует ленивый ограниченный обход страниц по курсору. При ошибке API выбрасывается `PaymosApiException` — исключение сохраняет HTTP-статус, тело ответа, JSON проблемы, стабильный код ошибки, имя поля, категорию ошибки и числовое значение `Retry-After`.

### Каталог, курсы и методы оплаты

```java
// Публичный каталог активов и сетей — GET /v1/catalog (без API-ключа и HMAC-заголовков)
Catalog catalog = paymos.catalog.get();

// Актуальные курсы — GET /v1/rates (ключ pk_ или rk_)
Rates rates = paymos.rates.get(
    RatesOptions.builder()
        .currency(List.of("USDT", "USDC"))
        .fiat(List.of("USD", "EUR"))
        .build());

// Методы оплаты проекта и paymentWindowSeconds — GET /v1/projects/{project_id}/payment-methods (ключ pk_)
ProjectPaymentMethods methods = paymos.projects.paymentMethods("prj_...");
System.out.println(methods.paymentWindowSeconds() + "s, " + methods.items().size() + " methods");
```

### Выводы, оценка комиссии и идемпотентность

С ключом выплат (`rk_test_...` или `rk_live_...`) проверьте доступные сети, минимумы, комиссии и оценку адреса (`warm`/`cold`) до создания вывода:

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
      "2.00")); // необязательный потолок комиссии maxFee
} catch (PaymosApiException e) {
  if (e.statusCode() == 409 && e.code().equals("withdrawal_fee_exceeded")) {
    System.out.println(e.actualFee() + " > " + e.maxFee());
  } else if (e.statusCode() == 409 && e.code().equals("withdrawal_idempotency_conflict")) {
    System.out.println(e.existingWithdrawalId() + ": " + e.conflictingFields());
  }
  throw e;
}

// После отправки транзакции элементы списка содержат txHash() и explorerUrl()
Page<Withdrawal> page = paymos.withdrawals.list(
    WithdrawalListOptions.builder().limit(20).status(List.of(WithdrawalStatus.COMPLETED)).build());
for (Withdrawal item : page.items()) {
  System.out.println(item.withdrawalId() + " " + item.txHash() + " " + item.explorerUrl());
}
```

Аргумент `maxFee` отклонит вывод с кодом `409 withdrawal_fee_exceeded` (`e.actualFee()`, `e.maxFee()`), если текущая комиссия сети превысит заданный предел. В `withdrawals.create` при повторе действует строгая проверка параметров: тот же `externalOrderId` с прежними параметрами вернёт HTTP `200` и заголовок `Idempotent-Replayed: true`, а изменённые параметры выбросят `PaymosApiException` (`409 withdrawal_idempotency_conflict`) с `e.existingWithdrawalId()` и `e.conflictingFields()`.

Платёжный канал — набор постоянных адресов для пополнения, закреплённый за одним плательщиком. Создайте канал, прочитайте доступные сети, затем опрашивайте ленту подтверждённых депозитов и сохраняйте курсор:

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

Перегрузка `read()` без аргументов подходит для самого первого опроса, когда сохранённого курсора ещё нет. Четыре детали, на которых легко ошибиться, если гадать. Повторный вызов с тем же `externalId` возвращает **тот же** канал — код `200` вместо `201`, а в теле в обоих случаях лежит канал. Вызывать создание при каждом чекауте безопасно: повтор не плодит дублей и не считается ошибкой. `address()` у сети возвращает `null`, пока адрес не выделен, и после появления уже не меняется: `null` означает «ещё не готов», а не «адреса нет». Значение `minimumDeposit() == null` означает «сейчас невозможно рассчитать минимальный депозит», а не «минимума нет» — если принять его за ноль, плательщик отправит сумму ниже актуального порога, и такой депозит не зачислится. Наконец, `nextCursor()` никогда не бывает `null` и не бывает пустым, даже на пустой странице: сохраняйте его и продолжайте с него при следующем опросе. Не крутите цикл до `null`, как это делает `iterate` для списков: лента бесконечна, поэтому такой цикл либо повиснет навсегда, либо остановится на первой пустой странице и незаметно оставит сверку позади. `confirmedFrom` задаёт нижнюю границу только для самого первого запроса, а дальше продолжение всегда идёт по сохранённому курсору.

```java
WebhookVerifier verifier = new WebhookVerifier(System.getenv("PAYMOS_WEBHOOK_SECRET"));
WebhookEvent<JsonNode> event =
    verifier.constructEvent(signatureHeader, rawRequestBody, Instant.now());
```

Проверяйте подпись по точным исходным байтам запроса до разбора JSON. Никогда не передавайте секретный ключ API в браузер или мобильное приложение.

Все три события `payment_channel.deposit.*` несут полный объект `PaymentChannelDeposit` в поле `data` — передайте его четвёртым аргументом, чтобы получить готовый объект вместо разбора сырого `JsonNode`:

```java
WebhookEvent<PaymentChannelDeposit> event =
    verifier.constructEvent(
        signatureHeader, rawRequestBody, Instant.now(), PaymentChannelDeposit.class);
PaymentChannelDeposit deposit = event.data();

if (event.eventType().equals("payment_channel.deposit.confirmed") && deposit.isFinal()) {
  creditDeposit(deposit); // once per deposit.id(), shared with the feed
}
```

Лента депозитов и вебхуки по депозитам сообщают об одних и тех же поступлениях, поэтому оба потока должны приходить в один метод `creditDeposit` с дедупликацией по собственному `id()` депозита (`pcd_...`). Пример через JDBC (`credited_deposits.deposit_id` — первичный ключ; синтаксис PostgreSQL):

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

`eventId()` обозначает конкретную доставку, а не платёж. Paymos создаёт отдельное событие со своим `eventId()` для каждого подписанного вебхук-эндпоинта, и каждое следующее событие по тому же счёту или депозиту тоже получает новый `eventId()`. Сохраняйте `eventId()`, чтобы пропускать повторно доставленные запросы, но привязывайте зачисление средств и выдачу заказа к бизнес-идентификатору: счёту/заказу для событий по счетам и `id()` депозита для событий по депозитам. Записывайте этот ключ в той же транзакции БД, где обновляется заказ или баланс.

События `confirming` и `reorged` носят информационный характер и могут приходить не по порядку: `confirming` способен дойти уже после `confirmed` по тому же депозиту, а за `reorged` может прийти более поздний `confirmed`. Зачисляйте средства только по `payment_channel.deposit.confirmed` с `isFinal() == true` и не позволяйте информационным событиям откатывать статус уже подтверждённого депозита — выдача товара по `confirming` оставляет риск отката при реорганизации цепи (reorg).

Полная документация: https://paymos.io/ru/docs/server-sdks

## 401 и 403 — разные проблемы

**401** означает, что учётные данные отсутствуют, повреждены или не проходят проверку подписи — проверьте ключ или синхронизацию часов и остановите повторы.

**403** означает, что ключ принят, но в операции отказано по другой причине. Сюда попадают две принципиально разные ситуации:

- **для этого вызова нужен другой тип ключа** — `payout_key_required`, `payment_key_required`, `forbidden`;
- **с ключом всё в порядке, но состояние аккаунта или проекта запрещает запрос** — `whitelist_required`, `merchant_suspended`, `widget_inactive`, `terminal_not_enabled`, `not_sandbox`.

Если клиент указал адрес вывода, которого ещё нет в белом списке, — это второй случай: с вашими ключами всё нормально, и будить дежурного инженера из-за учётных данных незачем. Перед тем как реагировать на ошибку, всегда проверяйте поле `code`.

`PaymosApiException.kind()` возвращает `"permission"` для 403 и `"authentication"` для 401. Тип исключения при этом один и тот же — отличить случаи помогает строка категории.
