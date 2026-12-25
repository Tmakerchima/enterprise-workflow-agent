package com.ewa.dto;

import java.time.Instant;
import java.util.List;

public final class EvaluationDtos {

    private EvaluationDtos() {
    }

    public record EvaluationScenarioDto(
            String id,
            String name,
            String category,
            String description
    ) {
    }

    public record EvaluationRunRequest(
            List<String> scenarioIds
    ) {
    }

    public record EvaluationScenarioResultDto(
            String scenarioId,
            String name,
            String category,
            boolean passed,
            long durationMs,
            String expectedOutcome,
            String actualOutcome,
            List<String> assertions,
            String errorMessage
    ) {
    }

    public record EvaluationRunReportDto(
            String runId,
            Instant executedAt,
            int totalScenarios,
            int passedScenarios,
            int failedScenarios,
            double passRate,
            boolean hitlGuardrailCompliant,
            boolean duplicatePreventionCompliant,
            boolean failureRecoveryCompliant,
            long totalDurationMs,
            List<EvaluationScenarioResultDto> results
    ) {
    }
}
