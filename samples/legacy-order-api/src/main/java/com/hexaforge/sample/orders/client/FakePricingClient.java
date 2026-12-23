package com.hexaforge.sample.orders.client;

import com.hexaforge.sample.orders.config.LatencySimulator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/** Deterministic fake downstream pricing service calculating tier discounts. */
@Component
public class FakePricingClient {

  private final LatencySimulator latencySimulator;

  public FakePricingClient(LatencySimulator latencySimulator) {
    this.latencySimulator = latencySimulator;
  }

  public BigDecimal fetchPricing(String customerTier, BigDecimal subtotal) {
    return fetchPricing(customerTier, subtotal, 110);
  }

  public BigDecimal fetchPricing(String customerTier, BigDecimal subtotal, long delayMillis) {
    latencySimulator.pause(delayMillis);
    BigDecimal rate =
        switch (customerTier) {
          case "PLATINUM" -> new BigDecimal("0.15");
          case "GOLD" -> new BigDecimal("0.10");
          case "SILVER" -> new BigDecimal("0.05");
          default -> BigDecimal.ZERO;
        };
    return subtotal.multiply(rate).setScale(2, RoundingMode.HALF_UP);
  }
}
