package io.paymos;

import java.util.Objects;

/** One payment method entry in {@link ProjectPaymentMethods}. */
public record ProjectPaymentMethodItem(
    String currency,
    String network,
    long chainId,
    int tokenDecimals,
    String contractAddress,
    String status,
    String minDeposit) {
  public ProjectPaymentMethodItem {
    Objects.requireNonNull(currency, "currency is required");
    Objects.requireNonNull(network, "network is required");
    Objects.requireNonNull(status, "status is required");
  }
}
