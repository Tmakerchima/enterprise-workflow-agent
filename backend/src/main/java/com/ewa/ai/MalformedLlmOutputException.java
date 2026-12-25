package com.ewa.ai;

public class MalformedLlmOutputException extends RuntimeException {

    private final String rawOutput;

    public MalformedLlmOutputException(String message, String rawOutput) {
        super(message);
        this.rawOutput = rawOutput;
    }

    public MalformedLlmOutputException(String message, String rawOutput, Throwable cause) {
        super(message, cause);
        this.rawOutput = rawOutput;
    }

    public String getRawOutput() {
        return rawOutput;
    }
}
