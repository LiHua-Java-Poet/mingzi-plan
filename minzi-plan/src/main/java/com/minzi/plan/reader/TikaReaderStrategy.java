package com.minzi.plan.reader;

import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class TikaReaderStrategy implements DocumentReaderStrategy {
    @Override
    public boolean supports(File file) {

        String name = file.getName().toLowerCase();
        return name.endsWith(".doc") || name.endsWith(".docx");
    }

    @Override
    public List<Document> read(File file) throws IOException {
        return readByParagraphAndTable(file);
    }
    /**
     * 按段落 + 表格拆分多个 Document（RAG 推荐）
     * doc 老格式无法精细拆分，返回整条
     */
    public static List<Document> readByParagraphAndTable(File file) throws IOException {
        List<Document> docs = new ArrayList<>();
        String fileName = file.getName();
        String fileType = getFileType(fileName);

        if ("docx".equals(fileType)) {
            try (FileInputStream fis = new FileInputStream(file);
                 XWPFDocument doc = new XWPFDocument(fis)) {
                int idx = 0;
                // 遍历文档元素（段落、表格）
                for (IBodyElement element : doc.getBodyElements()) {
                    String content = null;
                    if (element instanceof XWPFParagraph para) {
                        content = para.getText().trim();
                    } else if (element instanceof XWPFTable table) {
                        content = tableToMarkdown(table);
                    }
                    if (content == null || content.isBlank()) {
                        continue;
                    }
                    Map<String, Object> meta = new HashMap<>();
                    meta.put("source", file.getAbsolutePath());
                    meta.put("fileType", "docx");
                    meta.put("elementIndex", idx++);
                    docs.add(new Document(content, meta));
                }
            }
        } else if ("doc".equals(fileType)) {
            String fullText = extractFullText(file);
            Map<String, Object> meta = new HashMap<>();
            meta.put("source", file.getAbsolutePath());
            meta.put("fileType", "doc");
            docs.add(new Document(fullText, meta));
        }
        return docs;
    }

    private static String extractFullText(File file) throws IOException {
        String fileName = file.getName();
        String type = getFileType(fileName);
        try (FileInputStream fis = new FileInputStream(file)) {
            if ("docx".equals(type)) {
                StringBuilder sb = new StringBuilder();
                try (XWPFDocument doc = new XWPFDocument(fis)) {
                    for (IBodyElement element : doc.getBodyElements()) {
                        if (element instanceof XWPFParagraph para) {
                            sb.append(para.getText()).append("\n");
                        } else if (element instanceof XWPFTable table) {
                            sb.append(tableToMarkdown(table)).append("\n");
                        }
                    }
                }
                return sb.toString();
            } else if ("doc".equals(type)) {
                try (HWPFDocument hwpf = new HWPFDocument(fis);
                     WordExtractor extractor = new WordExtractor(hwpf)) {
                    return extractor.getText();
                }
            }
            throw new IllegalArgumentException("仅支持 doc / docx");
        }
    }

    /**
     * XWPFTable 转 markdown 表格
     */
    private static String tableToMarkdown(XWPFTable table) {
        StringBuilder sb = new StringBuilder();
        for (XWPFTableRow row : table.getRows()) {
            List<String> cellTexts = new ArrayList<>();
            for (XWPFTableCell cell : row.getTableCells()) {
                cellTexts.add(cell.getText().trim());
            }
            sb.append("| ").append(String.join(" | ", cellTexts)).append(" |\n");
        }
        return sb.toString().trim();
    }

    private static String getFileType(String fileName) {
        if (fileName.toLowerCase().endsWith(".docx")) {
            return "docx";
        } else if (fileName.toLowerCase().endsWith(".doc")) {
            return "doc";
        }
        return "unknown";
    }
}
