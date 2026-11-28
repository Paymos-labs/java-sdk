package io.paymos;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The server reads products[].quantity as a positive int32. invoices().create() refuses a quantity
 * below one before the request; reading invoices from the server is not affected.
 */
public final class ProductQuantityTest {
  private static final String INVOICE_WITH_PRODUCT =
      "{\"invoice_id\":\"inv_1\",\"project_id\":\"prj_1\",\"status\":\"awaiting_client\","
          + "\"is_final\":false,\"is_test\":true,\"payment_url\":\"https://pay.test/inv_1\","
          + "\"order\":{\"external_id\":\"order_1\",\"amount\":\"10\",\"currency\":\"USD\","
          + "\"products\":[{\"title\":\"Mug\",%s\"unit_amount\":\"10\"}]},"
          + "\"created_at\":1700000000,\"updated_at\":1700000000}";

  private static CreateInvoiceRequest request(int quantity) {
    return CreateInvoiceRequest.builder()
        .projectId("prj_1")
        .amount("10")
        .currency("USD")
        .externalOrderId("order_1")
        .products(List.of(new Invoice.InvoiceProduct("Mug", quantity, "10")))
        .build();
  }

  @Test
  public void quantityBelowOneIsRefusedBeforeTheRequest() {
    PaymosClient client = new PaymosClient("pk", "sk", "https://api.paymos.test");
    for (int quantity : new int[] {0, -1, Integer.MIN_VALUE}) {
      IllegalArgumentException refused =
          assertThrows(
              IllegalArgumentException.class,
              () -> client.invoices.create(request(quantity)),
              "quantity " + quantity + " must be refused");
      assertTrue(refused.getMessage().contains("quantity"));
    }
  }

  @Test
  public void quantityInsideTheServerRangeReachesTheTransport() {
    PaymosClient client = new PaymosClient("pk", "sk", "https://api.paymos.test");
    for (int quantity : new int[] {1, Integer.MAX_VALUE}) {
      RuntimeException failure =
          assertThrows(RuntimeException.class, () -> client.invoices.create(request(quantity)));
      assertFalse(failure instanceof IllegalArgumentException, "quantity " + quantity + " is sent");
    }
  }

  @Test
  public void productReadWithoutQuantityIsNotTakenForZero() {
    assertThrows(
        Exception.class,
        () -> JsonSupport.MAPPER.readValue(String.format(INVOICE_WITH_PRODUCT, ""), Invoice.class));
  }

  @Test
  public void productReadFromTheServerKeepsItsQuantity() throws Exception {
    Invoice invoice =
        JsonSupport.MAPPER.readValue(
            String.format(INVOICE_WITH_PRODUCT, "\"quantity\":3,"), Invoice.class);
    assertEquals(3, invoice.order().products().get(0).quantity());
  }
}
