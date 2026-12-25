package com.ewa.dto;

import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class DashboardDtos {

    private DashboardDtos() {
    }

    public record DashboardPendingApprovalDto(
            String id,
            ApprovalType type,
            ApprovalStatus status,
            String taskId,
            String customerId,
            String customerName,
            String billingPeriod,
            String title,
            Instant createdAt
    ) {
    }

    public record DashboardRecentTaskDto(
            String id,
            String title,
            String customerId,
            String customerCode,
            String customerName,
            String billingPeriod,
            WorkflowState currentState,
            TaskExecutionStatus executionStatus,
            int cycleNumber,
            int retryCount,
            long totalDurationMs,
            Instant updatedAt
    ) {
    }

    public record DashboardStatsDto(
            long totalTasks,
            long runningTasks,
            long waitingHumanTasks,
            long waitingClientTasks,
            long pendingApprovalCount,
            long completedTasks,
            long failedTasks,
            long avgDurationMs,
            long totalCustomers,
            long totalDocuments,
            long manualReviewDocuments,
            Map<String, Long> stateBreakdown,
            List<DashboardPendingApprovalDto> pendingApprovals,
            List<DashboardRecentTaskDto> recentTasks
    ) {
    }
}
