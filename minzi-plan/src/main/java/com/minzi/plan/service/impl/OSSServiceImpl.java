package com.minzi.plan.service.impl;

import com.aliyun.oss.ClientBuilderConfiguration;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.common.auth.CredentialsProvider;
import com.aliyun.oss.common.auth.DefaultCredentialProvider;
import com.aliyun.oss.common.comm.SignVersion;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.PutObjectRequest;
import com.aliyun.oss.model.PutObjectResult;
import com.minzi.common.core.query.R;
import com.minzi.common.exception.BaseRuntimeException;
import com.minzi.common.utils.DateUtils;
import com.minzi.common.utils.StringUtils;
import com.minzi.plan.common.SysConfigContext;
import com.minzi.plan.model.vo.FileMateVo;
import com.minzi.plan.model.vo.ossFileLog.OssFileLogSaveVo;
import com.minzi.plan.service.OSSService;
import com.minzi.plan.service.OssFileLogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;

import java.io.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@Service
public class OSSServiceImpl implements OSSService {

    private static final long MAX_FILE_SIZE = 50L * 1024 * 1024;

    private static final Pattern EXTENSION_PATTERN =
            Pattern.compile("^[a-z0-9]{1,10}$");

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final String DEFAULT_CONTENT_TYPE = "application/octet-stream";

    @Resource
    private SysConfigContext sysConfigContext;

    @Resource
    private OssFileLogService ossFileLogService;

    private volatile OSS ossClient;

    private volatile String endpoint;

    private volatile String bucketName;

    private volatile String region;

    private volatile String accessKeyId;

    private volatile String accessKeySecret;

    /**
     * 启动时初始化 OSS 客户端。
     *
     * 如果 AK/SK 会动态修改，建议不要在启动时固定，
     * 可以改为每次上传时判断配置是否变化，变化后重建客户端。
     */
    @PostConstruct
    public void init() {
        refreshConfig();
        this.ossClient = buildOssClient();
    }

    @PreDestroy
    public void destroy() {
        if (ossClient != null) {
            ossClient.shutdown();
            ossClient = null;
        }
    }

    @Override
    public String uploadFile(MultipartFile file) {
        R.dataParamsAssert(file == null || file.isEmpty(), "上传文件不能为空");
        R.dataParamsAssert(file.getSize() > MAX_FILE_SIZE, "上传文件不能超过 50MB");

        String originalFilename = file.getOriginalFilename();
        String extension = resolveExtension(originalFilename);

        FileMateVo fileMateVo = new FileMateVo();
        fileMateVo.setFileName(originalFilename);
        fileMateVo.setFileType(extension);
        fileMateVo.setFileSize(file.getSize());


        String objectName = buildObjectName(extension);

        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(file.getSize());
        metadata.setContentType(resolveContentType(originalFilename, extension));

        try (InputStream inputStream = file.getInputStream()) {
            return putObject(inputStream, objectName, metadata,fileMateVo);
        } catch (IOException e) {
            log.error("读取上传文件失败，fileName={}", originalFilename, e);
            throw new BaseRuntimeException("文件上传失败，请稍后重试", e);
        }
    }

    @Override
    public String uploadFile(File file) {
        R.dataParamsAssert(file == null || !file.exists() || !file.isFile(), "上传文件不能为空");
        R.dataParamsAssert(file.length() > MAX_FILE_SIZE, "上传文件不能超过 50MB");

        String originalFilename = file.getName();
        String extension = resolveExtension(originalFilename);

        String objectName = buildObjectName(extension);

        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(file.length());
        metadata.setContentType(resolveContentType(originalFilename, extension));

        FileMateVo fileMateVo = new FileMateVo();
        fileMateVo.setFileName(originalFilename);
        fileMateVo.setFileType(extension);
        fileMateVo.setFileSize(file.length());

        try (InputStream inputStream = new FileInputStream(file)) {
            return putObject(inputStream, objectName, metadata, fileMateVo);
        } catch (IOException e) {
            log.error("读取上传文件失败，fileName={}", originalFilename, e);
            throw new BaseRuntimeException("文件上传失败，请稍后重试", e);
        }
    }


    /**
     * 上传字节数组，适合 DOCX 解析出的图片。
     *
     * @param bytes       文件字节数组
     * @param extension   文件后缀，例如 png、jpg
     * @param contentType 文件 MIME 类型，例如 image/png
     * @return 可访问的 OSS URL
     */
    public String uploadBytes(byte[] bytes, String extension, String contentType) {
        R.dataParamsAssert(bytes == null || bytes.length == 0, "上传内容不能为空");
        R.dataParamsAssert(bytes.length > MAX_FILE_SIZE, "上传文件不能超过 50MB");

        String safeExtension = resolveExtension("file." + extension);
        String objectName = buildObjectName(safeExtension);

        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(bytes.length);
        metadata.setContentType(
                StringUtils.isEmpty(contentType)
                        ? DEFAULT_CONTENT_TYPE
                        : contentType
        );

        FileMateVo fileMateVo = new FileMateVo();
        fileMateVo.setFileName(objectName);
        fileMateVo.setFileType(extension);
        fileMateVo.setFileSize(bytes.length);

        try (ByteArrayInputStream inputStream = new ByteArrayInputStream(bytes)) {
            return putObject(inputStream, objectName, metadata, fileMateVo);
        } catch (IOException e) {
            log.error("上传字节数组失败，objectName={}", objectName, e);
            throw new BaseRuntimeException("文件上传失败，请稍后重试", e);
        }
    }

    /**
     * 上传对象。
     */
    private String putObject(InputStream inputStream,
                             String objectName,
                             ObjectMetadata metadata,
                             FileMateVo fileMateVo) {
        OSS client = getOssClient();

        try {
            PutObjectRequest request = new PutObjectRequest(
                    bucketName,
                    objectName,
                    inputStream,
                    metadata
            );

            PutObjectResult result = client.putObject(request);
            log.info("文件上传成功，objectName={}，etag={}", objectName, result.getETag());

            String accessUrl = buildAccessUrl(objectName);
            // 保存一次上传记录
            saveUploadLog(accessUrl, fileMateVo);
            return accessUrl;
        } catch (OSSException e) {
            log.error(
                    "OSS 拒绝上传请求，objectName={}，errorCode={}，requestId={}",
                    objectName,
                    e.getErrorCode(),
                    e.getRequestId(),
                    e
            );
            throw new BaseRuntimeException("文件上传失败，请稍后重试", e);
        } catch (Exception e) {
            log.error("上传文件到 OSS 时发生异常，objectName={}", objectName, e);
            throw new BaseRuntimeException("文件上传失败，请稍后重试", e);
        }
    }

    /**
     * 记录一次成功的文件上传，日志写入失败不应影响已经完成的上传。
     */
    private void saveUploadLog(String accessUrl, FileMateVo fileMateVo) {
        try {
            OssFileLogSaveVo saveVo = new OssFileLogSaveVo();
            saveVo.setUrl(accessUrl);
            if (fileMateVo != null) saveVo.setName(fileMateVo.getFileName());
            ossFileLogService.add(saveVo);
        } catch (Exception e) {
            log.error("保存文件上传记录失败，url={}", accessUrl, e);
        }
    }

    /**
     * 获取 OSS 客户端。
     *
     * 如果配置支持动态刷新，这里可以判断配置是否发生变化。
     */
    private OSS getOssClient() {
        if (ossClient == null) {
            synchronized (this) {
                if (ossClient == null) {
                    refreshConfig();
                    ossClient = buildOssClient();
                }
            }
        }
        return ossClient;
    }

    /**
     * 从系统配置中读取 OSS 参数。
     */
    private void refreshConfig() {
        this.endpoint = getRequiredConfig("ossEndpoint");
        this.bucketName = getRequiredConfig("ossBucketName");
        this.region = getRequiredConfig("ossRegion");
        this.accessKeyId = getRequiredConfig("accessKeyId");
        this.accessKeySecret = getRequiredConfig("accessKeySecret");
    }

    private String getRequiredConfig(String key) {
        String value = sysConfigContext.getConfigContext(key);
        if (StringUtils.isEmpty(value)) {
            throw new BaseRuntimeException("OSS 配置缺失：" + key);
        }
        return value.trim();
    }

    /**
     * 创建 OSS 客户端。
     */
    private OSS buildOssClient() {
        CredentialsProvider credentialsProvider =
                new DefaultCredentialProvider(accessKeyId, accessKeySecret);

        ClientBuilderConfiguration configuration = new ClientBuilderConfiguration();
        configuration.setSignatureVersion(SignVersion.V4);

        return OSSClientBuilder.create()
                .endpoint(endpoint)
                .credentialsProvider(credentialsProvider)
                .clientConfiguration(configuration)
                .region(region)
                .build();
    }

    /**
     * 生成对象存储路径。
     *
     * 示例：
     * 20261225/8f34...png
     */
    private String buildObjectName(String extension) {
        String date = LocalDate.now().format(DATE_FORMATTER);
        String uuid = UUID.randomUUID().toString().replace("-", "");
        return date + "/" + uuid + "." + extension;
    }

    /**
     * 解析安全的文件后缀。
     */
    private String resolveExtension(String originalFilename) {
        String extension = StringUtils.getFileExtension(originalFilename);

        if (StringUtils.isEmpty(extension)) {
            return "bin";
        }

        extension = extension.toLowerCase(Locale.ROOT);

        if (!EXTENSION_PATTERN.matcher(extension).matches()) {
            return "bin";
        }

        return extension;
    }

    /**
     * 根据后缀推断 Content-Type。
     *
     * 这里只处理常见类型，也可以使用 URLConnection 或 Apache Tika。
     */
    private String resolveContentType(String originalFilename, String extension) {
        if (StringUtils.isEmpty(originalFilename)) {
            return DEFAULT_CONTENT_TYPE;
        }

        String lowerName = originalFilename.toLowerCase(Locale.ROOT);

        if (lowerName.endsWith(".png")) {
            return "image/png";
        }
        if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lowerName.endsWith(".gif")) {
            return "image/gif";
        }
        if (lowerName.endsWith(".webp")) {
            return "image/webp";
        }
        if (lowerName.endsWith(".bmp")) {
            return "image/bmp";
        }
        if (lowerName.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (lowerName.endsWith(".txt")) {
            return "text/plain;charset=UTF-8";
        }
        if (lowerName.endsWith(".docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        if (lowerName.endsWith(".doc")) {
            return "application/msword";
        }

        return DEFAULT_CONTENT_TYPE;
    }

    /**
     * 拼接访问 URL。
     *
     * 如果 Bucket 不是公共读，这里不能直接返回公网 URL，
     * 应该生成签名 URL。
     */
    private String buildAccessUrl(String objectName) {
        return "https://" + bucketName + "." +
                endpoint.replaceFirst("^https?://", "") +
                "/" + objectName;
    }
}
