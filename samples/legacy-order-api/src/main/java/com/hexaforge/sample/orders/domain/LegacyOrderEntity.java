package com.hexaforge.sample.orders.domain;

import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Intentionally leaks Spring's {@code @Component} annotation into the domain package so static
 * Hexagonal Architecture checks detect {@code HEXAGONAL_LEAKAGE}.
 */
@Component
public class LegacyOrderEntity {

  private String orderId;
  private String customerTier;
  private String status;
  private String currency;
  private String shippingCity;
  private List<String> itemIds;

  public LegacyOrderEntity() {
    this("", "STANDARD", "NEW", "USD", "", List.of());
  }

  public LegacyOrderEntity(
      String orderId,
      String customerTier,
      String status,
      String currency,
      String shippingCity,
      List<String> itemIds) {
    this.orderId = orderId;
    this.customerTier = customerTier;
    this.status = status;
    this.currency = currency;
    this.shippingCity = shippingCity;
    this.itemIds = List.copyOf(itemIds);
  }

  public String getOrderId() {
    return orderId;
  }

  public String getCustomerTier() {
    return customerTier;
  }

  public String getStatus() {
    return status;
  }

  public String getCurrency() {
    return currency;
  }

  public String getShippingCity() {
    return shippingCity;
  }

  public List<String> getItemIds() {
    return itemIds;
  }
}
