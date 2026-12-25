package com.ewa;

import com.ewa.common.SampleFileGenerator;
import com.ewa.document.parser.CsvDocumentParser;
import com.ewa.document.parser.DocxDocumentParser;
import com.ewa.document.parser.ImageDocumentParser;
import com.ewa.document.parser.ParsedDocumentResult;
import com.ewa.document.parser.PdfDocumentParser;
import com.ewa.document.parser.XlsxDocumentParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentParsersTest {

    @TempDir
    Path tempDir;

    @Test
    void pdfParserExtractsTextAndDetectsCorruption() throws Exception {
        PdfDocumentParser parser = new PdfDocumentParser();
        Path validPdf = tempDir.resolve("2026-12_bank_statement.pdf");
        Files.write(validPdf, SampleFileGenerator.createPdf(List.of(
                "BANK STATEMENT",
                "Period: 2026-12",
                "Opening Balance: 100000.00"
        )));

        ParsedDocumentResult ok = parser.parse(validPdf, "2026-12_bank_statement.pdf");
        assertThat(ok.parseSuccess()).isTrue();
        assertThat(ok.corrupted()).isFalse();
        assertThat(ok.pageCount()).isEqualTo(1);
        assertThat(ok.detectedPeriod()).isEqualTo("2026-12");
        assertThat(ok.extractedText()).contains("BANK STATEMENT");

        Path corruptPdf = tempDir.resolve("corrupted.pdf");
        Files.write(corruptPdf, SampleFileGenerator.createCorruptedPdf());
        ParsedDocumentResult bad = parser.parse(corruptPdf, "corrupted.pdf");
        assertThat(bad.parseSuccess()).isFalse();
        assertThat(bad.corrupted()).isTrue();
        assertThat(bad.errorMessage()).isNotBlank();
    }

    @Test
    void docxParserExtractsChineseTextAndDetectsCorruption() throws Exception {
        DocxDocumentParser parser = new DocxDocumentParser();
        Path validDocx = tempDir.resolve("2026-12_payroll.docx");
        Files.write(validDocx, SampleFileGenerator.createDocx(List.of(
                "2026年12月 员工月度工资表",
                "实发工资总额：285,000.00元"
        )));

        ParsedDocumentResult ok = parser.parse(validDocx, "2026-12_payroll.docx");
        assertThat(ok.parseSuccess()).isTrue();
        assertThat(ok.corrupted()).isFalse();
        assertThat(ok.detectedPeriod()).isEqualTo("2026-12");
        assertThat(ok.extractedText()).contains("员工月度工资表");

        Path badDocx = tempDir.resolve("broken.docx");
        Files.write(badDocx, "NOT A ZIP DOCX".getBytes(StandardCharsets.UTF_8));
        ParsedDocumentResult bad = parser.parse(badDocx, "broken.docx");
        assertThat(bad.corrupted()).isTrue();
    }

    @Test
    void xlsxParserExtractsSheetsAndDetectsCorruption() throws Exception {
        XlsxDocumentParser parser = new XlsxDocumentParser();
        Path validXlsx = tempDir.resolve("2026-12_invoice.xlsx");
        Files.write(validXlsx, SampleFileGenerator.createXlsx("发票明细", List.of(
                List.of("账期", "增值税发票号", "金额"),
                List.of("2026-12", "INV-1001", "56000.00")
        )));

        ParsedDocumentResult ok = parser.parse(validXlsx, "2026-12_invoice.xlsx");
        assertThat(ok.parseSuccess()).isTrue();
        assertThat(ok.corrupted()).isFalse();
        assertThat(ok.sheetCount()).isEqualTo(1);
        assertThat(ok.rowCount()).isEqualTo(2);
        assertThat(ok.detectedPeriod()).isEqualTo("2026-12");
        assertThat(ok.extractedText()).contains("INV-1001");

        Path badXlsx = tempDir.resolve("broken.xlsx");
        Files.write(badXlsx, "CORRUPT_XLSX".getBytes(StandardCharsets.UTF_8));
        assertThat(parser.parse(badXlsx, "broken.xlsx").corrupted()).isTrue();
    }

    @Test
    void csvAndImageParsersWorkAndDetectCorruption() throws Exception {
        CsvDocumentParser csvParser = new CsvDocumentParser();
        Path validCsv = tempDir.resolve("2026-12_sales.csv");
        Files.write(validCsv, SampleFileGenerator.createCsv(List.of(
                "账期,订单号,营业收入",
                "2026-12,SO-1,120000"
        )));
        ParsedDocumentResult csvOk = csvParser.parse(validCsv, "2026-12_sales.csv");
        assertThat(csvOk.parseSuccess()).isTrue();
        assertThat(csvOk.rowCount()).isEqualTo(2);
        assertThat(csvOk.detectedPeriod()).isEqualTo("2026-12");

        Path emptyCsv = tempDir.resolve("empty.csv");
        Files.write(emptyCsv, new byte[0]);
        assertThat(csvParser.parse(emptyCsv, "empty.csv").corrupted()).isTrue();

        ImageDocumentParser imgParser = new ImageDocumentParser();
        Path validPng = tempDir.resolve("scan_01.png");
        Files.write(validPng, SampleFileGenerator.createPng(300, 200, "RECEIPT SCAN"));
        ParsedDocumentResult imgOk = imgParser.parse(validPng, "scan_01.png");
        assertThat(imgOk.parseSuccess()).isTrue();
        assertThat(imgOk.imageWidth()).isEqualTo(300);
        assertThat(imgOk.imageHeight()).isEqualTo(200);

        Path badPng = tempDir.resolve("bad.png");
        Files.write(badPng, "NOT_AN_IMAGE".getBytes(StandardCharsets.UTF_8));
        assertThat(imgParser.parse(badPng, "bad.png").corrupted()).isTrue();
    }
}
