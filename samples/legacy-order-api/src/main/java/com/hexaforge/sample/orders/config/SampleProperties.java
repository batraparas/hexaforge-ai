package com.hexaforge.sample.orders.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuration properties for the sample legacy order API execution mode and latency scaling. */
@ConfigurationProperties(prefix = "hexaforge.sample")
public record SampleProperties(String mode, double latencyScale) {

  public SampleProperties {
    if (mode == null || mode.isBlank()) {
      mode = "baseline";
    }
    if (latencyScale < 0.0) {
      latencyScale = 0.0;
    }
  }

  public String normalizedMode() {
    return mode.trim().toLowerCase(Locale.ROOT);
  }
}
