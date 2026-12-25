package com.ewa.document.parser;

import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
public class ImageDocumentParser implements DocumentParser {

    @Override
    public Set<String> supportedExtensions() {
        return Set.of("png", "jpg", "jpeg", "webp");
    }

    @Override
    public ParsedDocumentResult parse(Path filePath, String originalFilename) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("parser", "Java ImageIO");
        try {
            long size = Files.size(filePath);
            meta.put("fileSizeBytes", size);
            if (size == 0) {
                return ParsedDocumentResult.corrupted("Image file is empty (0 bytes)", meta);
            }
            BufferedImage image = ImageIO.read(filePath.toFile());
            if (image == null) {
                // Check WebP magic bytes RIFF....WEBP since JDK ImageIO lacks default WebP plugin
                byte[] header = Files.readAllBytes(filePath);
                if (originalFilename != null && originalFilename.toLowerCase().endsWith(".webp")
                        && header.length >= 12
                        && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                        && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
                    meta.put("format", "webp");
                    meta.put("ocrAvailable", false);
                    String period = PeriodExtractor.extractPeriod(originalFilename);
                    return new ParsedDocumentResult(
                            true,
                            false,
                            null,
                            "[Image file: " + originalFilename + ", format=WEBP, size=" + size + " bytes; no embedded text layer]",
                            1,
                            null,
                            null,
                            null,
                            null,
                            period,
                            meta
                    );
                }
                return ParsedDocumentResult.corrupted("Unreadable or corrupted image binary", meta);
            }
            int width = image.getWidth();
            int height = image.getHeight();
            meta.put("width", width);
            meta.put("height", height);
            meta.put("colorModel", image.getColorModel().getColorSpace().getType());
            meta.put("ocrAvailable", false);
            String summary = "[Image scan: " + originalFilename + " (" + width + "x" + height + " px); no embedded OCR text]";
            String period = PeriodExtractor.extractPeriod(originalFilename);
            return new ParsedDocumentResult(
                    true,
                    false,
                    null,
                    summary,
                    1,
                    null,
                    null,
                    width,
                    height,
                    period,
                    meta
            );
        } catch (Exception ex) {
            meta.put("exceptionType", ex.getClass().getSimpleName());
            return ParsedDocumentResult.corrupted("Failed to parse image: " + ex.getMessage(), meta);
        }
    }
}
