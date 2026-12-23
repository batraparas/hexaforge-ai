package com.hexaforge.sample.orders.config;

import org.springframework.stereotype.Component;

/** Simulates deterministic I/O latency scaled by {@code hexaforge.sample.latency-scale}. */
@Component
public class LatencySimulator {

  private final SampleProperties properties;

  public LatencySimulator(SampleProperties properties) {
    this.properties = properties;
  }

  public void pause(long baseMillis) {
    double scale = properties.latencyScale();
    if (baseMillis <= 0 || scale <= 0.0) {
      return;
    }
    long scaledMillis = Math.round(baseMillis * scale);
    if (scaledMillis <= 0) {
      return;
    }
    try {
      Thread.sleep(scaledMillis);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
    }
  }
}
