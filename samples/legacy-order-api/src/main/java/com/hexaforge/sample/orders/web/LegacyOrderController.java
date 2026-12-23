package com.hexaforge.sample.orders.web;

import com.hexaforge.sample.orders.client.FakeInventoryClient;
import com.hexaforge.sample.orders.client.FakePricingClient;
import com.hexaforge.sample.orders.client.FakeShippingClient;
import com.hexaforge.sample.orders.config.SampleProperties;
import com.hexaforge.sample.orders.domain.LegacyOrderEntity;
import com.hexaforge.sample.orders.domain.OrderItemDetail;
import com.hexaforge.sample.orders.domain.OrderItemSummary;
import com.hexaforge.sample.orders.domain.OrderSummaryResponse;
import com.hexaforge.sample.orders.repository.FakeOrderRepository;
import com.hexaforge.sample.orders.service.RefactoredOrderService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Intentionally unrefactored legacy controller containing seeded anti-patterns for static
 * analysis: direct repository access ({@code HEXAGONAL_LEAKAGE}), long {@code @GetMapping} method
 * ({@code LONG_METHOD}), N+1 loop ({@code N_PLUS_ONE_QUERY}), sequential downstream calls ({@code
 * SEQUENTIAL_IO}), and no cache boundary ({@code MISSING_CACHE_BOUNDARY}).
 */
@RestController
@RequestMapping("/api/orders")
public class LegacyOrderController {

  private final FakeOrderRepository fakeOrderRepository;
  private final FakeInventoryClient fakeInventoryClient;
  private final FakePricingClient fakePricingClient;
  private final FakeShippingClient fakeShippingClient;
  private final RefactoredOrderService refactoredOrderService;
  private final SampleProperties sampleProperties;

  public LegacyOrderController(
      FakeOrderRepository fakeOrderRepository,
      FakeInventoryClient fakeInventoryClient,
      FakePricingClient fakePricingClient,
      FakeShippingClient fakeShippingClient,
      RefactoredOrderService refactoredOrderService,
      SampleProperties sampleProperties) {
    this.fakeOrderRepository = fakeOrderRepository;
    this.fakeInventoryClient = fakeInventoryClient;
    this.fakePricingClient = fakePricingClient;
    this.fakeShippingClient = fakeShippingClient;
    this.refactoredOrderService = refactoredOrderService;
    this.sampleProperties = sampleProperties;
  }

  @GetMapping("/{orderId}")
  public ResponseEntity<OrderSummaryResponse> getOrder(@PathVariable String orderId) {
    if (!isExplicitBaselineRequest()) {
      String configuredMode = sampleProperties.normalizedMode();
      if ("refactored-db".equals(configuredMode)) {
        return refactoredOrderService.getOrderDb(orderId);
      }
      if ("refactored-cache".equals(configuredMode)) {
        return refactoredOrderService.getOrderCached(orderId);
      }
    }

    if (orderId == null || orderId.isBlank()) {
      return ResponseEntity.notFound().build();
    }
    String normalizedOrderId = orderId.trim();
    if (!normalizedOrderId.startsWith("ORD-")) {
      return ResponseEntity.notFound().build();
    }

    Optional<LegacyOrderEntity> orderOptional =
        fakeOrderRepository.findOrderById(normalizedOrderId);
    if (orderOptional.isEmpty()) {
      return ResponseEntity.notFound().build();
    }
    LegacyOrderEntity order = orderOptional.get();
    int dbQueries = 1;

    List<OrderItemDetail> hydratedItems = new ArrayList<>();
    List<OrderItemSummary> itemSummaries = new ArrayList<>();
    BigDecimal subtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    for (String itemId : order.getItemIds()) {
      OrderItemDetail itemDetail = fakeOrderRepository.findItemDetails(itemId);
      dbQueries++;
      if (itemDetail != null) {
        hydratedItems.add(itemDetail);
        BigDecimal unitPrice = itemDetail.unitPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineTotal =
            unitPrice
                .multiply(BigDecimal.valueOf(itemDetail.quantity()))
                .setScale(2, RoundingMode.HALF_UP);
        subtotal = subtotal.add(lineTotal).setScale(2, RoundingMode.HALF_UP);
        OrderItemSummary summaryItem =
            new OrderItemSummary(
                itemDetail.itemId(),
                itemDetail.sku(),
                itemDetail.name(),
                itemDetail.quantity(),
                unitPrice,
                lineTotal);
        itemSummaries.add(summaryItem);
      }
    }

    boolean inStock = fakeInventoryClient.checkStock(order.getOrderId(), hydratedItems);
    BigDecimal discount = fakePricingClient.fetchPricing(order.getCustomerTier(), subtotal);
    int shippingEstimateDays =
        fakeShippingClient.estimate(order.getShippingCity(), order.getCustomerTier(), inStock);

    BigDecimal total = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);
    String currency = order.getCurrency() == null ? "USD" : order.getCurrency();
    String status = order.getStatus() == null ? "NEW" : order.getStatus();
    String customerTier = order.getCustomerTier() == null ? "STANDARD" : order.getCustomerTier();

    OrderSummaryResponse payload =
        new OrderSummaryResponse(
            order.getOrderId(),
            customerTier,
            status,
            currency,
            subtotal,
            discount,
            total,
            List.copyOf(itemSummaries),
            shippingEstimateDays,
            inStock);

    return ResponseEntity.ok()
        .header("X-HexaForge-Mode", "baseline")
        .header("X-HexaForge-Db-Queries", String.valueOf(dbQueries))
        .header("X-HexaForge-Cache-Hit", "false")
        .body(payload);
  }

  private static boolean isExplicitBaselineRequest() {
    RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
    if (attrs instanceof ServletRequestAttributes servletAttrs) {
      String uri = servletAttrs.getRequest().getRequestURI();
      return uri != null && uri.startsWith("/api/v1/baseline/");
    }
    return false;
  }
}
