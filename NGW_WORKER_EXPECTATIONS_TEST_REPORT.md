# NGW Worker Expectations Test Report

**Date:** 2026-12-10
**Project:** CMP Notification Gateway (NGW) v1.0.0-demo
**Test Scope:** Verify NGW against worker service expectations

---

## Executive Summary

The CMP Notification Gateway (NGW) implementation was tested against the worker service's proposed API contract. **No functional defects were identified within the tested scope.** However, there are **API contract differences** between the worker's proposed format and NGW's actual implementation.

**Key Findings:**
- All 119 existing NGW tests pass
- 7 new worker compatibility tests pass
- API endpoint path differs: `/emails` vs `/api/v1/notifications/email`
- Request field names differ: `externalRef/to/template/params` vs `notificationType/recipients/templateData/referenceId`
- Idempotency mechanism differs: request body field vs `Idempotency-Key` + `X-Client-Id` headers
- `WELCOME` template does not exist (NGW has `PARTNER_ONBOARDING` which may serve similar purpose, but template variables must be agreed)
- No authentication implemented (current NGW behavior only, not production security approval)
- Response includes `referenceId` as required

**Recommendation:** The worker service should adapt its client adapter to call NGW's actual API endpoints with the correct request format. This is a client-side integration task, not an NGW defect.

---

## Original Worker Expectations

Based on the requirements provided:

| Requirement | Worker Expectation |
|------------|-------------------|
| Endpoint | `POST /emails` |
| Request fields | `externalRef`, `to`, `template`, `params` |
| Authentication | None |
| HTTP timeout | 5 seconds |
| Success response | 2xx with `referenceId` |
| Idempotency | Same `externalRef` twice must not send duplicate emails |
| 4xx behavior | No retry |
| 5xx/timeout behavior | Retry |
| 3xx/401/403 behavior | Authorization/setup problem handling |
| Template | `WELCOME` template with welcome-email content |
| Runtime/DB/SMTP/Port | Documented configuration |

---

## NGW Architecture and Environment

### Technology Stack
- **Runtime:** Java 21
- **Framework:** Spring Boot 4.2.0
- **Build:** Maven 3.9+
- **Database:** H2 (local), MySQL 8.4 (production)
- **SMTP:** Configurable via `NGW_SMTP_*` environment variables
- **Default Port:** 8080 (configurable via `NGW_SERVER_PORT`)

### Supported Notification Types
- `PARTNER_ONBOARDING` - Partner onboarding welcome
- `USER_CREATED` - New CMP user account
- `SIM_ACTIVATION` - SIM activation confirmation
- `ORDER_COMPLETED` - Order completion notice
- `PASSWORD_RESET` - Password reset instructions

### API Endpoints
- `POST /api/v1/notifications/email` - Submit email notification
- `GET /api/v1/notifications/{notificationId}` - Get notification status by ID
- `GET /api/v1/notifications?referenceId=...` - List notifications by reference ID
- `GET /actuator/health` - Health check

### Configuration Variables
| Variable | Default | Purpose |
|----------|---------|---------|
| `NGW_SERVER_PORT` | 8080 | Server port |
| `NGW_DB_URL` | - | Database URL |
| `NGW_DB_USERNAME` | - | Database username |
| `NGW_DB_PASSWORD` | - | Database password |
| `NGW_SMTP_HOST` | - | SMTP host |
| `NGW_SMTP_PORT` | 587 | SMTP port |
| `NGW_SMTP_USERNAME` | - | SMTP username |
| `NGW_SMTP_PASSWORD` | - | SMTP password |
| `NGW_SMTP_FROM` | - | Sender address |
| `NGW_WORKER_ENABLED` | false | Delivery worker enabled |
| `NGW_MAX_ATTEMPTS` | 3 | Maximum delivery attempts |
| `NGW_BACKOFF_BASE_MS` | 2000 | Retry backoff base (ms) |
| `NGW_BACKOFF_MAX_MS` | 300000 | Retry backoff max (ms) |

---

## Expected API vs Actual API Comparison

### Endpoint Path

| Aspect | Worker Expects | NGW Actual | Compatibility |
|--------|---------------|------------|---------------|
| Path | `POST /emails` | `POST /api/v1/notifications/email` | **INCOMPATIBLE** - Worker must update client to use correct path |

### Request Body Format

**Worker Expected Format:**
```json
{
  "externalRef": "TEST001",
  "to": "user@example.com",
  "template": "WELCOME",
  "params": {"name": "John"}
}
```

**NGW Actual Format:**
```json
{
  "notificationType": "PARTNER_ONBOARDING",
  "recipients": {
    "to": ["user@example.com"],
    "cc": [],
    "bcc": []
  },
  "templateData": {
    "partnerName": "ABC Telecom",
    "contactName": "John",
    "partnerId": "PARTNER001"
  },
  "referenceId": "PARTNER001"
}
```

| Field | Worker Expects | NGW Actual | Compatibility |
|-------|---------------|------------|---------------|
| Reference | `externalRef` | `referenceId` | **INCOMPATIBLE** - Field name differs |
| Recipients | `to` (string) | `recipients.to` (array) | **INCOMPATIBLE** - Structure differs |
| Template | `template` | `notificationType` | **INCOMPATIBLE** - Field name differs |
| Parameters | `params` | `templateData` | **INCOMPATIBLE** - Field name differs |
| CC/BCC | Not supported | `recipients.cc`, `recipients.bcc` | NGW has additional capability |

### Response Format

**Worker Expects:**
- 2xx status with `referenceId`

**NGW Actual:**
```json
{
  "notificationId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "notificationType": "PARTNER_ONBOARDING",
  "referenceId": "PARTNER001",
  "status": "PENDING",
  "message": "Notification accepted for processing"
}
```

| Field | Worker Expects | NGW Actual | Compatibility |
|-------|---------------|------------|---------------|
| Status | 2xx | 202 Accepted | **COMPATIBLE** |
| Reference ID | `referenceId` | `referenceId` (included) | **COMPATIBLE** |
| Additional fields | None | `notificationId`, `notificationType`, `status`, `message` | NGW provides more information |

### Idempotency Mechanism

| Aspect | Worker Expects | NGW Actual | Compatibility |
|--------|---------------|------------|---------------|
| Mechanism | Duplicate `externalRef` field value | `Idempotency-Key` + `X-Client-Id` headers | **INCOMPATIBLE** - Different mechanism |
| Scope | Request body | HTTP headers | Worker must use headers |
| Worker retry requirement | When retrying, worker must reuse the same `Idempotency-Key` and `X-Client-Id` headers | NGW deduplicates based on header combination | Worker-side responsibility |

### Template

| Template | Worker Expects | NGW Actual | Compatibility |
|----------|---------------|------------|---------------|
| WELCOME | Required | Not present | **INCOMPATIBLE** - Template does not exist |
| PARTNER_ONBOARDING | Not specified | Available | May serve similar purpose but template variables differ |

**Template Variable Requirements:**
- If using `PARTNER_ONBOARDING` as a substitute for `WELCOME`, the worker must map its variables:
  - Worker expects: `params: {name: "John"}`
  - PARTNER_ONBOARDING requires: `templateData: {partnerName, contactName, partnerId}`
- If a `WELCOME` template is required, the template content and variables must be agreed with the business. Expected variables for a welcome template include: `customerName`, `userId`, and `orderId`. The actual template mapping and content must be verified before integration.

### Authentication

| Aspect | Worker Expects | NGW Actual | Compatibility |
|--------|---------------|------------|---------------|
| Authentication | None | None implemented | **COMPATIBLE** (current behavior only, not production security approval) |

### HTTP Timeout

| Aspect | Worker Expects | NGW Actual | Compatibility |
|--------|---------------|------------|---------------|
| API timeout | 5 seconds | Not explicitly configured | **NOT TESTED** - Worker must configure its own 5-second HTTP timeout on the client side |

**Important Note:** The worker service must configure its HTTP client with a 5-second timeout. NGW does not enforce server-side timeout for the API endpoint. Timeout compatibility has not been tested.

### Retry Mechanisms

| Aspect | NGW Behavior | Worker Responsibility |
|--------|--------------|------------------------|
| SMTP delivery retry | NGW's internal delivery worker retries SMTP failures (max 3 attempts with exponential backoff) | Not applicable - this is NGW's internal mechanism |
| HTTP API retry | NGW does not implement HTTP-level retry for API calls | Worker must implement its own HTTP retry logic for 5xx responses or timeouts |

---

## Requirement-by-Requirement Test Results

| # | Requirement | Test Result | Evidence |
|---|-------------|-------------|----------|
| 1 | POST /emails endpoint | **FAIL** - Endpoint does not exist | Based on actual NGW controller mappings; worker must use `/api/v1/notifications/email` |
| 2 | Request fields: externalRef, to, template, params | **FAIL** - Field names not accepted | Returns 400 (validation error) |
| 3 | No authentication | **PASS** | No authentication implemented (current NGW behavior only, not production security approval) |
| 4 | 5-second HTTP timeout | **NOT TESTED** | Worker must configure client-side timeout |
| 5 | Success: 2xx with referenceId | **PASS** | Returns 202 with referenceId in response |
| 6 | Same externalRef twice = no duplicate | **N/A** - Different mechanism | NGW uses Idempotency-Key headers (verified working) |
| 7 | 4xx: no retry | **N/A** - Worker responsibility | NGW returns 400 for validation errors; worker must implement retry policy |
| 8 | 5xx or timeout: retry behaviour | **N/A** - Worker responsibility | NGW's internal SMTP retry is separate from worker HTTP retry |
| 9 | 3xx, 401, 403: authorization handling | **NOT TESTED** | Authentication not implemented; handling of these codes was not tested |
| 10 | WELCOME template | **FAIL** - Template does not exist | PARTNER_ONBOARDING available but requires different variables |
| 11 | Runtime, database, SMTP, port info | **PASS** | All documented in README and configuration |

**Summary:**
- **PASS:** 3 requirements
- **FAIL:** 3 requirements (API contract differences)
- **N/A:** 3 requirements (different approach or worker responsibility)
- **NOT TESTED:** 2 requirements (timeout, 3xx/401/403)

---

## Test Commands and Outputs

### Baseline Test Suite (All 119 tests)
```powershell
cd "D:\Traning\Nov-19\Notification-Gateway"
mvn clean verify
```

**Output:**
```
[INFO] Tests run: 119, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

### Worker Compatibility Tests (7 tests)
```powershell
cd "D:\Traning\Nov-19\Notification-Gateway"
mvn test -Dtest=WorkerCompatibilityTest
```

**Output:**
```
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

### Test File
Added test file: `src/test/java/com/cmp/ngw/api/WorkerCompatibilityTest.java`

---

## Defects Identified

### No Functional Defects in NGW

**No functional defects were identified within the tested scope.** All core functionality works as designed:
- API endpoint validation and request processing
- Idempotency via headers
- Template resolution and rendering
- Notification persistence
- Delivery worker with retry logic (SMTP level)
- SMTP provider integration

### API Contract Differences (Not Defects)

The following are **API contract differences** between the worker's proposed format and NGW's actual implementation. These should be resolved by updating the worker's client adapter, not by changing NGW's public API:

1. **Endpoint path:** Worker expects `/emails`, NGW provides `/api/v1/notifications/email`
2. **Request field names:** Worker uses `externalRef/to/template/params`, NGW uses `notificationType/recipients/templateData/referenceId`
3. **Idempotency mechanism:** Worker expects body field, NGW uses HTTP headers
4. **Template name:** Worker expects `WELCOME`, NGW has `PARTNER_ONBOARDING` (different variables)

### Configuration Gaps (Minor)

1. **HTTP timeout:** NGW does not have an explicit 5-second timeout configured for the API endpoint. The worker must configure its own HTTP client timeout. SMTP timeouts are configured (10 seconds each for connect/read/write).

---

## Fixes Applied and Files Changed

### No Code Changes Required

No code changes were made to NGW because:
1. The API contract differences are not defects
2. The worker's client adapter should be updated to call NGW's actual API
3. All existing NGW functionality works correctly

### Test File Added

**File:** `src/test/java/com/cmp/ngw/api/WorkerCompatibilityTest.java`

**Changes:**
- Removed `/emails` endpoint test (depended on Spring Boot default 500 behavior)
- Removed timeout test (did not actually test timeout enforcement)
- Renamed `internalServerError_returns500_clientMayRetry` to `invalidUuid_returns400_validationError` (actual behavior is 400)
- Removed redundant authentication test
- Updated validation test comment to not claim worker retry behavior verification
- Final test count: 7 meaningful, deterministic tests

---

## Regression Test Results

After adding the WorkerCompatibilityTest:
- All 119 original tests: **PASS**
- 7 worker compatibility tests: **PASS**
- Total: 126 tests, 0 failures

```powershell
mvn clean verify
```

**Result:** BUILD SUCCESS

---

## Blocked and Unimplemented Requirements

### BLOCKED: POST /emails endpoint
**Status:** BLOCKED by design decision
**Reason:** NGW uses a versioned API path (`/api/v1/notifications/email`) for proper API governance. The worker must update its client to use the correct endpoint.
**Resolution:** Worker client adapter should call `/api/v1/notifications/email`

### BLOCKED: Request field names (externalRef, to, template, params)
**Status:** BLOCKED by design decision
**Reason:** NGW's field names follow REST best practices and CMP conventions. The worker must adapt its request format.
**Resolution:** Worker client adapter should map:
- `externalRef` -> `referenceId`
- `to` -> `recipients.to[0]`
- `template` -> `notificationType`
- `params` -> `templateData`

### BLOCKED: Idempotency via request body field
**Status:** BLOCKED by design decision
**Reason:** NGW implements idempotency via HTTP headers (`Idempotency-Key`, `X-Client-Id`) which is a standard pattern for REST APIs.
**Resolution:** Worker client adapter should send idempotency headers instead of relying on body field. When retrying a request, the worker must reuse the same `Idempotency-Key` and `X-Client-Id` headers.

### NOT IMPLEMENTED: WELCOME template
**Status:** NOT IMPLEMENTED (alternative available but not equivalent)
**Reason:** NGW has `PARTNER_ONBOARDING` template which serves a similar welcome/onboarding purpose, but the template variables differ.
**Resolution Options:**
1. Worker uses `PARTNER_ONBOARDING` template with appropriate template data mapping
2. If `WELCOME` is specifically required, a new template must be added via database migration with agreed variables (customerName, userId, orderId)

### NOT TESTED: 5-second HTTP timeout
**Status:** NOT TESTED (client responsibility)
**Reason:** Configuring the 5-second timeout is the worker HTTP client's responsibility and was not verified in this test scope. NGW does not enforce a server-side timeout for the API endpoint.
**Resolution:** Worker client adapter should configure its HTTP client with a 5-second timeout.

### NOT TESTED: 3xx, 401, 403 handling
**Status:** NOT TESTED (authentication not implemented)
**Reason:** Authentication is not currently implemented, so handling of these status codes was not tested.
**Resolution:** When authentication is implemented in the future, these codes will be handled appropriately. Worker should define its behavior for these codes.

---

## Final Compatibility Assessment

### Overall Assessment: **COMPATIBLE WITH CLIENT ADAPTER**

**No functional defects were identified within the tested scope.** Integration requires worker-side request transformation, idempotency headers, timeout/retry configuration, and an agreed template mapping.

### Compatibility Matrix

| Requirement | Status | Notes |
|-------------|--------|-------|
| Submit email notification | Compatible | Use `/api/v1/notifications/email` |
| Receive reference ID in response | Compatible | Included in 202 response |
| Idempotency | Compatible (with adaptation) | Use `Idempotency-Key` + `X-Client-Id` headers; reuse on retry |
| No authentication | Compatible | No auth implemented (current behavior only, not production security approval) |
| Validation errors (4xx) | Compatible | Returns 400 for client errors |
| Retry on 5xx | Worker responsibility | NGW's internal SMTP retry is separate; worker must implement HTTP retry |
| Template-based emails | Requires agreement | Use `PARTNER_ONBOARDING` or add `WELCOME` with agreed variables |
| Configuration (DB, SMTP, port) | Compatible | All externalized via environment variables |
| HTTP timeout | NOT TESTED (worker responsibility) | Worker must configure 5-second client timeout; this was not verified in test scope |

### Required Worker Client Adapter Changes

The worker's client adapter should be updated to:

1. **Change endpoint:**
   ```javascript
   // Before
   POST /emails

   // After
   POST /api/v1/notifications/email
   ```

2. **Transform request body:**
   ```javascript
   // Worker format -> NGW format
   {
     externalRef: "TEST001",
     to: "user@example.com",
     template: "WELCOME",
     params: {name: "John"}
   }
   ->
   {
     notificationType: "PARTNER_ONBOARDING",  // or add WELCOME template
     recipients: {
       to: ["user@example.com"],
       cc: [],
       bcc: []
     },
     templateData: {
       partnerName: "ABC",  // map params accordingly
       contactName: "John",
       partnerId: "TEST001"
     },
     referenceId: "TEST001"
   }
   ```

3. **Add idempotency headers:**
   ```javascript
   headers: {
     "Idempotency-Key": "<unique-key>",
     "X-Client-Id": "worker-service"
   }
   ```
   **Important:** When retrying a request, reuse the same `Idempotency-Key` and `X-Client-Id` headers.

4. **Configure client timeout:**
   ```javascript
   timeout: 5000  // 5 seconds (worker responsibility)
   ```

5. **Parse response:**
   ```javascript
   // Extract referenceId from response
   const referenceId = response.data.referenceId;
   const notificationId = response.data.notificationId;
   ```

6. **Implement HTTP retry logic:**
   ```javascript
   // Worker must implement retry for 5xx responses or timeouts
   // NGW's internal SMTP retry is separate from this
   ```

---

## Recommendations for the Team Leader

### 1. Immediate Action: Update Worker Client Adapter

The worker service should update its client adapter to call NGW's actual API endpoints with the correct request format. This is a client-side integration task and does not require changes to NGW.

### 2. Template Decision

Determine whether:
- The worker should use the existing `PARTNER_ONBOARDING` template with variable mapping, OR
- A new `WELCOME` template should be added to NGW

If `WELCOME` is required, provide the template subject and body content with agreed variables (customerName, userId, orderId) for database migration. Note that `PARTNER_ONBOARDING` is not automatically equivalent to `WELCOME` - the template variables and content must be agreed upon.

### 3. API Contract Alignment

If the team decides that NGW should support the worker's proposed API format directly, this would require:
- Adding a new controller endpoint `POST /emails`
- Creating a new DTO for the worker format
- Adding a transformation layer to map worker format to NGW format
- Maintaining two parallel APIs (not recommended for long-term)

**Recommendation:** Keep a single NGW API and have the worker adapt. This follows the principle of a single source of truth for the API contract.

### 4. Authentication Timeline

NGW currently has no authentication implemented. If service-to-service authentication is required, this should be prioritized as a separate security initiative following CMP standards. The behavior for 3xx, 401, and 403 responses has not been verified as a worker integration contract.

### 5. Documentation Update

Update the worker service documentation to reflect the actual NGW API contract rather than the proposed format.

### 6. Worker-Side Responsibilities

The following are worker-side integration responsibilities that must be implemented:
- Configure 5-second HTTP timeout on the client side
- Implement HTTP retry logic for 5xx responses or timeouts
- Reuse the same `Idempotency-Key` and `X-Client-Id` headers when retrying requests
- Map template variables appropriately (or agree on new template content)

---

## Appendix: Test Evidence

### Test Files
- `src/test/java/com/cmp/ngw/api/NotificationApiIntegrationTest.java` - 22 tests
- `src/test/java/com/cmp/ngw/api/WorkerCompatibilityTest.java` - 7 tests (added)
- `src/test/java/com/cmp/ngw/application/service/NotificationServiceTest.java` - 9 tests
- `src/test/java/com/cmp/ngw/application/service/NotificationDeliveryServiceTest.java` - 22 tests
- `src/test/java/com/cmp/ngw/infrastructure/email/smtp/SmtpEmailProviderTest.java` - 11 tests
- Plus 45 additional tests across other test classes

### Key Test Results

**Idempotency Test:**
```java
@Test
void ngwIdempotencyViaHeaders_works() throws Exception {
    // First request
    mockMvc.perform(post("/api/v1/notifications/email")
            .header("Idempotency-Key", "worker-key-1")
            .header("X-Client-Id", "worker-service")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isAccepted());

    // Duplicate request with same headers
    mockMvc.perform(post("/api/v1/notifications/email")
            .header("Idempotency-Key", "worker-key-1")
            .header("X-Client-Id", "worker-service")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.notificationId").value(firstId))
        .andExpect(jsonPath("$.message").value("Duplicate request - returning existing notification"));
}
```

**Response with ReferenceId Test:**
```java
@Test
void ngwResponse_includesReferenceId() throws Exception {
    mockMvc.perform(post("/api/v1/notifications/email")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.referenceId").value("WORKER-REF-001"))
        .andExpect(jsonPath("$.notificationId").exists())
        .andExpect(jsonPath("$.status").value("PENDING"));
}
```

**No Authentication Test:**
```java
@Test
void noAuthenticationRequired_currentNgwBehavior() throws Exception {
    mockMvc.perform(post("/api/v1/notifications/email")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isAccepted());
}
```
*Note: This reflects current NGW behavior only and is not production security approval.*

---

**Report End**
