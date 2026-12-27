package io.paymos;

import java.util.Objects;

/** One crypto-to-fiat exchange rate entry in {@link Rates}. */
public record RateItem(String currency, String fiat, String rate, long asOf) {
  public RateItem {
    Objects.requireNonNull(currency, "currency is required");
    Objects.requireNonNull(fiat, "fiat is required");
    Objects.requireNonNull(rate, "rate is required");
  }
}
