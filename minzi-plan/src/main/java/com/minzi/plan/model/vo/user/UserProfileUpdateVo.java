package com.minzi.plan.model.vo.user;

import lombok.Data;

/**
 * 个人中心允许用户自行修改的字段。
 */
@Data
public class UserProfileUpdateVo {

    private String userName;

    private String name;

    private String phone;

    private String email;

    private Integer sex;

    /**
     * 生日（Unix 秒时间戳），传 null 表示清除生日。
     */
    private Integer birthday;

    private String intro;
}
