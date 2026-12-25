package com.ewa.document.parser;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
public class CsvDocumentParser implements DocumentParser {

    @Override
    public Set<String> supportedExtensions() {
        return Set.of("csv");
    }

    @Override
    public ParsedDocumentResult parse(Path filePath, String originalFilename) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("parser", "Apache Commons CSV");
        try {
            byte[] bytes = Files.readAllBytes(filePath);
            meta.put("fileSizeBytes", bytes.length);
            if (bytes.length == 0) {
                return ParsedDocumentResult.corrupted("CSV file is empty (0 bytes)", meta);
            }
            // Reject obvious binary data disguised as CSV
            int nullBytes = 0;
            for (int i = 0; i < Math.min(bytes.length, 512); i++) {
                if (bytes[i] == 0) {
                    nullBytes++;
                }
            }
            if (nullBytes > 2) {
                return ParsedDocumentResult.corrupted("CSV file contains binary NUL bytes", meta);
            }
            String content = new String(bytes, StandardCharsets.UTF_8);
            if (content.startsWith("\uFEFF")) {
                content = content.substring(1);
            }
            StringBuilder sb = new StringBuilder();
            int rowCount = 0;
            int colCount = 0;
            try (Reader reader = new StringReader(content);
                 CSVParser parser = CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(true).get().parse(reader)) {
                for (CSVRecord record : parser) {
                    rowCount++;
                    colCount = Math.max(colCount, record.size());
                    if (rowCount <= 100 && sb.length() < 16000) {
                        for (int i = 0; i < record.size(); i++) {
                            if (i > 0) {
                                sb.append(" | ");
                            }
                            sb.append(record.get(i));
                        }
                        sb.append('\n');
                    }
                }
            }
            if (rowCount == 0) {
                return ParsedDocumentResult.corrupted("CSV file contains no readable rows", meta);
            }
            String text = sb.toString().trim();
            if (text.length() > 16000) {
                text = text.substring(0, 16000);
            }
            meta.put("rowCount", rowCount);
            meta.put("columnCount", colCount);
            meta.put("extractedLength", text.length());
            String period = PeriodExtractor.extractPeriod(text, originalFilename);
            return new ParsedDocumentResult(
                    true,
                    false,
                    null,
                    text,
                    null,
                    1,
                    rowCount,
                    null,
                    null,
                    period,
                    meta
            );
        } catch (Exception ex) {
            meta.put("exceptionType", ex.getClass().getSimpleName());
            return ParsedDocumentResult.corrupted("Failed to parse CSV: " + ex.getMessage(), meta);
        }
    }
}
