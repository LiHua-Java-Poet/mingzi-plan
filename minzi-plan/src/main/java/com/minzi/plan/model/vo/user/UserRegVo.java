package com.minzi.plan.model.vo.user;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
@Data
public class UserRegVo {
    @Schema(description = "用户名")
    private String userName;
    @Schema(description = "账号")
    private String account;
    @Schema(description = "账号")
    private String name;
    @Schema(description = "密码")
    private String password;
    @Schema(description = "手机号")
    private String phone;
}
