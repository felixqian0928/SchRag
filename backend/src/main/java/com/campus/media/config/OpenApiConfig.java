package com.campus.media.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI campusMediaOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("校园媒体智慧协作系统 API")
                        .version("1.0.0")
                        .description("基于多模态RAG的校园媒体智慧协作系统 —— 活动建项、工作节点派工、素材审批入库、AI 识别打标与宣传稿辅助生成"))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
