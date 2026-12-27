# SDK de Paymos para Java

[English](README.md) | [简体中文](README.zh-CN.md) | [Русский](README.ru.md) | **Español** | [Deutsch](README.de.md) | [Türkçe](README.tr.md)

Cliente oficial de Java 17+ para la Paymos Merchant API. Ofrece la superficie completa de recursos — facturas, reembolsos, retiros, saldos y carteras estáticas por cliente con su flujo de depósitos confirmados — además de firma HMAC, iteración acotada por cursor, errores estructurados, reintentos seguros y verificación de webhooks sobre el cuerpo sin procesar.

[![Ver vídeo: inicio rápido de la API de Paymos en 10 minutos — del entorno sandbox a webhooks firmados](https://i.ytimg.com/vi/aHQfHszuRBo/maxresdefault.jpg)](https://www.youtube.com/watch?v=aHQfHszuRBo)

> **Recorrido en vídeo (1:22, subtítulos en 6 idiomas):** [Ver en YouTube](https://www.youtube.com/watch?v=aHQfHszuRBo)

```xml
<dependency>
  <groupId>io.paymos</groupId>
  <artifactId>paymos-java</artifactId>
  <version>${paymos.version}</version>
</dependency>
```

Establece `paymos.version` en la versión más reciente disponible en [Maven Central](https://central.sonatype.com/artifact/io.paymos/paymos-java): esta página no fija una versión concreta para no quedar desactualizada al día siguiente de cada lanzamiento.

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

### Líneas de producto (`products[]`)

Pasa una lista opcional `products` (`1..50` elementos `Invoice.InvoiceProduct`) mediante `CreateInvoiceRequest.builder().products(...)` para mostrar los artículos en el checkout, u omite `products` para crear una factura compatible solo con importe (`amount-only`). Cada `Invoice.InvoiceProduct` requiere `title` (<= 200 valores escalares Unicode), `quantity` entero positivo de 32 bits (`int32`) y `unitAmount` como cadena decimal (en la divisa de la factura); `description` (texto plano, <= 2000 valores escalares) es opcional, admite `null` y se omite en la transmisión cuando es `null`. Usa el constructor de 4 argumentos `new Invoice.InvoiceProduct(title, description, quantity, unitAmount)` cuando incluyas descripción, o el de 3 argumentos `new Invoice.InvoiceProduct(title, quantity, unitAmount)` para elementos mínimos.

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

- **`amount` autoritativo:** `amount` es el total exacto del pedido y nunca se recalcula a partir de `sum(quantity * unitAmount)`.
- **Repetición del primer éxito:** la primera llamada exitosa a `create` congela `order().products()` en la factura. Repetir el mismo `externalOrderId` con `(amount, currency, network)` sin cambios devuelve HTTP 200 con el `Invoice` y `order().products()` originales, incluso si `products` ha cambiado; modificar `(amount, currency, network)` lanza `PaymosApiException` con estado `409` (`invoice_idempotency_conflict`). Las facturas heredadas y `amount-only` devuelven `order().products() == null`.
- **Webhooks:** los webhooks de factura firmados omiten `products`.

`iterate` ofrece recorrido diferido y acotado por cursor. Los fallos de la API lanzan `PaymosApiException`, conservando el código de estado de la respuesta, el cuerpo, el JSON del problema, el código de error estable, el campo, el tipo de error y el valor numérico de `Retry-After`.

### Catálogo, tipos de cambio y métodos de pago

```java
// Catálogo público de activos y redes — GET /v1/catalog (sin clave API ni cabeceras HMAC)
Catalog catalog = paymos.catalog.get();

// Tipos de cambio — GET /v1/rates (clave Payment pk_ o Payout rk_)
Rates rates = paymos.rates.get(
    RatesOptions.builder()
        .currency(List.of("USDT", "USDC"))
        .fiat(List.of("USD", "EUR"))
        .build());

// Métodos de pago del proyecto y paymentWindowSeconds — GET /v1/projects/{project_id}/payment-methods (clave pk_)
ProjectPaymentMethods methods = paymos.projects.paymentMethods("prj_...");
System.out.println(methods.paymentWindowSeconds() + "s, " + methods.items().size() + " methods");
```

### Retiros, estimación de comisión e idempotencia

Usa una clave Payout (`rk_test_...` o `rk_live_...`) para consultar redes disponibles, mínimos, comisiones y la estimación `warm`/`cold` antes de crear un retiro:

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
      "2.00")); // límite máximo de comisión opcional maxFee
} catch (PaymosApiException e) {
  if (e.statusCode() == 409 && e.code().equals("withdrawal_fee_exceeded")) {
    System.out.println(e.actualFee() + " > " + e.maxFee());
  } else if (e.statusCode() == 409 && e.code().equals("withdrawal_idempotency_conflict")) {
    System.out.println(e.existingWithdrawalId() + ": " + e.conflictingFields());
  }
  throw e;
}

// Los elementos de withdrawals.list incluyen txHash() y explorerUrl() opcionales al difundirse
Page<Withdrawal> page = paymos.withdrawals.list(
    WithdrawalListOptions.builder().limit(20).status(List.of(WithdrawalStatus.COMPLETED)).build());
for (Withdrawal item : page.items()) {
  System.out.println(item.withdrawalId() + " " + item.txHash() + " " + item.explorerUrl());
}
```

Pasar `maxFee` rechaza el retiro con `409 withdrawal_fee_exceeded` (`e.actualFee()`, `e.maxFee()`) si la comisión real supera ese tope. `withdrawals.create` valida estrictamente los parámetros al reintentar: repetir el mismo `externalOrderId` con parámetros idénticos devuelve HTTP `200` con `Idempotent-Replayed: true`, mientras que cambiar parámetros lanza `PaymosApiException` (`409 withdrawal_idempotency_conflict`) con `e.existingWithdrawalId()` y `e.conflictingFields()`.

Un canal de pago es el conjunto reutilizable de direcciones de depósito de un pagador. Créalo, lee sus redes y luego consulta periódicamente el flujo de depósitos confirmados guardando el cursor:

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

La sobrecarga sin argumentos `read()` cubre la primera consulta, antes de almacenar ningún cursor. Cuatro detalles que suelen causar problemas si se hacen suposiciones. Repetir el mismo `externalId` devuelve el **mismo** canal — `200` en lugar de `201`, y ambos cuerpos representan un canal, por lo que llamarlo en cada checkout es seguro: una repetición no crea un duplicado ni genera un error. El `address()` de una red es `null` hasta que termina su aprovisionamiento y nunca cambia una vez asignado, de modo que `null` significa «todavía no», no «sin dirección». Un `minimumDeposit()` nulo significa «no podemos cotizar un mínimo en este momento», nunca «no hay mínimo»: interpretarlo como cero hace que un comercio acepte un depósito por debajo del mínimo vigente que nunca se acreditará. Además, `nextCursor()` nunca es `null` ni está vacío, ni siquiera en una página sin elementos: guárdalo y reanuda desde ahí, sin iterar hasta que sea `null` como hace `iterate` con una lista, ya que ese bucle o gira infinitamente o se detiene en la primera página vacía dejando la conciliación retrasada en silencio. `confirmedFrom` solo fija el límite inferior de la primera consulta; a partir de entonces, el cursor almacenado es el mecanismo de reanudación.

```java
WebhookVerifier verifier = new WebhookVerifier(System.getenv("PAYMOS_WEBHOOK_SECRET"));
WebhookEvent<JsonNode> event =
    verifier.constructEvent(signatureHeader, rawRequestBody, Instant.now());
```

Verifica los bytes exactos de la solicitud sin procesar antes de analizar el JSON. Nunca expongas el secreto de la API en código de navegador o aplicaciones móviles.

Los tres eventos `payment_channel.deposit.*` incluyen un objeto completo `PaymentChannelDeposit` en `data`, así que pásalo como cuarto argumento en lugar de decodificar un `JsonNode` sin tipar:

```java
WebhookEvent<PaymentChannelDeposit> event =
    verifier.constructEvent(
        signatureHeader, rawRequestBody, Instant.now(), PaymentChannelDeposit.class);
PaymentChannelDeposit deposit = event.data();

if (event.eventType().equals("payment_channel.deposit.confirmed") && deposit.isFinal()) {
  creditDeposit(deposit); // once per deposit.id(), shared with the feed
}
```

El flujo de depósitos y el webhook de depósitos informan sobre los mismos depósitos, por lo que ambos deben pasar por un único `creditDeposit` identificado por el `id()` propio del depósito (`pcd_...`). Ejemplo con JDBC (`credited_deposits.deposit_id` como clave primaria; sintaxis PostgreSQL):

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

`eventId()` identifica una entrega, no un pago. Paymos crea un evento distinto, con su propio `eventId()`, para cada endpoint de webhook suscrito al evento, y cada evento posterior sobre la misma factura o depósito también tiene su propio `eventId()`. Almacena `eventId()` para omitir solicitudes reentregadas, pero vincula los fondos y la entrega del pedido a la identidad de negocio: la factura/pedido para eventos de factura y el `id()` del depósito para eventos de depósito. Escribe esa clave dentro de la misma transacción de base de datos que el cambio de pedido o saldo.

`confirming` y `reorged` son informativos y pueden llegar desordenados: un `confirming` puede aterrizar después de `confirmed` para el mismo depósito, y un `reorged` puede quedar sustituido por un `confirmed` posterior. Acredita únicamente al recibir `payment_channel.deposit.confirmed` con `isFinal()` en `true`, y nunca permitas que un evento informativo haga retroceder un depósito que ya sabes confirmado: acreditar en `confirming` libera bienes frente a fondos que una reorganización de cadena (reorg) aún puede revertir.

Documentación completa: https://paymos.io/es/docs/server-sdks

## 401 y 403 son problemas distintos

Un **401** significa que la credencial falta, tiene formato incorrecto o no se puede verificar: corrige la clave o el reloj de firma y deja de reintentar.

Un **403** significa que la credencial fue aceptada y otra regla rechazó la solicitud. Cubre dos situaciones muy distintas:

- **la clave no corresponde a esta llamada** — `payout_key_required`, `payment_key_required`, `forbidden`;
- **la clave es correcta, pero el estado de la cuenta o del proyecto no lo permite** — `whitelist_required`, `merchant_suspended`, `widget_inactive`, `terminal_not_enabled`, `not_sandbox`.

Un cliente que introduce una dirección de retiro que aún no está en la lista blanca pertenece al segundo caso: tus credenciales no tienen ningún fallo, y avisar al ingeniero de guardia por ellas es un error. Evalúa siempre el `code` del error antes de decidir qué hacer.

`PaymosApiException.kind()` devuelve `"permission"` para 403 y `"authentication"` para 401. Ambos siguen siendo el mismo tipo de excepción: solo la cadena de categoría los diferencia.
