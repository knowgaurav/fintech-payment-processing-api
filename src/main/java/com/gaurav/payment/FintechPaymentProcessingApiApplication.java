package com.gaurav.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FintechPaymentProcessingApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(FintechPaymentProcessingApiApplication.class, args);
    }
}
