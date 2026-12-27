package io.paymos;

import java.util.List;
import java.util.Objects;

/** Exchange rates returned by {@code GET /v1/rates}. */
public record Rates(List<RateItem> items) {
  public Rates {
    items = List.copyOf(Objects.requireNonNull(items, "items is required"));
  }
}
