package com.ewa.agent.tool;

public record ToolExecutionContext(
        String organizationId,
        String taskId,
        String stepName,
        String actorUsername,
        String actorRole,
        String idempotencyKey
) {
    public ToolExecutionContext withIdempotencyKey(String key) {
        return new ToolExecutionContext(organizationId, taskId, stepName, actorUsername, actorRole, key);
    }
}
