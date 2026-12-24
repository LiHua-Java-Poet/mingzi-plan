package com.minzi.plan.controller;
import com.minzi.common.core.query.R;
import com.minzi.plan.model.to.publish.UserDataTo;
import com.minzi.plan.service.PublicService;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.annotation.Resource;
import java.util.Map;
@RestController
@RequestMapping("/app/public")
@Tag(name = "公共接口")
public class PublicController {
    @Resource
    private PublicService publicService;
    @Operation(summary = "获取到用户的概览信息")
    @GetMapping("/getUserDataTo")
    public R getUserDataTo(@RequestParam Map<String, Object> params) {
        UserDataTo userDataTo = publicService.getUserDataTo();
        return R.ok().setData(userDataTo);
    }
}
