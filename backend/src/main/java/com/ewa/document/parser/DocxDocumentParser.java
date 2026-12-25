package com.ewa.document.parser;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
public class DocxDocumentParser implements DocumentParser {

    @Override
    public Set<String> supportedExtensions() {
        return Set.of("docx");
    }

    @Override
    public ParsedDocumentResult parse(Path filePath, String originalFilename) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("parser", "Apache POI XWPF");
        try {
            long size = Files.size(filePath);
            meta.put("fileSizeBytes", size);
            if (size == 0) {
                return ParsedDocumentResult.corrupted("DOCX file is empty (0 bytes)", meta);
            }
            try (InputStream is = Files.newInputStream(filePath);
                 XWPFDocument document = new XWPFDocument(is)) {
                StringBuilder sb = new StringBuilder();
                int paragraphCount = 0;
                for (XWPFParagraph p : document.getParagraphs()) {
                    String line = p.getText();
                    if (line != null && !line.isBlank()) {
                        sb.append(line.trim()).append('\n');
                        paragraphCount++;
                    }
                }
                int tableCount = 0;
                for (XWPFTable table : document.getTables()) {
                    tableCount++;
                    for (XWPFTableRow row : table.getRows()) {
                        boolean first = true;
                        for (XWPFTableCell cell : row.getTableCells()) {
                            if (!first) {
                                sb.append(" | ");
                            }
                            sb.append(cell.getText() == null ? "" : cell.getText().trim());
                            first = false;
                        }
                        sb.append('\n');
                    }
                }
                String text = sb.toString().trim();
                if (text.length() > 16000) {
                    text = text.substring(0, 16000);
                }
                meta.put("paragraphCount", paragraphCount);
                meta.put("tableCount", tableCount);
                meta.put("extractedLength", text.length());
                String period = PeriodExtractor.extractPeriod(text, originalFilename);
                return new ParsedDocumentResult(
                        true,
                        false,
                        null,
                        text,
                        Math.max(1, paragraphCount / 25 + 1),
                        null,
                        paragraphCount,
                        null,
                        null,
                        period,
                        meta
                );
            }
        } catch (Exception ex) {
            meta.put("exceptionType", ex.getClass().getSimpleName());
            return ParsedDocumentResult.corrupted("Failed to parse DOCX: " + ex.getMessage(), meta);
        }
    }
}
