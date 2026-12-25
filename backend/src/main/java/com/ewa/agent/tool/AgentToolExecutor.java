package com.ewa.agent.tool;

import com.ewa.common.ApiException;
import com.ewa.common.ApprovalRequiredException;
import com.ewa.common.JsonUtils;
import com.ewa.domain.entity.ToolCallLog;
import com.ewa.domain.enums.ToolCallStatus;
import com.ewa.repository.ToolCallLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AgentToolExecutor {

    private static final Logger log = LoggerFactory.getLogger(AgentToolExecutor.class);

    private final Map<String, AgentTool<?, ?>> toolsByName = new LinkedHashMap<>();
    private final ToolCallLogRepository toolCallLogRepository;
    private final JsonUtils jsonUtils;

    public AgentToolExecutor(
            List<AgentTool<?, ?>> tools,
            ToolCallLogRepository toolCallLogRepository,
            JsonUtils jsonUtils
    ) {
        for (AgentTool<?, ?> tool : tools) {
            toolsByName.put(tool.name(), tool);
        }
        this.toolCallLogRepository = toolCallLogRepository;
        this.jsonUtils = jsonUtils;
    }

    public <I, O> O execute(AgentTool<I, O> tool, ToolExecutionContext context, I input) {
        long start = System.currentTimeMillis();
        String inputJson = jsonUtils.toJson(input);
        try {
            tool.validateInput(input);
            O output = tool.execute(context, input);
            long duration = Math.max(1L, System.currentTimeMillis() - start);
            persistLog(context, tool.name(), ToolCallStatus.SUCCEEDED, inputJson, jsonUtils.toJson(output), null, duration);
            return output;
        } catch (ApprovalRequiredException ex) {
            long duration = Math.max(1L, System.currentTimeMillis() - start);
            log.warn("HITL Policy blocked tool {} on task {}: {}", tool.name(), context.taskId(), ex.getMessage());
            persistLog(context, tool.name(), ToolCallStatus.BLOCKED_BY_POLICY, inputJson, null, ex.getMessage(), duration);
            throw ex;
        } catch (ApiException ex) {
            long duration = Math.max(1L, System.currentTimeMillis() - start);
            ToolCallStatus status = ex.getStatus().value() == 403
                    ? ToolCallStatus.BLOCKED_BY_POLICY : ToolCallStatus.FAILED;
            persistLog(context, tool.name(), status, inputJson, null, ex.getMessage(), duration);
            throw ex;
        } catch (RuntimeException ex) {
            long duration = Math.max(1L, System.currentTimeMillis() - start);
            persistLog(context, tool.name(), ToolCallStatus.FAILED, inputJson, null, ex.getMessage(), duration);
            throw ex;
        }
    }

    public List<Map<String, String>> listRegisteredTools() {
        return toolsByName.values().stream()
                .map(t -> Map.of(
                        "name", t.name(),
                        "description", t.description(),
                        "inputSchema", t.inputSchemaJson(),
                        "outputSchema", t.outputSchemaJson()
                ))
                .toList();
    }

    private void persistLog(
            ToolExecutionContext ctx,
            String toolName,
            ToolCallStatus status,
            String inputJson,
            String outputJson,
            String errorMessage,
            long durationMs
    ) {
        ToolCallLog entry = new ToolCallLog();
        entry.setOrganizationId(ctx.organizationId());
        entry.setTaskId(ctx.taskId());
        entry.setStepName(ctx.stepName());
        entry.setToolName(toolName);
        entry.setStatus(status);
        entry.setInputJson(truncate(inputJson, 8000));
        entry.setOutputJson(truncate(outputJson, 8000));
        entry.setErrorMessage(errorMessage);
        entry.setDurationMs(durationMs);
        entry.setIdempotencyKey(ctx.idempotencyKey());
        entry.setExecutedBy(ctx.actorUsername() != null ? ctx.actorUsername() : "system-workflow");
        entry.setCreatedAt(Instant.now());
        toolCallLogRepository.save(entry);
    }

    private String truncate(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "...(truncated)";
    }
}
