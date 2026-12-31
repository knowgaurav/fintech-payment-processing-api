package com.gaurav.payment.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI paymentProcessingOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Fintech Payment Processing API")
                        .description("Idempotent payment processing backend with strict lifecycle state transitions, "
                                + "attempt tracking, MySQL transactional outbox relay, Kafka event auditing, "
                                + "and Dead Letter Topic (DLT) error handling.")
                        .version("v1.0.0")
                        .contact(new Contact().name("Gaurav Singh")));
    }
}
