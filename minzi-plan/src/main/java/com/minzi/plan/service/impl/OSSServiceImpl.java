package com.minzi.plan.service.impl;

import com.aliyun.oss.ClientBuilderConfiguration;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.common.auth.CredentialsProvider;
import com.aliyun.oss.common.auth.DefaultCredentialProvider;
import com.aliyun.oss.common.comm.SignVersion;
import com.aliyun.oss.model.PutObjectRequest;
import com.aliyun.oss.model.PutObjectResult;
import com.minzi.common.core.query.R;
import com.minzi.common.exception.BaseRuntimeException;
import com.minzi.common.utils.DateUtils;
import com.minzi.common.utils.StringUtils;
import com.minzi.plan.common.SysConfigContext;
import com.minzi.plan.service.OSSService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import jakarta.annotation.Resource;
import java.io.InputStream;
import java.util.Locale;
import java.util.UUID;


@Slf4j
@Service
public class OSSServiceImpl implements OSSService {

    private static final long MAX_FILE_SIZE = 50L * 1024 * 1024;

    @Resource
    private SysConfigContext sysConfigContext;


    @Override
    public String uploadFile(MultipartFile file) {
        R.dataParamsAssert(file == null || file.isEmpty(), "上传文件不能为空");
        R.dataParamsAssert(file.getSize() > MAX_FILE_SIZE, "上传文件不能超过 50MB");

        // Endpoint以华东1（杭州）为例，其它Region请按实际情况填写。
        String endpoint = "https://oss-cn-guangzhou.aliyuncs.com";

        // 手动配置 AccessKeyId 和 AccessKeySecret
        String accessKeyId = sysConfigContext.getConfigContext("accessKeyId"); // 替换为你的 AccessKeyId
        String accessKeySecret = sysConfigContext.getConfigContext("accessKeySecret"); // 替换为你的 AccessKeySecret

        // 使用 DefaultCredentialProvider 手动配置凭证
        CredentialsProvider credentialsProvider = new DefaultCredentialProvider(accessKeyId, accessKeySecret);

        // 填写Bucket名称，例如examplebucket。
        String bucketName = "guliwangpan";

        // 填写Object完整路径，完整路径中不能包含Bucket名称，例如exampledir/exampleobject.txt。
        String extension = StringUtils.getFileExtension(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        if (!extension.matches("^[a-z0-9]{1,10}$")) extension = "bin";
        // 使用 UUID 避免同一毫秒内多次上传互相覆盖。
        String objectName = DateUtils.currentDate() + "/" + UUID.randomUUID().toString().replace("-", "") + "." + extension;

        // 填写Bucket所在地域。以华东1（杭州）为例，Region填写为cn-hangzhou。
        String region = "cn-guangzhou";

        // 创建OSSClient实例。
        ClientBuilderConfiguration clientBuilderConfiguration = new ClientBuilderConfiguration();
        clientBuilderConfiguration.setSignatureVersion(SignVersion.V4);
        OSS ossClient = OSSClientBuilder.create()
                .endpoint(endpoint)
                .credentialsProvider(credentialsProvider)
                .clientConfiguration(clientBuilderConfiguration)
                .region(region)
                .build();

        try (InputStream inputStream = file.getInputStream()) {
            // 创建PutObjectRequest对象。
            PutObjectRequest putObjectRequest = new PutObjectRequest(bucketName, objectName, inputStream);
            // 创建PutObject请求。
            PutObjectResult result = ossClient.putObject(putObjectRequest);
            log.info("文件上传成功：" + result.getETag());
            return "https://guliwangpan.oss-cn-guangzhou.aliyuncs.com/" + objectName;
        } catch (OSSException oe) {
            log.error("OSS 拒绝上传请求，errorCode={}，requestId={}", oe.getErrorCode(), oe.getRequestId(), oe);
            throw new BaseRuntimeException("文件上传失败，请稍后重试", oe);
        } catch (Exception e) {
            log.error("上传文件到 OSS 时发生异常", e);
            throw new BaseRuntimeException("文件上传失败，请稍后重试", e);
        } finally {
            if (ossClient != null) {
                ossClient.shutdown();
            }
        }
    }

}
