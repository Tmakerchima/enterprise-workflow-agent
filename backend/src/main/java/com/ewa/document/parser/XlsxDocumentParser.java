package com.ewa.document.parser;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class XlsxDocumentParser implements DocumentParser {

    @Override
    public Set<String> supportedExtensions() {
        return Set.of("xlsx");
    }

    @Override
    public ParsedDocumentResult parse(Path filePath, String originalFilename) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("parser", "Apache POI XSSF");
        try {
            long size = Files.size(filePath);
            meta.put("fileSizeBytes", size);
            if (size == 0) {
                return ParsedDocumentResult.corrupted("XLSX file is empty (0 bytes)", meta);
            }
            try (InputStream is = Files.newInputStream(filePath);
                 XSSFWorkbook workbook = new XSSFWorkbook(is)) {
                int sheetCount = workbook.getNumberOfSheets();
                if (sheetCount <= 0) {
                    return ParsedDocumentResult.corrupted("XLSX workbook has no sheets", meta);
                }
                DataFormatter formatter = new DataFormatter();
                StringBuilder sb = new StringBuilder();
                List<String> sheetNames = new ArrayList<>();
                int totalRows = 0;
                for (int s = 0; s < sheetCount; s++) {
                    Sheet sheet = workbook.getSheetAt(s);
                    sheetNames.add(sheet.getSheetName());
                    sb.append("[Sheet: ").append(sheet.getSheetName()).append("]\n");
                    int rowsRead = 0;
                    for (Row row : sheet) {
                        totalRows++;
                        if (rowsRead < 100 && sb.length() < 16000) {
                            StringBuilder rowBuf = new StringBuilder();
                            boolean hasValue = false;
                            for (Cell cell : row) {
                                String val = formatter.formatCellValue(cell);
                                if (!rowBuf.isEmpty()) {
                                    rowBuf.append(" | ");
                                }
                                rowBuf.append(val);
                                if (!val.isBlank()) {
                                    hasValue = true;
                                }
                            }
                            if (hasValue) {
                                sb.append(rowBuf).append('\n');
                                rowsRead++;
                            }
                        }
                    }
                }
                String text = sb.toString().trim();
                if (text.length() > 16000) {
                    text = text.substring(0, 16000);
                }
                meta.put("sheetCount", sheetCount);
                meta.put("sheetNames", sheetNames);
                meta.put("rowCount", totalRows);
                meta.put("extractedLength", text.length());
                String period = PeriodExtractor.extractPeriod(text, originalFilename);
                return new ParsedDocumentResult(
                        true,
                        false,
                        null,
                        text,
                        null,
                        sheetCount,
                        totalRows,
                        null,
                        null,
                        period,
                        meta
                );
            }
        } catch (Exception ex) {
            meta.put("exceptionType", ex.getClass().getSimpleName());
            return ParsedDocumentResult.corrupted("Failed to parse XLSX: " + ex.getMessage(), meta);
        }
    }
}
