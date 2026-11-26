package com.campus.media.ai;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/**
 * 文档类素材的文本抽取：PDF / DOCX / 纯文本。抽取结果既用于 AI 打标，也用于 RAG 检索。
 */
@Component
public class TextExtractor {

    private static final Logger log = LoggerFactory.getLogger(TextExtractor.class);
    private static final int MAX_CHARS = 3000;

    public String extract(String absolutePath, String fileName) {
        String ext = extensionOf(fileName);
        try {
            switch (ext) {
                case "pdf" -> {
                    return truncate(extractPdf(absolutePath));
                }
                case "docx" -> {
                    return truncate(extractDocx(absolutePath));
                }
                case "doc" -> {
                    return truncate(extractDoc(absolutePath));
                }
                case "txt", "md", "csv" -> {
                    return truncate(readText(absolutePath));
                }
                default -> {
                    return "";
                }
            }
        } catch (Exception ex) {
            log.warn("文本抽取失败（{}）：{}", fileName, ex.getMessage());
            return "";
        }
    }

    private String extractPdf(String path) throws Exception {
        try (PDDocument document = PDDocument.load(new File(path))) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setEndPage(Math.min(document.getNumberOfPages(), 10));
            return stripper.getText(document);
        }
    }

    private String extractDocx(String path) throws Exception {
        try (FileInputStream in = new FileInputStream(path);
             XWPFDocument document = new XWPFDocument(in);
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            return extractor.getText();
        }
    }

    /**
     * Word 97-2003（.doc）：走 HWPF + WordExtractor，和 .docx 一样只取正文文本。
     */
    private String extractDoc(String path) throws Exception {
        try (FileInputStream in = new FileInputStream(path);
             HWPFDocument document = new HWPFDocument(in);
             WordExtractor extractor = new WordExtractor(document)) {
            return extractor.getText();
        }
    }

    private String readText(String path) throws Exception {
        byte[] bytes = Files.readAllBytes(new File(path).toPath());
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.contains("\uFFFD")) {
            text = new String(bytes, Charset.forName("GBK"));
        }
        return text;
    }

    private String truncate(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replaceAll("[\\t\\x0B\\f\\r]+", " ").replaceAll("\\n{2,}", "\n").trim();
        return normalized.length() > MAX_CHARS ? normalized.substring(0, MAX_CHARS) : normalized;
    }

    private String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
