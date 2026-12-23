package com.hexaforge.sample.orders.client;

import com.hexaforge.sample.orders.config.LatencySimulator;
import org.springframework.stereotype.Component;

/** Deterministic fake downstream shipping estimator. */
@Component
public class FakeShippingClient {

  private final LatencySimulator latencySimulator;

  public FakeShippingClient(LatencySimulator latencySimulator) {
    this.latencySimulator = latencySimulator;
  }

  public int estimate(String shippingCity, String customerTier, boolean inStock) {
    return estimate(shippingCity, customerTier, inStock, 100);
  }

  public int estimate(
      String shippingCity, String customerTier, boolean inStock, long delayMillis) {
    latencySimulator.pause(delayMillis);
    int baseDays =
        switch (shippingCity) {
          case "Seattle" -> 2;
          case "Austin" -> 3;
          default -> 4;
        };
    int tierAdjustment = "PLATINUM".equals(customerTier) ? -1 : 0;
    int backorderPenalty = inStock ? 0 : 5;
    return Math.max(1, baseDays + tierAdjustment + backorderPenalty);
  }
}
