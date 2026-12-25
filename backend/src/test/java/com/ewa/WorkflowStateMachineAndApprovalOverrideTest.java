package com.ewa;

import com.ewa.common.ApiException;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.ApprovalDtos;
import com.ewa.dto.AuthDtos;
import com.ewa.dto.WorkflowDtos;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.DocumentRecordRepository;
import com.ewa.seed.DemoDataSeeder;
import com.ewa.workflow.WorkflowStateMachine;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowStateMachineAndApprovalOverrideTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private WorkflowStateMachine stateMachine;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private DocumentRecordRepository documentRepository;
    @Autowired
    private DemoDataSeeder demoDataSeeder;

    @Test
    void stateMachineEnforcesAllowedAndDisallowedTransitions() {
        assertThat(stateMachine.canTransition(WorkflowState.START, WorkflowState.LOAD_CUSTOMER)).isTrue();
        assertThat(stateMachine.canTransition(WorkflowState.VALIDATE_COMPLETENESS, WorkflowState.HUMAN_APPROVAL)).isTrue();
        assertThat(stateMachine.canTransition(WorkflowState.HUMAN_APPROVAL, WorkflowState.COMPLETED)).isTrue();

        // Illegal shortcut directly from VALIDATE_COMPLETENESS to COMPLETED must be blocked
        assertThat(stateMachine.canTransition(WorkflowState.VALIDATE_COMPLETENESS, WorkflowState.COMPLETED)).isFalse();
        assertThatThrownBy(() -> stateMachine.assertValidTransition(WorkflowState.VALIDATE_COMPLETENESS, WorkflowState.COMPLETED))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Illegal workflow state transition");
    }

    @Test
    void approvalRejectionAndStatusOverrideAndObservabilityAndDocumentDownloadWork() throws Exception {
        AuthDtos.LoginResponse admin = login("admin", "Admin@123");
        String token = admin.accessToken();
        Customer clientA = customerRepository.findByOrganizationIdAndCode(admin.user().organizationId(), "CLIENT-A").orElseThrow();

        // Create and run a fresh task for CLIENT-A -> pauses at HUMAN_APPROVAL
        MvcResult createRes = mockMvc.perform(post("/api/v1/tasks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new WorkflowDtos.CreateTaskRequest(
                                clientA.getId(), "2026-12", "Rejection & Override Test Task", true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentState").value("HUMAN_APPROVAL"))
                .andReturn();
        WorkflowDtos.WorkflowTaskDetailDto task = objectMapper.readValue(
                createRes.getResponse().getContentAsString(), WorkflowDtos.WorkflowTaskDetailDto.class);

        // Verify document preview & binary download work for first document
        String docId = task.documents().get(0).id();
        mockMvc.perform(get("/api/v1/documents/" + docId + "/preview").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extractedText").isNotEmpty());
        mockMvc.perform(get("/api/v1/documents/" + docId + "/download").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().exists("Content-Disposition"));

        // Verify ephemeral-disk resilience: deleting a demo physical file and re-running seeder recreates it cleanly
        DocumentRecord docRec = documentRepository.findById(docId).orElseThrow();
        Path diskFile = Paths.get(docRec.getStoragePath());
        Files.deleteIfExists(diskFile);
        assertThat(Files.exists(diskFile)).isFalse();
        demoDataSeeder.seedOnStartup();
        assertThat(Files.exists(diskFile)).isTrue();
        mockMvc.perform(get("/api/v1/documents/" + docId + "/download").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // Reject the pending approval -> task transitions to APPROVAL_REJECTED
        ApprovalDtos.ApprovalRequestDto pending = task.approvals().stream()
                .filter(a -> a.status() == ApprovalStatus.PENDING)
                .findFirst().orElseThrow();
        mockMvc.perform(post("/api/v1/approvals/" + pending.id() + "/reject")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"Need phone verification first\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskState").value("APPROVAL_REJECTED"))
                .andExpect(jsonPath("$.taskExecutionStatus").value("REJECTED"));

        // Request TASK_STATUS_OVERRIDE -> 202 Accepted -> approve -> task becomes CANCELLED
        MvcResult overrideRes = mockMvc.perform(post("/api/v1/tasks/" + task.id() + "/request-status-override")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetState\":\"CANCELLED\",\"reason\":\"Client deferred filing\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.type").value(ApprovalType.TASK_STATUS_OVERRIDE.name()))
                .andReturn();
        ApprovalDtos.ApprovalRequestDto overrideApproval = objectMapper.readValue(
                overrideRes.getResponse().getContentAsString(), ApprovalDtos.ApprovalRequestDto.class);

        mockMvc.perform(post("/api/v1/approvals/" + overrideApproval.id() + "/approve")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"Confirmed cancellation\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskState").value("CANCELLED"))
                .andExpect(jsonPath("$.taskExecutionStatus").value("CANCELLED"));

        // Verify observability logs, notifications, and runtime settings endpoints
        mockMvc.perform(get("/api/v1/logs/steps").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThan(0)));
        mockMvc.perform(get("/api/v1/logs/tools").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThan(0)));
        mockMvc.perform(get("/api/v1/logs/llm").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThan(0)));
        mockMvc.perform(get("/api/v1/logs/audit").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThan(0)));
        mockMvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThan(0)));
        mockMvc.perform(get("/api/v1/settings/runtime").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.llmEffectiveMode").value("demo"))
                .andExpect(jsonPath("$.llmModelName").value("demo-deterministic-v1"))
                .andExpect(jsonPath("$.notificationAdapterMode").value("DEMO_PERSISTED"))
                .andExpect(jsonPath("$.notificationSimulated").value(true));
    }

    private AuthDtos.LoginResponse login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AuthDtos.LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthDtos.LoginResponse.class);
    }
}
