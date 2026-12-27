package io.paymos;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Optional repeatable filters for {@code GET /v1/rates}. */
public record RatesOptions(List<String> currency, List<String> fiat) {
  public RatesOptions {
    currency = currency == null ? null : List.copyOf(currency);
    fiat = fiat == null ? null : List.copyOf(fiat);
  }

  /** Starts a fluent rates filter builder. */
  public static Builder builder() {
    return new Builder();
  }

  static RatesOptions empty() {
    return builder().build();
  }

  Map<String, ?> query() {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("currency", currency);
    values.put("fiat", fiat);
    return values;
  }

  /** Fluent builder for {@link RatesOptions}. */
  public static final class Builder {
    private List<String> currency;
    private List<String> fiat;

    public Builder currency(List<String> value) {
      currency = value;
      return this;
    }

    public Builder fiat(List<String> value) {
      fiat = value;
      return this;
    }

    public RatesOptions build() {
      return new RatesOptions(currency, fiat);
    }
  }
}
