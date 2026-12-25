package com.ewa.domain.enums;

public enum TaskExecutionStatus {
    PENDING,
    RUNNING,
    WAITING_HUMAN,
    WAITING_CLIENT,
    COMPLETED,
    REJECTED,
    FAILED,
    CANCELLED
}
