package com.ewa.document.parser;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
public class PdfDocumentParser implements DocumentParser {

    @Override
    public Set<String> supportedExtensions() {
        return Set.of("pdf");
    }

    @Override
    public ParsedDocumentResult parse(Path filePath, String originalFilename) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("parser", "Apache PDFBox");
        try {
            long size = Files.size(filePath);
            meta.put("fileSizeBytes", size);
            if (size == 0) {
                return ParsedDocumentResult.corrupted("PDF file is empty (0 bytes)", meta);
            }
            try (PDDocument doc = Loader.loadPDF(filePath.toFile())) {
                int pages = doc.getNumberOfPages();
                meta.put("pageCount", pages);
                if (pages <= 0) {
                    return ParsedDocumentResult.corrupted("PDF contains zero pages", meta);
                }
                PDFTextStripper stripper = new PDFTextStripper();
                String text = stripper.getText(doc);
                String trimmed = text == null ? "" : text.trim();
                if (trimmed.length() > 16000) {
                    trimmed = trimmed.substring(0, 16000);
                }
                meta.put("extractedLength", trimmed.length());
                String period = PeriodExtractor.extractPeriod(trimmed, originalFilename);
                return new ParsedDocumentResult(
                        true,
                        false,
                        null,
                        trimmed,
                        pages,
                        null,
                        null,
                        null,
                        null,
                        period,
                        meta
                );
            }
        } catch (Exception ex) {
            meta.put("exceptionType", ex.getClass().getSimpleName());
            return ParsedDocumentResult.corrupted("Failed to parse PDF: " + ex.getMessage(), meta);
        }
    }
}
