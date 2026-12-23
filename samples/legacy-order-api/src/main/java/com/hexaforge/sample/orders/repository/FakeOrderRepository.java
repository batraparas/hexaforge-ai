package com.hexaforge.sample.orders.repository;

import com.hexaforge.sample.orders.config.LatencySimulator;
import com.hexaforge.sample.orders.domain.LegacyOrderEntity;
import com.hexaforge.sample.orders.domain.OrderItemDetail;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** In-memory deterministic order and item catalog repository requiring no external database. */
@Repository
public class FakeOrderRepository {

  private final LatencySimulator latencySimulator;

  private final Map<String, LegacyOrderEntity> orders =
      Map.of(
          "ORD-1001",
              new LegacyOrderEntity(
                  "ORD-1001",
                  "GOLD",
                  "CONFIRMED",
                  "USD",
                  "Seattle",
                  List.of("ITM-101", "ITM-102", "ITM-103", "ITM-104", "ITM-105", "ITM-106")),
          "ORD-1002",
              new LegacyOrderEntity(
                  "ORD-1002",
                  "PLATINUM",
                  "PROCESSING",
                  "USD",
                  "Austin",
                  List.of("ITM-101", "ITM-103", "ITM-105", "ITM-107")),
          "ORD-1003",
              new LegacyOrderEntity(
                  "ORD-1003",
                  "SILVER",
                  "CONFIRMED",
                  "USD",
                  "Chicago",
                  List.of("ITM-102", "ITM-104", "ITM-108")));

  private final Map<String, OrderItemDetail> catalog =
      Map.of(
          "ITM-101",
              new OrderItemDetail(
                  "ITM-101", "SKU-MECH-01", "Mechanical Keyboard", 1, new BigDecimal("129.00"), true),
          "ITM-102",
              new OrderItemDetail(
                  "ITM-102", "SKU-USBC-02", "USB-C Dock", 2, new BigDecimal("49.50"), true),
          "ITM-103",
              new OrderItemDetail(
                  "ITM-103", "SKU-MON-03", "27-inch 4K Monitor", 1, new BigDecimal("349.00"), true),
          "ITM-104",
              new OrderItemDetail(
                  "ITM-104", "SKU-MSE-04", "Ergonomic Mouse", 1, new BigDecimal("79.00"), true),
          "ITM-105",
              new OrderItemDetail(
                  "ITM-105", "SKU-CAM-05", "1080p Studio Webcam", 1, new BigDecimal("89.00"), true),
          "ITM-106",
              new OrderItemDetail(
                  "ITM-106", "SKU-MAT-06", "Wool Desk Mat", 2, new BigDecimal("24.00"), true),
          "ITM-107",
              new OrderItemDetail(
                  "ITM-107", "SKU-MIC-07", "Dynamic USB Microphone", 1, new BigDecimal("119.00"), true),
          "ITM-108",
              new OrderItemDetail(
                  "ITM-108", "SKU-ARM-08", "Aluminum Monitor Arm", 1, new BigDecimal("95.00"), false));

  public FakeOrderRepository(LatencySimulator latencySimulator) {
    this.latencySimulator = latencySimulator;
  }

  public Optional<LegacyOrderEntity> findOrderById(String orderId) {
    latencySimulator.pause(80);
    return Optional.ofNullable(orders.get(orderId));
  }

  public Optional<LegacyOrderEntity> findOrderByIdFast(String orderId) {
    latencySimulator.pause(20);
    return findOrderByIdImmediate(orderId);
  }

  public Optional<LegacyOrderEntity> findOrderByIdImmediate(String orderId) {
    return Optional.ofNullable(orders.get(orderId));
  }

  public OrderItemDetail findItemDetails(String itemId) {
    latencySimulator.pause(50);
    return catalog.get(itemId);
  }

  public List<OrderItemDetail> findItemsByIds(List<String> itemIds) {
    latencySimulator.pause(30);
    return findItemsByIdsImmediate(itemIds);
  }

  public List<OrderItemDetail> findItemsByIdsImmediate(List<String> itemIds) {
    List<OrderItemDetail> results = new ArrayList<>(itemIds.size());
    for (String itemId : itemIds) {
      OrderItemDetail detail = catalog.get(itemId);
      if (detail != null) {
        results.add(detail);
      }
    }
    return results;
  }
}
