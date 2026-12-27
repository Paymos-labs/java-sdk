package io.paymos;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Objects;

/** Parameters for stateless withdrawal estimation via {@code POST /v1/withdrawals/estimate}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EstimateWithdrawalRequest(
    String currency, String network, String destinationAddress, String amount) {
  public EstimateWithdrawalRequest {
    requireNonBlank(currency, "currency");
    requireNonBlank(network, "network");
    if (destinationAddress != null && destinationAddress.isBlank()) {
      throw new IllegalArgumentException("destinationAddress cannot be blank");
    }
    if (amount != null && amount.isBlank()) {
      throw new IllegalArgumentException("amount cannot be blank");
    }
  }

  /** Creates an estimate request with only the required currency and network. */
  public EstimateWithdrawalRequest(String currency, String network) {
    this(currency, network, null, null);
  }

  /** Starts a fluent estimate request builder. */
  public static Builder builder() {
    return new Builder();
  }

  private static void requireNonBlank(String value, String name) {
    Objects.requireNonNull(value, name + " is required");
    if (value.isBlank()) throw new IllegalArgumentException(name + " cannot be blank");
  }

  /** Fluent builder for {@link EstimateWithdrawalRequest}. */
  public static final class Builder {
    private String currency;
    private String network;
    private String destinationAddress;
    private String amount;

    public Builder currency(String value) {
      currency = value;
      return this;
    }

    public Builder network(String value) {
      network = value;
      return this;
    }

    public Builder destinationAddress(String value) {
      destinationAddress = value;
      return this;
    }

    public Builder amount(String value) {
      amount = value;
      return this;
    }

    public EstimateWithdrawalRequest build() {
      return new EstimateWithdrawalRequest(currency, network, destinationAddress, amount);
    }
  }
}
