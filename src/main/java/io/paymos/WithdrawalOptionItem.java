package io.paymos;

import java.util.Objects;

/** One currency/network payout option in {@link WithdrawalOptions}. */
public record WithdrawalOptionItem(
    String currency,
    String network,
    long chainId,
    int tokenDecimals,
    int withdrawalAmountPrecision,
    String status,
    String minAmount,
    String fee,
    String coldDestinationFee) {
  public WithdrawalOptionItem {
    Objects.requireNonNull(currency, "currency is required");
    Objects.requireNonNull(network, "network is required");
    Objects.requireNonNull(status, "status is required");
  }
}
