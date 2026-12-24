package com.minzi.plan.common;

import com.alibaba.fastjson.JSONObject;
import com.minzi.plan.config.MinioProp;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import jakarta.annotation.Resource;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.InputStreamResource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.DecimalFormat;
import java.util.Iterator;

@Slf4j
@Component
public class MinioUtils {

    @Resource
    private MinioClient client;
    @Resource
    private MinioProp minioProp;

    @SneakyThrows
    public void createBucket(String bucketName) {
        boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
        if (!exists) client.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
    }

    public JSONObject uploadFile(MultipartFile file, String bucketName) {
        JSONObject res = new JSONObject();
        res.put("code", 0);
        if (file == null || file.getSize() == 0) {
            res.put("msg", "上传文件不能为空");
            return res;
        }
        try {
            createBucket(bucketName);
            String originalFilename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
            int dotIndex = originalFilename.lastIndexOf('.');
            String suffix = dotIndex >= 0 ? originalFilename.substring(dotIndex) : "";
            String fileName = bucketName + "_" + System.currentTimeMillis() + suffix;
            try (InputStream inputStream = file.getInputStream()) {
                client.putObject(PutObjectArgs.builder()
                        .bucket(bucketName)
                        .object(fileName)
                        .stream(inputStream, file.getSize(), -1)
                        .contentType(contentType(file.getContentType()))
                        .build());
            }
            res.put("code", 1);
            res.put("msg", minioProp.getEndpoint() + "/" + bucketName + "/" + fileName);
        } catch (Exception e) {
            log.error("上传文件到 MinIO 失败", e);
            res.put("msg", "上传失败");
        }
        return res;
    }

    public byte[] downloadFile(String filePath) {
        try (GetObjectResponse inputStream = client.getObject(GetObjectArgs.builder().bucket("store").object(filePath).build());
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            inputStream.transferTo(outputStream);
            return outputStream.toByteArray();
        } catch (Exception e) {
            log.error("从 MinIO 下载文件失败：{}", filePath, e);
            return null;
        }
    }

    public InputStreamResource downloadFiles(String filePath) {
        try {
            GetObjectResponse inputStream = client.getObject(GetObjectArgs.builder().bucket("store").object(filePath).build());
            return new InputStreamResource(inputStream);
        } catch (Exception e) {
            log.error("从 MinIO 获取文件流失败：{}", filePath, e);
            return null;
        }
    }

    public int uploadOneFile(MultipartFile file, String fileName) {
        try (InputStream inputStream = file.getInputStream()) {
            client.putObject(PutObjectArgs.builder()
                    .bucket("store")
                    .object(fileName)
                    .stream(inputStream, file.getSize(), -1)
                    .contentType(contentType(file.getContentType()))
                    .build());
            return 1;
        } catch (Exception e) {
            log.error("向 MinIO 上传单个文件失败：{}", fileName, e);
            return 0;
        }
    }

    public int uploadChunkFile(InputStream file, String fileName, String fileType) {
        try (InputStream inputStream = file) {
            client.putObject(PutObjectArgs.builder()
                    .bucket("store")
                    .object(fileName)
                    .stream(inputStream, -1, -1)
                    .contentType(contentType(fileType))
                    .build());
            return 1;
        } catch (Exception e) {
            log.error("向 MinIO 上传分片失败：{}", fileName, e);
            return 0;
        }
    }

    public String saveImageCover(MultipartFile file) {
        try {
            log.info("压缩前大小:{}", getFileSizeInHumanReadable(file.getSize()));
            BufferedImage originalImage = ImageIO.read(file.getInputStream());
            if (originalImage == null) return null;

            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
            if (!writers.hasNext()) return null;
            ImageWriter writer = writers.next();
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(outputStream)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(0.5f);
                writer.write(null, new IIOImage(originalImage, null, null), param);
            } finally {
                writer.dispose();
            }

            String originalFilename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
            int dotIndex = originalFilename.lastIndexOf('.');
            String suffix = dotIndex >= 0 ? originalFilename.substring(dotIndex) : ".jpg";
            String filePath = System.currentTimeMillis() + "_" + suffix;
            try (InputStream inputStream = new ByteArrayInputStream(outputStream.toByteArray())) {
                client.putObject(PutObjectArgs.builder()
                        .bucket("images")
                        .object(filePath)
                        .stream(inputStream, outputStream.size(), -1)
                        .contentType(contentType(file.getContentType()))
                        .build());
            }
            return minioProp.getEndpoint() + "/images/" + filePath;
        } catch (Exception e) {
            log.error("压缩并保存图片失败", e);
            return null;
        }
    }

    public String saveImageCover(InputStream inputStream, String filePath, Float quality, String fileType) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            BufferedImage image = ImageIO.read(inputStream);
            if (image == null) return null;
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
            if (writers.hasNext()) {
                ImageWriter writer = writers.next();
                try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                    writer.setOutput(ios);
                    ImageWriteParam param = writer.getDefaultWriteParam();
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(quality == null ? 0.5f : quality);
                    writer.write(null, new IIOImage(image, null, null), param);
                } finally {
                    writer.dispose();
                }
            }
            try (InputStream compressed = new ByteArrayInputStream(baos.toByteArray())) {
                client.putObject(PutObjectArgs.builder()
                        .bucket("images")
                        .object(filePath)
                        .stream(compressed, baos.size(), -1)
                        .contentType(contentType(fileType))
                        .build());
            }
            return minioProp.getEndpoint() + "/images/" + filePath;
        } catch (Exception e) {
            log.error("压缩图片流并保存到 MinIO 失败", e);
            return null;
        }
    }

    private String contentType(String value) {
        return value == null || value.isBlank() ? "application/octet-stream" : value;
    }

    public static String getFileSizeInHumanReadable(long size) {
        if (size <= 0) return "0";
        final String[] units = new String[]{"bytes", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        return new DecimalFormat("#,##0.#").format(size / Math.pow(1024, digitGroups)) + units[digitGroups];
    }
}
