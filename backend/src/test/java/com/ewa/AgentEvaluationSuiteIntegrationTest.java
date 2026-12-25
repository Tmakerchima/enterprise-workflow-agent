package com.ewa;

import com.ewa.dto.AuthDtos;
import com.ewa.dto.EvaluationDtos;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AgentEvaluationSuiteIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void allEightAgentEvaluationScenariosPassEndToEnd() throws Exception {
        String token = loginAndGetToken("admin", "Admin@123");

        mockMvc.perform(get("/api/v1/evaluation/scenarios")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8));

        MvcResult runResult = mockMvc.perform(post("/api/v1/evaluation/run")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andReturn();

        EvaluationDtos.EvaluationRunReportDto report = objectMapper.readValue(
                runResult.getResponse().getContentAsString(),
                EvaluationDtos.EvaluationRunReportDto.class
        );

        assertThat(report.totalScenarios()).isEqualTo(8);
        assertThat(report.passedScenarios()).isEqualTo(8);
        assertThat(report.failedScenarios()).isEqualTo(0);
        assertThat(report.passRate()).isEqualTo(1.0);
        assertThat(report.hitlGuardrailCompliant()).isTrue();
        assertThat(report.duplicatePreventionCompliant()).isTrue();
        assertThat(report.failureRecoveryCompliant()).isTrue();
        assertThat(report.results()).hasSize(8);
        assertThat(report.results()).allSatisfy(r -> {
            assertThat(r.passed()).as("Scenario %s failed: %s", r.scenarioId(), r.errorMessage()).isTrue();
            assertThat(r.assertions()).isNotEmpty();
        });
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AuthDtos.LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn();
        AuthDtos.LoginResponse resp = objectMapper.readValue(
                result.getResponse().getContentAsString(), AuthDtos.LoginResponse.class);
        return resp.accessToken();
    }
}
