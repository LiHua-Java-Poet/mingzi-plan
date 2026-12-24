package com.minzi.plan.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户登录日志。
 */
@Data
@TableName("user_login_log")
public class UserLoginLogEntity {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long userId;

    /**
     * 登录时间（Unix 秒时间戳）。
     */
    private Integer loginTime;

    private String ip;

    private String location;

    private String userAgent;
}
