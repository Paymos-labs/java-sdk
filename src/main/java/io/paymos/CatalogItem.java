package io.paymos;

import java.util.Objects;

/** One crypto asset and network entry in {@link Catalog}. */
public record CatalogItem(
    String currency,
    String network,
    long chainId,
    int tokenDecimals,
    int withdrawalAmountPrecision,
    String contractAddress,
    String depositStatus,
    String withdrawalStatus,
    String minDeposit,
    String minWithdrawal) {
  public CatalogItem {
    Objects.requireNonNull(currency, "currency is required");
    Objects.requireNonNull(network, "network is required");
    Objects.requireNonNull(depositStatus, "depositStatus is required");
    Objects.requireNonNull(withdrawalStatus, "withdrawalStatus is required");
  }
}
