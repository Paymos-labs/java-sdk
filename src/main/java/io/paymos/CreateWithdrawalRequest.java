package io.paymos;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Objects;

/** Parameters for creating a withdrawal. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CreateWithdrawalRequest(
    String destinationAddress,
    String network,
    String currency,
    String amount,
    String externalOrderId,
    String maxFee) {
  public CreateWithdrawalRequest {
    require(destinationAddress, "destinationAddress");
    require(network, "network");
    require(currency, "currency");
    require(amount, "amount");
    require(externalOrderId, "externalOrderId");
    if (maxFee != null && maxFee.isBlank()) {
      throw new IllegalArgumentException("maxFee cannot be blank");
    }
  }

  /** Creates a withdrawal request without a maximum fee ceiling. */
  public CreateWithdrawalRequest(
      String destinationAddress,
      String network,
      String currency,
      String amount,
      String externalOrderId) {
    this(destinationAddress, network, currency, amount, externalOrderId, null);
  }

  private static void require(String value, String name) {
    Objects.requireNonNull(value, name + " is required");
    if (value.isBlank()) throw new IllegalArgumentException(name + " cannot be blank");
  }
}
