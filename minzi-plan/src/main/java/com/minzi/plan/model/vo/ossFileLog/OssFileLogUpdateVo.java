package com.minzi.plan.model.vo.ossFileLog;

import lombok.Data;

import java.io.Serializable;

/**
 * 文件上传表
 *
 * @author MinZi
 */
@Data
public class OssFileLogUpdateVo implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * ID
     */
    private Long id;

    /**
     * 访问路径
     */
    private String url;

    /**
     * 文件名
     */
    private String name;

    /**
     * 文件类型
     */
    private Integer fileType;

    /**
     * 创建时间
     */
    private Integer createTime;

    /**
     * 删除时间
     */
    private Integer deleteTime;
}
