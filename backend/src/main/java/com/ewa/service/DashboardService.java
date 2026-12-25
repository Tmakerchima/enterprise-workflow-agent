package com.ewa.service;

import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.dto.DashboardDtos;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.DocumentRecordRepository;
import com.ewa.repository.WorkflowTaskRepository;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DashboardService {

    private final WorkflowTaskRepository taskRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final CustomerRepository customerRepository;
    private final DocumentRecordRepository documentRepository;

    public DashboardService(
            WorkflowTaskRepository taskRepository,
            ApprovalRequestRepository approvalRepository,
            CustomerRepository customerRepository,
            DocumentRecordRepository documentRepository
    ) {
        this.taskRepository = taskRepository;
        this.approvalRepository = approvalRepository;
        this.customerRepository = customerRepository;
        this.documentRepository = documentRepository;
    }

    public DashboardDtos.DashboardStatsDto getStats(String organizationId) {
        List<WorkflowTask> allTasks = taskRepository.findByOrganizationIdOrderByUpdatedAtDesc(organizationId);
        Map<String, Customer> customerById = customerRepository.findByOrganizationId(organizationId)
                .stream()
                .collect(Collectors.toMap(Customer::getId, Function.identity(), (a, b) -> a));

        long totalTasks = allTasks.size();
        long runningTasks = allTasks.stream().filter(t -> t.getExecutionStatus() == TaskExecutionStatus.RUNNING).count();
        long waitingHuman = allTasks.stream().filter(t -> t.getExecutionStatus() == TaskExecutionStatus.WAITING_HUMAN).count();
        long waitingClient = allTasks.stream().filter(t -> t.getExecutionStatus() == TaskExecutionStatus.WAITING_CLIENT).count();
        long completedTasks = allTasks.stream().filter(t -> t.getExecutionStatus() == TaskExecutionStatus.COMPLETED).count();
        long failedTasks = allTasks.stream().filter(t -> t.getExecutionStatus() == TaskExecutionStatus.FAILED).count();

        long avgDurationMs = totalTasks == 0 ? 0L : Math.round(
                allTasks.stream().mapToLong(WorkflowTask::getTotalDurationMs).average().orElse(0.0));

        Map<String, Long> stateBreakdown = new LinkedHashMap<>();
        for (WorkflowTask t : allTasks) {
            stateBreakdown.merge(t.getCurrentState().name(), 1L, Long::sum);
        }

        List<ApprovalRequest> pendingList = approvalRepository
                .findByOrganizationIdAndStatusOrderByCreatedAtDesc(organizationId, ApprovalStatus.PENDING);

        List<DashboardDtos.DashboardPendingApprovalDto> pendingDtos = pendingList.stream()
                .limit(10)
                .map(a -> {
                    Customer c = a.getCustomerId() != null ? customerById.get(a.getCustomerId()) : null;
                    return new DashboardDtos.DashboardPendingApprovalDto(
                            a.getId(),
                            a.getType(),
                            a.getStatus(),
                            a.getTaskId(),
                            a.getCustomerId(),
                            c != null ? c.getName() : null,
                            a.getBillingPeriod(),
                            a.getTitle(),
                            a.getCreatedAt()
                    );
                })
                .toList();

        List<DashboardDtos.DashboardRecentTaskDto> recentDtos = allTasks.stream()
                .limit(10)
                .map(t -> {
                    Customer c = customerById.get(t.getCustomerId());
                    return new DashboardDtos.DashboardRecentTaskDto(
                            t.getId(),
                            t.getTitle(),
                            t.getCustomerId(),
                            c != null ? c.getCode() : null,
                            c != null ? c.getName() : null,
                            t.getBillingPeriod(),
                            t.getCurrentState(),
                            t.getExecutionStatus(),
                            t.getCycleNumber(),
                            t.getRetryCount(),
                            t.getTotalDurationMs(),
                            t.getUpdatedAt()
                    );
                })
                .toList();

        long totalCustomers = customerById.size();
        long totalDocuments = documentRepository.countByOrganizationId(organizationId);
        long manualReviewDocs = documentRepository.countByOrganizationIdAndStatus(
                organizationId, DocumentStatus.MANUAL_REVIEW_REQUIRED);

        return new DashboardDtos.DashboardStatsDto(
                totalTasks,
                runningTasks,
                waitingHuman,
                waitingClient,
                pendingList.size(),
                completedTasks,
                failedTasks,
                avgDurationMs,
                totalCustomers,
                totalDocuments,
                manualReviewDocs,
                stateBreakdown,
                pendingDtos,
                recentDtos
        );
    }
}
