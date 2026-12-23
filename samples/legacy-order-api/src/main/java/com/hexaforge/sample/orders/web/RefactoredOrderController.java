package com.hexaforge.sample.orders.web;

import com.hexaforge.sample.orders.domain.OrderSummaryResponse;
import com.hexaforge.sample.orders.service.RefactoredOrderService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Explicit mode endpoints enabling side-by-side parity verification and benchmarking. */
@RestController
@RequestMapping("/api/v1")
public class RefactoredOrderController {

  private final LegacyOrderController legacyOrderController;
  private final RefactoredOrderService refactoredOrderService;

  public RefactoredOrderController(
      LegacyOrderController legacyOrderController,
      RefactoredOrderService refactoredOrderService) {
    this.legacyOrderController = legacyOrderController;
    this.refactoredOrderService = refactoredOrderService;
  }

  @GetMapping("/baseline/orders/{orderId}")
  public ResponseEntity<OrderSummaryResponse> getBaselineOrder(@PathVariable String orderId) {
    return legacyOrderController.getOrder(orderId);
  }

  @GetMapping("/refactored-db/orders/{orderId}")
  public ResponseEntity<OrderSummaryResponse> getRefactoredDbOrder(@PathVariable String orderId) {
    return refactoredOrderService.getOrderDb(orderId);
  }

  @GetMapping("/refactored-cache/orders/{orderId}")
  public ResponseEntity<OrderSummaryResponse> getRefactoredCacheOrder(
      @PathVariable String orderId) {
    return refactoredOrderService.getOrderCached(orderId);
  }
}
