package com.minzi.plan.model.to.user;


import lombok.Data;

@Data
public class UserLoginTo {

    private Long id;

    private String account;

    private String name;

    private String userName;

    private String phone;

    private String email;

    private Integer sex;

    private Integer birthday;

    private String intro;

    private String headImage;

    private Integer status;

    private Integer type;

    private Integer createTime;

    private Integer lastLoginTime;

    private String token;

}
