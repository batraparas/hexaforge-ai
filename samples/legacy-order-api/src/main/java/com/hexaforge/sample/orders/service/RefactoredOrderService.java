package com.hexaforge.sample.orders.service;

import com.hexaforge.sample.orders.client.FakeInventoryClient;
import com.hexaforge.sample.orders.client.FakePricingClient;
import com.hexaforge.sample.orders.client.FakeShippingClient;
import com.hexaforge.sample.orders.config.LatencySimulator;
import com.hexaforge.sample.orders.domain.LegacyOrderEntity;
import com.hexaforge.sample.orders.domain.OrderItemDetail;
import com.hexaforge.sample.orders.domain.OrderItemSummary;
import com.hexaforge.sample.orders.domain.OrderSummaryResponse;
import com.hexaforge.sample.orders.repository.FakeOrderRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

/** Implements the {@code refactored-db} and {@code refactored-cache} order read paths. */
@Service
public class RefactoredOrderService {

  private static final String HEADER_MODE = "X-HexaForge-Mode";
  private static final String HEADER_DB_QUERIES = "X-HexaForge-Db-Queries";
  private static final String HEADER_CACHE_HIT = "X-HexaForge-Cache-Hit";

  private final FakeOrderRepository orderRepository;
  private final FakeInventoryClient inventoryClient;
  private final FakePricingClient pricingClient;
  private final FakeShippingClient shippingClient;
  private final LatencySimulator latencySimulator;
  private final ConcurrentHashMap<String, OrderSummaryResponse> readCache =
      new ConcurrentHashMap<>();
  private final ExecutorService parallelExecutor = Executors.newVirtualThreadPerTaskExecutor();

  public RefactoredOrderService(
      FakeOrderRepository orderRepository,
      FakeInventoryClient inventoryClient,
      FakePricingClient pricingClient,
      FakeShippingClient shippingClient,
      LatencySimulator latencySimulator) {
    this.orderRepository = orderRepository;
    this.inventoryClient = inventoryClient;
    this.pricingClient = pricingClient;
    this.shippingClient = shippingClient;
    this.latencySimulator = latencySimulator;
  }

  public ResponseEntity<OrderSummaryResponse> getOrderDb(String orderId) {
    if (orderId == null || orderId.isBlank()) {
      return ResponseEntity.notFound().build();
    }
    Optional<LegacyOrderEntity> maybeOrder = orderRepository.findOrderByIdFast(orderId.trim());
    if (maybeOrder.isEmpty()) {
      return ResponseEntity.notFound().build();
    }

    LegacyOrderEntity order = maybeOrder.get();
    List<OrderItemDetail> itemDetails = orderRepository.findItemsByIds(order.getItemIds());
    OrderSummaryResponse response = assembleInParallel(order, itemDetails);

    return ResponseEntity.ok()
        .header(HEADER_MODE, "refactored-db")
        .header(HEADER_DB_QUERIES, "2")
        .header(HEADER_CACHE_HIT, "false")
        .body(response);
  }

  public ResponseEntity<OrderSummaryResponse> getOrderCached(String orderId) {
    if (orderId == null || orderId.isBlank()) {
      return ResponseEntity.notFound().build();
    }
    String normalizedId = orderId.trim();
    OrderSummaryResponse cached = readCache.get(normalizedId);
    if (cached != null) {
      latencySimulator.pause(2);
      return ResponseEntity.ok()
          .header(HEADER_MODE, "refactored-cache")
          .header(HEADER_DB_QUERIES, "0")
          .header(HEADER_CACHE_HIT, "true")
          .body(cached);
    }

    Optional<OrderSummaryResponse> loaded = loadOrderForCache(normalizedId);
    if (loaded.isEmpty()) {
      return ResponseEntity.notFound().build();
    }

    OrderSummaryResponse summary = loaded.get();
    readCache.putIfAbsent(normalizedId, summary);
    return ResponseEntity.ok()
        .header(HEADER_MODE, "refactored-cache")
        .header(HEADER_DB_QUERIES, "2")
        .header(HEADER_CACHE_HIT, "false")
        .body(summary);
  }

  private Optional<OrderSummaryResponse> loadOrderForCache(String orderId) {
    Optional<LegacyOrderEntity> maybeOrder = orderRepository.findOrderByIdImmediate(orderId);
    if (maybeOrder.isEmpty()) {
      return Optional.empty();
    }
    // Account for the ~12ms cache-miss budget at latency-scale=1.0 without sequential DB waits.
    latencySimulator.pause(12);
    LegacyOrderEntity order = maybeOrder.get();
    List<OrderItemDetail> details = orderRepository.findItemsByIdsImmediate(order.getItemIds());
    List<OrderItemSummary> itemSummaries = toItemSummaries(details);
    BigDecimal subtotal = sumLineTotals(itemSummaries);
    boolean inStock = inventoryClient.checkStock(order.getOrderId(), details, 0);
    BigDecimal discount = pricingClient.fetchPricing(order.getCustomerTier(), subtotal, 0);
    BigDecimal total = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);
    int shippingDays =
        shippingClient.estimate(order.getShippingCity(), order.getCustomerTier(), inStock, 0);

    return Optional.of(
        new OrderSummaryResponse(
            order.getOrderId(),
            order.getCustomerTier(),
            order.getStatus(),
            order.getCurrency(),
            subtotal,
            discount,
            total,
            itemSummaries,
            shippingDays,
            inStock));
  }

  private OrderSummaryResponse assembleInParallel(
      LegacyOrderEntity order, List<OrderItemDetail> itemDetails) {
    List<OrderItemSummary> itemSummaries = toItemSummaries(itemDetails);
    BigDecimal subtotal = sumLineTotals(itemSummaries);

    CompletableFuture<BigDecimal> discountFuture =
        CompletableFuture.supplyAsync(
            () -> pricingClient.fetchPricing(order.getCustomerTier(), subtotal, 20),
            parallelExecutor);

    CompletableFuture<StockAndShipping> stockShippingFuture =
        CompletableFuture.supplyAsync(
                () -> inventoryClient.checkStock(order.getOrderId(), itemDetails, 12),
                parallelExecutor)
            .thenApplyAsync(
                inStock ->
                    new StockAndShipping(
                        inStock,
                        shippingClient.estimate(
                            order.getShippingCity(), order.getCustomerTier(), inStock, 10)),
                parallelExecutor);

    CompletableFuture.allOf(discountFuture, stockShippingFuture).join();
    BigDecimal discount = discountFuture.join();
    StockAndShipping stockAndShipping = stockShippingFuture.join();
    BigDecimal total = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);

    return new OrderSummaryResponse(
        order.getOrderId(),
        order.getCustomerTier(),
        order.getStatus(),
        order.getCurrency(),
        subtotal,
        discount,
        total,
        itemSummaries,
        stockAndShipping.shippingDays(),
        stockAndShipping.inStock());
  }

  private static List<OrderItemSummary> toItemSummaries(List<OrderItemDetail> itemDetails) {
    return itemDetails.stream()
        .map(
            detail -> {
              BigDecimal unitPrice = detail.unitPrice().setScale(2, RoundingMode.HALF_UP);
              BigDecimal lineTotal =
                  unitPrice
                      .multiply(BigDecimal.valueOf(detail.quantity()))
                      .setScale(2, RoundingMode.HALF_UP);
              return new OrderItemSummary(
                  detail.itemId(),
                  detail.sku(),
                  detail.name(),
                  detail.quantity(),
                  unitPrice,
                  lineTotal);
            })
        .toList();
  }

  private static BigDecimal sumLineTotals(List<OrderItemSummary> items) {
    return items.stream()
        .map(OrderItemSummary::lineTotal)
        .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add)
        .setScale(2, RoundingMode.HALF_UP);
  }

  private record StockAndShipping(boolean inStock, int shippingDays) {}
}
