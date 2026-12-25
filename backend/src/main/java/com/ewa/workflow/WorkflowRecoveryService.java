package com.ewa.workflow;

import com.ewa.config.AppProperties;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.repository.WorkflowTaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Scans for interrupted RUNNING workflow tasks on JVM startup
 * (both before HTTP traffic opens and idempotently on ApplicationReadyEvent)
 * and resumes them safely using persisted state and idempotency records.
 */
@Service
public class WorkflowRecoveryService implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(WorkflowRecoveryService.class);

    private final WorkflowTaskRepository taskRepository;
    private final WorkflowEngineService workflowEngineService;
    private final AppProperties appProperties;

    public WorkflowRecoveryService(
            WorkflowTaskRepository taskRepository,
            WorkflowEngineService workflowEngineService,
            AppProperties appProperties
    ) {
        this.taskRepository = taskRepository;
        this.workflowEngineService = workflowEngineService;
        this.appProperties = appProperties;
    }

    @Override
    public void afterSingletonsInstantiated() {
        runRecoveryIfEnabled();
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(20)
    public void onApplicationReady() {
        runRecoveryIfEnabled();
    }

    private void runRecoveryIfEnabled() {
        if (!appProperties.getWorkflow().isRecoveryEnabled()) {
            return;
        }
        int recovered = recoverInterruptedTasks();
        if (recovered > 0) {
            log.info("WorkflowRecoveryService recovered {} interrupted workflow task(s) on startup", recovered);
        }
    }

    public int recoverInterruptedTasks() {
        List<WorkflowTask> interrupted = taskRepository.findByExecutionStatus(TaskExecutionStatus.RUNNING);
        int count = 0;
        for (WorkflowTask task : interrupted) {
            try {
                log.info("Recovering interrupted workflow task {} (org={}, state={}, cycle={})",
                        task.getId(), task.getOrganizationId(), task.getCurrentState(), task.getCycleNumber());
                workflowEngineService.resumeTask(
                        task.getOrganizationId(),
                        task.getId(),
                        "system-recovery",
                        "SYSTEM"
                );
                count++;
            } catch (Exception ex) {
                log.error("Failed to recover interrupted task {}: {}", task.getId(), ex.getMessage(), ex);
            }
        }
        return count;
    }
}
