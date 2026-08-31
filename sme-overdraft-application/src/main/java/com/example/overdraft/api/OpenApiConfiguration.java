package com.example.overdraft.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@SuppressWarnings("unused")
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

    @Bean
    public OpenApiCustomizer inlineRequestBodySchemasForMcpTools() {
        return openApi -> {
            if (openApi.getPaths() == null || openApi.getComponents() == null
                    || openApi.getComponents().getSchemas() == null) {
                return;
            }
            openApi.getPaths().values().forEach(pathItem -> pathItem.readOperations().forEach(operation -> {
                if (operation.getRequestBody() == null || operation.getRequestBody().getContent() == null) {
                    return;
                }
                operation.getRequestBody().getContent().values().forEach(mediaType -> {
                    if (mediaType.getSchema() == null || mediaType.getSchema().get$ref() == null) {
                        return;
                    }
                    String ref = mediaType.getSchema().get$ref();
                    String schemaName = ref.substring(ref.lastIndexOf('/') + 1);
                    var schema = openApi.getComponents().getSchemas().get(schemaName);
                    if (schema != null) {
                        mediaType.setSchema(schema);
                    }
                });
            }));
        };
    }
}
