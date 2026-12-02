package com.tiggle.core.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Springdoc OpenAPI 문서 메타데이터 설정 클래스입니다. */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Tiggle Ticketing Core API")
                        .version("v1")
                        .description("티글(Tiggle) 티켓 예매 코어 API 문서"));
    }
}
