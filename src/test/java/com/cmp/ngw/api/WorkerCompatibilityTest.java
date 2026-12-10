package com.cmp.ngw.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests to verify worker service expectations against actual NGW API.
 * Documents compatibility gaps between worker's proposed contract and NGW implementation.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WorkerCompatibilityTest {

    @Autowired
    private MockMvc mockMvc;

    // Worker expects field names: externalRef, to, template, params
    // NGW expects: notificationType, recipients (to/cc/bcc), templateData, referenceId
    @Test
    void workerRequestBodyFormat_notAcceptedByNgw() throws Exception {
        String workerFormatBody = """
                {
                  "externalRef": "TEST001",
                  "to": "user@example.com",
                  "template": "WELCOME",
                  "params": {"name": "John"}
                }
                """;
        mockMvc.perform(post("/api/v1/notifications/email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(workerFormatBody))
                .andExpect(status().isBadRequest());
    }

    // Worker expects: template = "WELCOME"
    // NGW has: PARTNER_ONBOARDING, USER_CREATED, SIM_ACTIVATION, ORDER_COMPLETED, PASSWORD_RESET
    @Test
    void welcomeTemplate_notSupported() throws Exception {
        String body = """
                {
                  "notificationType": "WELCOME",
                  "recipients": {"to": ["user@example.com"]},
                  "templateData": {"name": "John"}
                }
                """;
        mockMvc.perform(post("/api/v1/notifications/email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bad Request"));
    }

    // Worker expects idempotency via same externalRef field
    // NGW implements idempotency via Idempotency-Key + X-Client-Id headers
    @Test
    void ngwIdempotencyViaHeaders_works() throws Exception {
        String body = """
                {
                  "notificationType": "PARTNER_ONBOARDING",
                  "recipients": {"to": ["admin@example.com"]},
                  "templateData": {"partnerName": "ABC", "contactName": "John", "partnerId": "P1"},
                  "referenceId": "REF001"
                }
                """;

        var first = mockMvc.perform(post("/api/v1/notifications/email")
                        .header("Idempotency-Key", "worker-key-1")
                        .header("X-Client-Id", "worker-service")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andReturn();

        String firstId = com.jayway.jsonpath.JsonPath.read(
                first.getResponse().getContentAsString(), "$.notificationId");

        mockMvc.perform(post("/api/v1/notifications/email")
                        .header("Idempotency-Key", "worker-key-1")
                        .header("X-Client-Id", "worker-service")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.notificationId").value(firstId))
                .andExpect(jsonPath("$.message").value("Duplicate request - returning existing notification"));
    }

    // Worker expects response with referenceId
    // NGW returns notificationId, notificationType, referenceId, status
    @Test
    void ngwResponse_includesReferenceId() throws Exception {
        String body = """
                {
                  "notificationType": "PARTNER_ONBOARDING",
                  "recipients": {"to": ["admin@example.com"]},
                  "templateData": {"partnerName": "ABC", "contactName": "John", "partnerId": "P1"},
                  "referenceId": "WORKER-REF-001"
                }
                """;
        mockMvc.perform(post("/api/v1/notifications/email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.referenceId").value("WORKER-REF-001"))
                .andExpect(jsonPath("$.notificationId").exists())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    // Worker expects no authentication
    // NGW has no authentication implemented (OpenAPI bearerAuth is documentation only)
    @Test
    void noAuthenticationRequired_currentNgwBehavior() throws Exception {
        String body = """
                {
                  "notificationType": "PARTNER_ONBOARDING",
                  "recipients": {"to": ["admin@example.com"]},
                  "templateData": {"partnerName": "ABC", "contactName": "John", "partnerId": "P1"}
                }
                """;
        // No Authorization header - should still work (no auth implemented)
        mockMvc.perform(post("/api/v1/notifications/email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted());
    }

    // NGW returns 400 for validation errors
    @Test
    void validationError_returns400() throws Exception {
        String body = """
                {
                  "notificationType": "INVALID_TYPE",
                  "recipients": {"to": ["admin@example.com"]},
                  "templateData": {}
                }
                """;
        mockMvc.perform(post("/api/v1/notifications/email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    // Invalid UUID in GET endpoint returns 400 (validation error)
    @Test
    void invalidUuid_returns400_validationError() throws Exception {
        mockMvc.perform(get("/api/v1/notifications/invalid-uuid"))
                .andExpect(status().isBadRequest());
    }

}
