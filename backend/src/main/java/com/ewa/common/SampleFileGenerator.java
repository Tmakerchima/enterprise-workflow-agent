package com.ewa.common;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Generates genuine physical PDF, XLSX, DOCX, CSV, PNG, and intentionally corrupted PDF files
 * for demo seeding, evaluation suite scenarios, and integration tests.
 */
public final class SampleFileGenerator {

    private SampleFileGenerator() {
    }

    public static byte[] createPdf(List<String> asciiLines) {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(font, 11);
                cs.setLeading(16f);
                cs.newLineAtOffset(50, 740);
                for (String line : asciiLines) {
                    String safe = toAsciiSafe(line);
                    cs.showText(safe);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate sample PDF", ex);
        }
    }

    public static byte[] createCorruptedPdf() {
        return "%PDF-1.7\n%CORRUPTED_BINARY_TRUNCATED_STREAM\n1 0 obj << /Type /Catalog >> endobj\nBROKEN_XREF_EOF"
                .getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] createXlsx(String sheetName, List<List<String>> rows) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(sheetName);
            for (int r = 0; r < rows.size(); r++) {
                Row row = sheet.createRow(r);
                List<String> cols = rows.get(r);
                for (int c = 0; c < cols.size(); c++) {
                    row.createCell(c).setCellValue(cols.get(c));
                }
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate sample XLSX", ex);
        }
    }

    public static byte[] createDocx(List<String> paragraphs) {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (String text : paragraphs) {
                XWPFParagraph p = doc.createParagraph();
                p.createRun().setText(text);
            }
            doc.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate sample DOCX", ex);
        }
    }

    public static byte[] createCsv(List<String> csvLines) {
        String joined = String.join("\n", csvLines) + "\n";
        return joined.getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] createPng(int width, int height, String label) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(new Color(245, 247, 250));
            g.fillRect(0, 0, width, height);
            g.setColor(new Color(51, 65, 85));
            g.drawRect(12, 12, width - 24, height - 24);
            // Draw geometric document scan placeholder lines (always safe in minimal headless containers)
            g.setColor(new Color(148, 163, 184));
            g.fillRect(28, 36, Math.max(40, width - 80), 8);
            g.fillRect(28, 56, Math.max(40, width - 120), 6);
            g.fillRect(28, 72, Math.max(40, width - 96), 6);
            try {
                g.setColor(new Color(51, 65, 85));
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
                g.drawString(toAsciiSafe(label), 28, Math.max(110, height / 2));
            } catch (Throwable ignored) {
                // Minimal JRE without fontconfig still produces a valid PNG scan image
            }
            g.dispose();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate sample PNG", ex);
        }
    }

    private static String toAsciiSafe(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= 32 && ch <= 126) {
                sb.append(ch);
            } else {
                sb.append(' ');
            }
        }
        return sb.toString();
    }
}
