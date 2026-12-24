package com.minzi.plan.model.vo.user;

import lombok.Data;

@Data
public class UserPasswordUpdateVo {

    private String oldPassword;

    private String newPassword;
}
