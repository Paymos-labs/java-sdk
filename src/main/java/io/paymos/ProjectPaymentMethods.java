package io.paymos;

import java.util.List;
import java.util.Objects;

/** Project payment methods returned by {@code GET /v1/projects/{project_id}/payment-methods}. */
public record ProjectPaymentMethods(
    String projectId,
    boolean isTest,
    String minInvoiceUsd,
    String maxInvoiceUsd,
    String maxDepositUsd,
    int customerFeePercent,
    int paymentWindowSeconds,
    List<String> fiatCurrencies,
    List<ProjectPaymentMethodItem> items) {
  public ProjectPaymentMethods {
    Objects.requireNonNull(projectId, "projectId is required");
    Objects.requireNonNull(minInvoiceUsd, "minInvoiceUsd is required");
    Objects.requireNonNull(maxInvoiceUsd, "maxInvoiceUsd is required");
    fiatCurrencies = List.copyOf(Objects.requireNonNull(fiatCurrencies, "fiatCurrencies"));
    items = List.copyOf(Objects.requireNonNull(items, "items is required"));
  }
}
