# HexaForge AI — Live End-to-End Demo

Every command and output below was captured live against `samples/legacy-order-api` (at `latency-scale=1.0`).

---

## 1. `audit` (Offline, Deterministic)

```powershell
.\hexaforge.cmd audit --target .\samples\legacy-order-api
```

```text
HexaForge Audit Summary
  Target        : C:\Users\paras\Downloads\Projects\hexaforge-ai\samples\legacy-order-api
  Files Scanned : 14
  Findings      : 11 (HIGH=3, MEDIUM=4, LOW=4)

ID      | Sev    | Category               | Location                                      | Message
------------------------------------------------------------------------------------------------------------------------
HF-001  | HIGH   | HEXAGONAL_LEAKAGE      | ...ple/orders/domain/LegacyOrderEntity.java:4 | Domain package 'com.hexaforge.sample.orders.domain' imports framework/persistence type 'org.springframework.stereotype.Component'
HF-002  | MEDIUM | SEQUENTIAL_IO          | ...rs/service/RefactoredOrderService.java:103 | Method 'loadOrderForCache' makes sequential calls across 4 downstream scopes (orderRepository, inventoryClient, pricingClient, shippingClient)
HF-003  | MEDIUM | LONG_METHOD            | ...rs/service/RefactoredOrderService.java:133 | Method 'assembleInParallel' spans 39 lines, exceeding the 35-line threshold
HF-004  | HIGH   | HEXAGONAL_LEAKAGE      | ...e/orders/web/LegacyOrderController.java:37 | Web controller 'LegacyOrderController' directly holds data-access dependency 'FakeOrderRepository'
HF-005  | LOW    | MISSING_CACHE_BOUNDARY | ...e/orders/web/LegacyOrderController.java:59 | GET endpoint 'getOrder' lacks a @Cacheable boundary
HF-006  | MEDIUM | LONG_METHOD            | ...e/orders/web/LegacyOrderController.java:59 | Method 'getOrder' spans 84 lines, exceeding the 35-line threshold
HF-007  | HIGH   | N_PLUS_ONE_QUERY       | ...e/orders/web/LegacyOrderController.java:92 | Potential N+1 query/I/O call 'fakeOrderRepository.findItemDetails(itemId)' inside a loop in 'getOrder'
HF-008  | MEDIUM | SEQUENTIAL_IO          | ...e/orders/web/LegacyOrderController.java:80 | Method 'getOrder' makes sequential calls across 4 downstream scopes (fakeOrderRepository, fakeInventoryClient, fakePricingClient, fakeShippingClient)
HF-009  | LOW    | MISSING_CACHE_BOUNDARY | ...ders/web/RefactoredOrderController.java:26 | GET endpoint 'getBaselineOrder' lacks a @Cacheable boundary
HF-010  | LOW    | MISSING_CACHE_BOUNDARY | ...ders/web/RefactoredOrderController.java:31 | GET endpoint 'getRefactoredDbOrder' lacks a @Cacheable boundary
HF-011  | LOW    | MISSING_CACHE_BOUNDARY | ...ders/web/RefactoredOrderController.java:36 | GET endpoint 'getRefactoredCacheOrder' lacks a @Cacheable boundary
```

---

## 2. `suggest` (Live LLM via `--provider gemini --allow-egress`)

```powershell
# Default local zero-egress (Ollama):
.\hexaforge.cmd suggest --target .\samples\legacy-order-api

# Or using a cloud preset (reads HEXAFORGE_LLM_API_KEY from env or .env.local):
.\hexaforge.cmd suggest --target .\samples\legacy-order-api --provider gemini --allow-egress
```

Sample live output from `gemini-3.5-flash-lite`:

```json
{
  "targetEndpoint" : "src/main/java/com/hexaforge/sample/orders/domain/LegacyOrderEntity.java",
  "suggestions" : [ {
    "id" : "hexagonal-domain-import-01",
    "category" : "HEXAGONAL_LEAKAGE",
    "filePath" : "src/main/java/com/hexaforge/sample/orders/domain/LegacyOrderEntity.java",
    "riskLevel" : "HIGH",
    "whyItHelps" : "Removes framework annotations from the domain model, enforcing Hexagonal Architecture boundary rules.",
    "businessLogicNote" : "Retains all domain fields and methods while removing Spring IoC coupling from pure business objects.",
    "unifiedDiff" : "--- src/main/java/com/hexaforge/sample/orders/domain/LegacyOrderEntity.java\n+++ src/main/java/com/hexaforge/sample/orders/domain/LegacyOrderEntity.java\n@@ -1,8 +1,5 @@\n package com.hexaforge.sample.orders.domain;\n \n import java.util.List;\n-import org.springframework.stereotype.Component;\n \n-@Component\n public class LegacyOrderEntity {\n"
  } ]
}
```

---

## 3. `verify` (Golden-Master Semantic Parity, Offline)

Start the sample API first:

```powershell
./mvnw.cmd package -pl samples/legacy-order-api -am -DskipTests
java -jar samples/legacy-order-api/target/legacy-order-api-0.1.0-SNAPSHOT.jar --server.port=18080
```

Then run `verify`:

```powershell
.\hexaforge.cmd verify `
  --baseline http://localhost:18080/api/v1/baseline `
  --candidate http://localhost:18080/api/v1/refactored-cache `
  --paths /orders/ORD-1001,/orders/ORD-1002
```

```text
Parity Status    : PASS
Matched Requests : 2/2
Summary          : Golden-master parity passed for 2/2 endpoint(s).
```

---

## 4. `bench` (Before / After Performance, Offline)

```powershell
.\hexaforge.cmd bench `
  --target legacy-order-api `
  --baseline http://localhost:18080/api/v1/baseline `
  --refactored-db http://localhost:18080/api/v1/refactored-db `
  --refactored-cache http://localhost:18080/api/v1/refactored-cache `
  --paths /orders/ORD-1001 `
  --warmup 1 --requests 5 --concurrency 1 `
  --out benchmark-report.md
```

```text
HexaForge Benchmark Summary
  Target        : legacy-order-api
  Parity Status : PASS
  baseline         | req=5 p50=785.84ms p95=831.08ms p99=831.08ms avg=780.51ms rps=1.28 db=7 cache=0.0%
  refactored-db    | req=5 p50=99.97ms p95=102.37ms p99=102.37ms avg=99.14ms rps=10.07 db=2 cache=0.0%
  refactored-cache | req=5 p50=6.35ms p95=7.03ms p99=7.03ms avg=6.34ms rps=153.98 db=0 cache=100.0%
  DB Improvement    : 87.3%
  Cache Improvement : 99.2%
  Markdown Report   : benchmark-report.md
```

### Generated `benchmark-report.md`

| Scenario | Requests | p50 (ms) | p95 (ms) | p99 (ms) | Avg (ms) | RPS | DB Queries | Cache Hit |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| baseline | 5 | 785.84 | 831.08 | 831.08 | 780.51 | 1.28 | 7 | 0.0% |
| refactored-db | 5 | 99.97 | 102.37 | 102.37 | 99.14 | 10.07 | 2 | 0.0% |
| refactored-cache | 5 | 6.35 | 7.03 | 7.03 | 6.34 | 153.98 | 0 | 100.0% |

- **DB Refactor Improvement:** `87.3%`
- **Cache Layer Improvement:** `99.2%`
- **Parity Status:** `PASS`
