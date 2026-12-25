package com.ewa.agent.tool;

public interface AgentTool<I, O> {

    String name();

    String description();

    String inputSchemaJson();

    String outputSchemaJson();

    Class<I> inputType();

    Class<O> outputType();

    void validateInput(I input);

    O execute(ToolExecutionContext context, I input);
}
