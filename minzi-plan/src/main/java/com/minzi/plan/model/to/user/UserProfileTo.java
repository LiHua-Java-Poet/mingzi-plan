package com.minzi.plan.model.to.user;

import lombok.Data;

import java.io.Serializable;

/**
 * 当前用户的个人资料，不包含密码等敏感字段。
 */
@Data
public class UserProfileTo implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String account;

    private String userName;

    private String name;

    private String phone;

    private String email;

    private Integer sex;

    /**
     * 生日（Unix 秒时间戳）。
     */
    private Integer birthday;

    private String intro;

    private String headImage;

    private Integer status;

    private Integer type;

    private Integer createTime;

    private Integer lastLoginTime;
}
