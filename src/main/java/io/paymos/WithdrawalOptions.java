package io.paymos;

import java.util.List;
import java.util.Objects;

/** Withdrawal options and limits returned by {@code GET /v1/withdrawals/options}. */
public record WithdrawalOptions(
    boolean isTest, List<WithdrawalOptionItem> items, WithdrawalLimits limits) {
  public WithdrawalOptions {
    items = List.copyOf(Objects.requireNonNull(items, "items is required"));
    Objects.requireNonNull(limits, "limits is required");
  }
}
