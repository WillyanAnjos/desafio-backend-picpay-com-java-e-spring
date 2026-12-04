package com.willyan.picpay.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI picpayOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("PicPay API")
                        .description("API para criação de carteiras e transferências entre usuários.")
                        .version("v1"));
    }
}
