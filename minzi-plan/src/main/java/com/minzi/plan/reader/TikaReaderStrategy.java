package com.minzi.plan.reader;

import com.minzi.plan.middleware.ImageDescriptionService;
import com.minzi.plan.model.ExtractedImage;
import com.minzi.plan.service.OSSService;
import jakarta.annotation.Resource;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.util.IOUtils;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@Service
public class TikaReaderStrategy implements DocumentReaderStrategy {

    @Resource
    private OSSService ossService;

    @Resource
    private ImageDescriptionService imageDescriptionService;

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
     * 按段落 + 表格拆分多个 Document。
     * 同时提取段落、表格中的图片，上传 OSS 并生成图片描述。
     */
    public List<Document> readByParagraphAndTable(File file) throws IOException {
        List<Document> docs = new ArrayList<>();
        String fileName = file.getName();
        String fileType = getFileType(fileName);

        if ("docx".equals(fileType)) {
            try (FileInputStream fis = new FileInputStream(file);
                 XWPFDocument doc = new XWPFDocument(fis)) {

                int elementIndex = 0;

                for (IBodyElement element : doc.getBodyElements()) {
                    String content = null;
                    List<ExtractedImage> images = new ArrayList<>();

                    if (element instanceof XWPFParagraph para) {
                        content = para.getText().trim();
                        images = extractImagesFromParagraph(para, file, elementIndex);
                    } else if (element instanceof XWPFTable table) {
                        content = tableToMarkdown(table);
                        images = extractImagesFromTable(table, file, elementIndex);
                    }

                    // 文本和图片都为空时跳过
                    if ((content == null || content.isBlank()) && images.isEmpty()) {
                        elementIndex++;
                        continue;
                    }

                    Map<String, Object> meta = new HashMap<>();
                    meta.put("source", file.getAbsolutePath());
                    meta.put("fileType", "docx");
                    meta.put("elementIndex", elementIndex);

                    // 文本内容
                    if (content != null && !content.isBlank()) {
                        docs.add(new Document(content, meta));
                    }

                    // 图片单独生成 Document，供视觉模型生成描述
                    for (ExtractedImage image : images) {
                        String description = imageDescriptionService.describe(image);

                        Map<String, Object> imageMeta = new HashMap<>(meta);
                        imageMeta.put("type", "image");
                        imageMeta.put("imageName", image.getFileName());
                        imageMeta.put("imageUrl", image.getUrl());
                        imageMeta.put("contentType", image.getContentType());
                        imageMeta.put("imageSize", image.getSize());
                        imageMeta.put("imageIndex", image.getImageIndex());

                        docs.add(new Document(description, imageMeta));
                    }

                    elementIndex++;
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

    /**
     * 提取段落中的图片。
     */
    private List<ExtractedImage> extractImagesFromParagraph(
            XWPFParagraph paragraph,
            File sourceFile,
            int elementIndex) throws IOException {

        List<ExtractedImage> images = new ArrayList<>();

        for (XWPFRun run : paragraph.getRuns()) {
            for (XWPFPicture picture : run.getEmbeddedPictures()) {
                ExtractedImage image = uploadImage(
                        picture.getPictureData(),
                        sourceFile,
                        elementIndex,
                        images.size()
                );
                images.add(image);
            }
        }

        return images;
    }

    /**
     * 提取表格单元格中的图片。
     */
    private List<ExtractedImage> extractImagesFromTable(
            XWPFTable table,
            File sourceFile,
            int elementIndex) throws IOException {

        List<ExtractedImage> images = new ArrayList<>();

        for (XWPFTableRow row : table.getRows()) {
            for (XWPFTableCell cell : row.getTableCells()) {
                for (XWPFParagraph paragraph : cell.getParagraphs()) {
                    for (XWPFRun run : paragraph.getRuns()) {
                        for (XWPFPicture picture : run.getEmbeddedPictures()) {
                            ExtractedImage image = uploadImage(
                                    picture.getPictureData(),
                                    sourceFile,
                                    elementIndex,
                                    images.size()
                            );
                            images.add(image);
                        }
                    }
                }
            }
        }

        return images;
    }

    /**
     * 提取图片字节、生成临时文件并上传 OSS。
     */
    private ExtractedImage uploadImage(
            XWPFPictureData pictureData,
            File sourceFile,
            int elementIndex,
            int imageIndex) throws IOException {

        byte[] data = IOUtils.toByteArray(pictureData.getPackagePart().getInputStream());

        String extension = pictureData.suggestFileExtension();
        if (extension == null || extension.isBlank()) {
            extension = "png";
        }

        String baseName = sourceFile.getName().replaceAll("\\.[^.]+$", "");
        String safeBaseName = baseName.replaceAll("[^a-zA-Z0-9\\u4e00-\\u9fa5_-]", "_");

        String fileName = String.format(
                "%s_%04d_%02d.%s",
                safeBaseName,
                elementIndex,
                imageIndex,
                extension
        );

        String contentType = pictureData.getPackagePart().getContentType();
        if (contentType == null || contentType.isBlank()) {
            contentType = "image/" + extension;
        }

        // 先写入临时文件，再调用 ossService.uploadFile(File)
        Path tempImagePath = Files.createTempFile("docx-image-", "." + extension);

        try {
            Files.write(tempImagePath, data);

            File tempImageFile = tempImagePath.toFile();
            String url = ossService.uploadFile(tempImageFile);

            return new ExtractedImage(
                    fileName,
                    url,
                    contentType,
                    data.length,
                    data,
                    Base64.getEncoder().encodeToString(data),
                    imageIndex
            );
        } finally {
            // 上传完成后删除临时文件
            Files.deleteIfExists(tempImagePath);
        }
    }

    private String extractFullText(File file) throws IOException {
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
     * XWPFTable 转 Markdown 表格。
     */
    private String tableToMarkdown(XWPFTable table) {
        StringBuilder sb = new StringBuilder();

        for (XWPFTableRow row : table.getRows()) {
            List<String> cellTexts = new ArrayList<>();

            for (XWPFTableCell cell : row.getTableCells()) {
                String cellText = cell.getText()
                        .replace("\n", "<br>")
                        .replace("|", "\\|")
                        .trim();
                cellTexts.add(cellText);
            }

            sb.append("| ").append(String.join(" | ", cellTexts)).append(" |\n");
        }

        return sb.toString().trim();
    }

    private String getFileType(String fileName) {
        if (fileName.toLowerCase().endsWith(".docx")) {
            return "docx";
        } else if (fileName.toLowerCase().endsWith(".doc")) {
            return "doc";
        }
        return "unknown";
    }
}
