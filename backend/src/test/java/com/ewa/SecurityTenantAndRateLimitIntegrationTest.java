package com.ewa;

import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.Organization;
import com.ewa.domain.enums.CustomerStatus;
import com.ewa.domain.enums.TaxpayerType;
import com.ewa.dto.AuthDtos;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.OrganizationRepository;
import com.ewa.security.RateLimitFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityTenantAndRateLimitIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private OrganizationRepository organizationRepository;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private RateLimitFilter rateLimitFilter;

    @Test
    void healthIsPublicAndProtectedRoutesRequireValidJwt() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"))
                .andExpect(jsonPath("$.notificationAdapterMode").value("DEMO_PERSISTED"));

        mockMvc.perform(get("/api/v1/tasks"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void rbacAndTenantIsolationAndUploadValidationEnforced() throws Exception {
        String adminToken = loginToken("admin", "Admin@123");
        String operatorToken = loginToken("operator", "Operator@123");
        String accountantToken = loginToken("accountant", "Accountant@123");

        // RBAC: only ADMIN can update system policies
        mockMvc.perform(put("/api/v1/settings/policies")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confidenceThreshold\":0.80}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/settings/policies")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confidenceThreshold\":0.80}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/settings/policies")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confidenceThreshold\":0.75,\"maxStepRetries\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confidenceThreshold").value(0.75))
                .andExpect(jsonPath("$.requireApprovalForClientNotification").value(true))
                .andExpect(jsonPath("$.requireApprovalForFinalCompletion").value(true));

        // Cross-tenant isolation: create another tenant + customer, verify org1 admin gets 404
        Organization otherOrg = new Organization();
        otherOrg.setCode("OTHER-TENANT-" + UUID.randomUUID().toString().substring(0, 6));
        otherOrg.setName("Other Accounting Firm");
        otherOrg.setCreatedAt(Instant.now());
        otherOrg = organizationRepository.save(otherOrg);

        Customer foreignCustomer = new Customer();
        foreignCustomer.setOrganizationId(otherOrg.getId());
        foreignCustomer.setCode("FOREIGN-01");
        foreignCustomer.setName("Foreign Secret Client");
        foreignCustomer.setTaxpayerType(TaxpayerType.GENERAL_TAXPAYER);
        foreignCustomer.setContactName("Secret Contact");
        foreignCustomer.setContactEmail("secret@foreign.example");
        foreignCustomer.setStatus(CustomerStatus.ACTIVE);
        foreignCustomer = customerRepository.save(foreignCustomer);

        mockMvc.perform(get("/api/v1/customers/" + foreignCustomer.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        // File upload extension allowlist enforcement
        Customer clientA = customerRepository.findByOrganizationIdAndCode(
                loginResponse("admin", "Admin@123").user().organizationId(), "CLIENT-A").orElseThrow();
        MockMultipartFile evilExe = new MockMultipartFile(
                "file", "malware.exe", "application/octet-stream", "MZ_BINARY".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(evilExe)
                        .param("customerId", clientA.getId())
                        .param("billingPeriod", "2026-12")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FILE_EXTENSION"));
    }

    @Test
    void rateLimitingReturns429WhenQuotaExceeded() throws Exception {
        String token = loginToken("accountant", "Accountant@123");
        try {
            rateLimitFilter.setOverrideRpm(3);
            for (int i = 0; i < 3; i++) {
                mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk());
            }
            mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
        } finally {
            rateLimitFilter.setOverrideRpm(null);
            rateLimitFilter.clearBuckets();
        }
    }

    private String loginToken(String username, String password) throws Exception {
        return loginResponse(username, password).accessToken();
    }

    private AuthDtos.LoginResponse loginResponse(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AuthDtos.LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthDtos.LoginResponse.class);
    }
}
