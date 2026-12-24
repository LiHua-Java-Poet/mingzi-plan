package com.minzi.plan.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring Boot 3 使用 Jakarta 版 Knife4j / SpringDoc OpenAPI 3。
 */
@Configuration
public class Knife4jConfiguration {

    @Bean
    public OpenAPI planOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("今天你自律了吗")
                        .description("计划、任务、文档与个人管理系统接口")
                        .version("1.0"))
                .components(new Components().addSecuritySchemes("token",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("Token")));
    }
}
