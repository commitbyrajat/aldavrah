package com.example.overdraft.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfiguration {
    @Bean
    public OpenAPI smeOverdraftOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("SME Overdraft Application API")
                        .version("1.0.0")
                        .description("APIs for starting, resuming, completing, and tracking SME overdraft applications.")
                        .contact(new Contact()
                                .name("SME Overdraft Platform")
                                .email("support@example.com"))
                        .license(new License()
                                .name("Internal")));
    }
}
