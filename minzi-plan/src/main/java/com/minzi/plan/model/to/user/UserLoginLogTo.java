package com.minzi.plan.model.to.user;

import lombok.Data;

/**
 * 返回给个人中心的登录日志，不包含用户敏感信息。
 */
@Data
public class UserLoginLogTo {

    private Long id;

    private String ip;

    private String location;

    private String userAgent;

    /**
     * 登录时间（Unix 秒时间戳），与前端表格字段保持一致。
     */
    private Integer createTime;
}
