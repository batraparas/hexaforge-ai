package com.hexaforge.sample.orders.domain;

import java.math.BigDecimal;

/** Deterministic catalog item metadata stored in the in-memory order repository. */
public record OrderItemDetail(
    String itemId, String sku, String name, int quantity, BigDecimal unitPrice, boolean available) {}
