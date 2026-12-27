package io.paymos;

import java.util.List;
import java.util.Objects;

/** Public asset and network catalog returned by {@code GET /v1/catalog}. */
public record Catalog(
    String minInvoiceUsd,
    String maxInvoiceUsd,
    List<String> fiatCurrencies,
    List<CatalogItem> items) {
  public Catalog {
    Objects.requireNonNull(minInvoiceUsd, "minInvoiceUsd is required");
    Objects.requireNonNull(maxInvoiceUsd, "maxInvoiceUsd is required");
    fiatCurrencies = List.copyOf(Objects.requireNonNull(fiatCurrencies, "fiatCurrencies"));
    items = List.copyOf(Objects.requireNonNull(items, "items is required"));
  }
}
