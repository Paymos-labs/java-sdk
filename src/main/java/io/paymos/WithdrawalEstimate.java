package io.paymos;

import java.util.List;
import java.util.Objects;

/** Stateless withdrawal estimate returned by {@code POST /v1/withdrawals/estimate}. */
public record WithdrawalEstimate(
    String currency,
    String network,
    int tokenDecimals,
    int withdrawalAmountPrecision,
    String minAmount,
    String fee,
    String coldDestinationFee,
    String destinationState,
    boolean pricedBlind,
    boolean binding,
    long estimatedAt,
    String amount,
    String recipientAmount,
    String totalDebit,
    String availableBalance,
    Boolean sufficientBalance,
    List<String> blockers) {
  public WithdrawalEstimate {
    Objects.requireNonNull(currency, "currency is required");
    Objects.requireNonNull(network, "network is required");
    Objects.requireNonNull(minAmount, "minAmount is required");
    Objects.requireNonNull(fee, "fee is required");
    Objects.requireNonNull(destinationState, "destinationState is required");
    Objects.requireNonNull(availableBalance, "availableBalance is required");
    blockers = List.copyOf(Objects.requireNonNull(blockers, "blockers is required"));
  }
}
