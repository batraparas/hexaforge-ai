package com.hexaforge.sample.orders.domain;

import java.math.BigDecimal;

/** Line item summary returned inside {@link OrderSummaryResponse}. */
public record OrderItemSummary(
    String itemId,
    String sku,
    String name,
    int quantity,
    BigDecimal unitPrice,
    BigDecimal lineTotal) {}
