# Paymos Java SDK — Java 稳定币支付 API 客户端

[English](README.md) | **简体中文** | [Русский](README.ru.md) | [Español](README.es.md) | [Deutsch](README.de.md) | [Türkçe](README.tr.md)

Paymos 商户 API 的官方 Java 17+ 客户端。涵盖完整资源接口——账单、退款、提现、余额以及客户专属静态钱包与已确认充值记录流——内置 HMAC-SHA256 请求签名、有界游标遍历、结构化错误、安全重试以及原始请求体 Webhook 签名验证。

[![观看视频：10 分钟上手 Paymos API — 从沙盒到签名 Webhook](https://i.ytimg.com/vi/aHQfHszuRBo/maxresdefault.jpg)](https://www.youtube.com/watch?v=aHQfHszuRBo)

> **视频演示（1:22，含 6 种语言字幕）：** [在 YouTube 上观看](https://www.youtube.com/watch?v=aHQfHszuRBo)

```xml
<dependency>
  <groupId>io.paymos</groupId>
  <artifactId>paymos-java</artifactId>
  <version>${paymos.version}</version>
</dependency>
```

请将 `paymos.version` 设置为 [Maven Central](https://central.sonatype.com/artifact/io.paymos/paymos-java) 上的最新版本——本页不固定写死版本号，以免发布次日即落后于最新版。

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

### 商品明细项（`products[]`）

可通过 `CreateInvoiceRequest.builder().products(...)` 传入可选的 `products` 列表（`1..50` 个 `Invoice.InvoiceProduct` 条目），在收银台展示商品明细；省略 `products` 则以兼容的纯金额（`amount-only`）账单模式创建。每个 `Invoice.InvoiceProduct` 必须包含 `title`（不超过 200 个 Unicode 标量值）、正 32 位整数 `quantity` 以及十进制字符串 `unitAmount`（计价币种与账单币种一致）；`description`（纯文本，不超过 2000 个标量值）为可选的可空字段，值为 `null` 时不会序列化到请求体中。含描述的商品请使用 4 参数构造方法 `new Invoice.InvoiceProduct(title, description, quantity, unitAmount)`，仅含必填项的最简商品请使用 3 参数构造方法 `new Invoice.InvoiceProduct(title, quantity, unitAmount)`。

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

- **以 `amount` 为准：** `amount` 是精确的订单总额，服务端绝不会根据 `sum(quantity * unitAmount)` 重新计算。
- **首次成功重放：** 首次成功调用 `create` 会将 `order().products()` 固化在账单上。使用相同的 `externalOrderId` 和未变更的 `(amount, currency, network)` 发起幂等重放时，即使 `products` 有变化，服务端也会返回 HTTP 200 以及原始的 `Invoice` 和 `order().products()`；若修改了 `(amount, currency, network)`，则会抛出状态码为 `409`（`invoice_idempotency_conflict`）的 `PaymosApiException`。历史账单及 `amount-only` 账单返回的 `order().products() == null`。
- **Webhook：** 签名后的账单 Webhook 不包含 `products` 字段。

`iterate` 提供有界惰性游标遍历。API 请求失败时抛出 `PaymosApiException`，完整保留响应状态码、响应体、问题 JSON、稳定错误码、字段名、错误分类以及数值化的 `Retry-After`。

### 目录查询、汇率与项目支付方式

```java
// 公开资产与网络目录 — GET /v1/catalog（不发送 API 密钥或 HMAC 请求头）
Catalog catalog = paymos.catalog.get();

// 实时汇率 — GET /v1/rates（支持 pk_ 或 rk_ 密钥）
Rates rates = paymos.rates.get(
    RatesOptions.builder()
        .currency(List.of("USDT", "USDC"))
        .fiat(List.of("USD", "EUR"))
        .build());

// 项目支付方式与 paymentWindowSeconds — GET /v1/projects/{project_id}/payment-methods（需要 pk_ 密钥）
ProjectPaymentMethods methods = paymos.projects.paymentMethods("prj_...");
System.out.println(methods.paymentWindowSeconds() + "s, " + methods.items().size() + " methods");
```

### 提现、费用预估与幂等校验

发起提现前，使用出款密钥（`rk_test_...` 或 `rk_live_...`）查询可用网络、最低限额、手续费以及目标地址的 `warm`/`cold` 预估：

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
      "2.00")); // 可选手续费上限 maxFee
} catch (PaymosApiException e) {
  if (e.statusCode() == 409 && e.code().equals("withdrawal_fee_exceeded")) {
    System.out.println(e.actualFee() + " > " + e.maxFee());
  } else if (e.statusCode() == 409 && e.code().equals("withdrawal_idempotency_conflict")) {
    System.out.println(e.existingWithdrawalId() + ": " + e.conflictingFields());
  }
  throw e;
}

// 广播上链后，提现列表条目包含可选的 txHash() 与 explorerUrl()
Page<Withdrawal> page = paymos.withdrawals.list(
    WithdrawalListOptions.builder().limit(20).status(List.of(WithdrawalStatus.COMPLETED)).build());
for (Withdrawal item : page.items()) {
  System.out.println(item.withdrawalId() + " " + item.txHash() + " " + item.explorerUrl());
}
```

传入 `maxFee` 可在实时手续费超过上限时直接拒绝出款（`409 withdrawal_fee_exceeded`，附带 `e.actualFee()` 与 `e.maxFee()`）。`withdrawals.create` 在重放时严格校验参数：相同 `externalOrderId` 且参数完全一致返回 HTTP `200` 与 `Idempotent-Replayed: true`，参数不一致则抛出 `PaymosApiException`（`409 withdrawal_idempotency_conflict`），可通过 `e.existingWithdrawalId()` 和 `e.conflictingFields()` 查看冲突详情。

支付通道（Payment Channel）是为单个付款方分配的一组可长期复用的充值地址。创建通道、读取各网络地址，随后轮询已确认充值记录流并持久化游标：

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

无参重载 `read()` 用于尚未保存游标的首次轮询。接入时容易踩坑的四个细节：重复传入相同的 `externalId` 会返回**同一个**通道——状态码是 `200` 而非 `201`，两种响应体都是通道对象，因此每次结账直接调用都是安全的，既不会重复创建也不会报错。某个网络通道的 `address()` 在地址分配完成前为 `null`，一旦生成便永不变更，因此 `null` 表示“尚未就绪”，而不是“无地址”。`minimumDeposit()` 为 `null` 表示“当前无法给出最小充值额报价”，绝不代表“没有最低限额”——把它当成 0 会导致商户接受低于实时最小额度的充值，而这类充值不会被入账。最后，`nextCursor()` 永远不为 `null` 也不为空，即便该页没有任何数据也是如此：请保存它并在下次轮询时从该游标继续，切勿像 `iterate` 遍历列表那样循环到 `null` 为止，因为这样的循环要么无限空转，要么在遇到第一个空闲页时提前退出，导致对账在不知不觉中落后。`confirmedFrom` 仅用于首次轮询的下界过滤；之后均以保存的游标作为续传机制。

```java
WebhookVerifier verifier = new WebhookVerifier(System.getenv("PAYMOS_WEBHOOK_SECRET"));
WebhookEvent<JsonNode> event =
    verifier.constructEvent(signatureHeader, rawRequestBody, Instant.now());
```

请在解析 JSON 之前对精确的原始请求字节执行签名验证。切勿将 API Secret 暴露到浏览器端或移动端代码中。

三个 `payment_channel.deposit.*` 事件的 `data` 载荷均为完整的 `PaymentChannelDeposit`，将其作为第四个参数传入即可直接反序列化，无需手动解析原始 `JsonNode`：

```java
WebhookEvent<PaymentChannelDeposit> event =
    verifier.constructEvent(
        signatureHeader, rawRequestBody, Instant.now(), PaymentChannelDeposit.class);
PaymentChannelDeposit deposit = event.data();

if (event.eventType().equals("payment_channel.deposit.confirmed") && deposit.isFinal()) {
  creditDeposit(deposit); // once per deposit.id(), shared with the feed
}
```

充值记录流与充值 Webhook 上报的是同一批充值，因此两条路径都应统一走同一个以充值自身 `id()`（`pcd_...`）作为幂等键的 `creditDeposit`。下面给出基于 JDBC 的参考实现（`credited_deposits.deposit_id` 为主键；PostgreSQL 语法）：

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

`eventId()` 标识的是单次投递，而非单笔资金入账。Paymos 会为每个订阅了该事件的 Webhook 端点生成各自独立的事件及其专属 `eventId()`，同一账单或充值后续触发的每个事件也都有各自的 `eventId()`。你可以保存 `eventId()` 来跳过重复投递的请求，但资金入账与订单履约必须以业务实体作为唯一键：账单事件对应账单/订单，充值事件对应充值自身的 `id()`，并将该键的写入与订单或余额变更放在同一个数据库事务中。

`confirming` 与 `reorged` 均为提示性事件，且可能乱序到达：同一笔充值的 `confirming` 可能晚于 `confirmed` 到达，`reorged` 也可能被后续的 `confirmed` 覆盖。仅在收到 `payment_channel.deposit.confirmed` 且 `isFinal()` 为 `true` 时执行入账，并禁止提示性事件回退已确认的充值状态——在 `confirming` 阶段提前入账发货，意味着遇到区块重组（reorg）时资金仍可能被回滚。

完整文档：https://paymos.io/zh-hans/docs/server-sdks

## 401 与 403 是两类截然不同的问题

**401** 表示凭证缺失、格式有误或无法验证——请检查密钥或签名时钟，并立即停止重试。

**403** 表示凭证本身已通过校验，但被其他规则拒绝。它涵盖两种完全不同的场景：

- **当前接口用错了密钥类型** — `payout_key_required`、`payment_key_required`、`forbidden`；
- **密钥本身没问题，但账户或项目状态不允许该操作** — `whitelist_required`、`merchant_suspended`、`widget_inactive`、`terminal_not_enabled`、`not_sandbox`。

客户填入一个尚未加入白名单的提现地址就属于第二种情况：你的 API 凭证没有任何问题，此时把值班工程师叫醒去排查密钥只会南辕北辙。决定如何处理前，务必先根据错误 `code` 分支判断。

403 对应的 `PaymosApiException.kind()` 返回 `"permission"`，401 对应的返回 `"authentication"`。两者仍是同一个异常类型，仅通过分类字符串区分。
