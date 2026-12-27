package com.minzi.plan.model.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

/**
 * 文件上传表
 *
 * @author MinZi
 */
@Data
@TableName("oss_file_log")
public class OssFileLogEntity {

    /**
     * ID
     */
    @TableId(value = "id", type = IdType.AUTO)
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
    @TableField(fill = FieldFill.INSERT)
    private Integer createTime;

    /**
     * 删除时间
     */
    @TableLogic(value = "0", delval = "unix_timestamp()")
    @TableField(select = false)
    private Integer deleteTime;
}
