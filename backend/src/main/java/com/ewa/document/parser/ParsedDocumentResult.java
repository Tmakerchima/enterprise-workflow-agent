package com.ewa.document.parser;

import java.util.Map;

public record ParsedDocumentResult(
        boolean parseSuccess,
        boolean corrupted,
        String errorMessage,
        String extractedText,
        Integer pageCount,
        Integer sheetCount,
        Integer rowCount,
        Integer imageWidth,
        Integer imageHeight,
        String detectedPeriod,
        Map<String, Object> metadata
) {
    public static ParsedDocumentResult corrupted(String errorMessage, Map<String, Object> metadata) {
        return new ParsedDocumentResult(
                false,
                true,
                errorMessage,
                "",
                null,
                null,
                null,
                null,
                null,
                null,
                metadata
        );
    }
}
