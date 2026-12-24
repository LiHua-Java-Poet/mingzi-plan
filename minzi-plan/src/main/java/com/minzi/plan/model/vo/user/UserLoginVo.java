package com.minzi.plan.model.vo.user;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
@Data
public class UserLoginVo {
    @Schema(description = "用户名")
    private String userName;
    @Schema(description = "密码")
    private String password;
    @Schema(description = "验证码")
    private String captchaCode;
    @Schema(description = "时间戳")
    private String timeToken;
}
