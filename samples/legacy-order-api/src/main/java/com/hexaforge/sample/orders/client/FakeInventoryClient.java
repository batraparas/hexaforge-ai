package com.hexaforge.sample.orders.client;

import com.hexaforge.sample.orders.config.LatencySimulator;
import com.hexaforge.sample.orders.domain.OrderItemDetail;
import java.util.List;
import org.springframework.stereotype.Component;

/** Deterministic fake downstream inventory service. */
@Component
public class FakeInventoryClient {

  private final LatencySimulator latencySimulator;

  public FakeInventoryClient(LatencySimulator latencySimulator) {
    this.latencySimulator = latencySimulator;
  }

  public boolean checkStock(String orderId, List<OrderItemDetail> items) {
    return checkStock(orderId, items, 110);
  }

  public boolean checkStock(String orderId, List<OrderItemDetail> items, long delayMillis) {
    latencySimulator.pause(delayMillis);
    if (orderId == null || items == null || items.isEmpty()) {
      return false;
    }
    return items.stream().allMatch(OrderItemDetail::available);
  }
}
