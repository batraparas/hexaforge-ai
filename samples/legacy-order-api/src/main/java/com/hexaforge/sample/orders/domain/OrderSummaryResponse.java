package com.hexaforge.sample.orders.domain;

import java.math.BigDecimal;
import java.util.List;

/** Canonical JSON response contract shared identically across all three execution modes. */
public record OrderSummaryResponse(
    String orderId,
    String customerTier,
    String status,
    String currency,
    BigDecimal subtotal,
    BigDecimal discount,
    BigDecimal total,
    List<OrderItemSummary> items,
    int shippingEstimateDays,
    boolean inStock) {}
