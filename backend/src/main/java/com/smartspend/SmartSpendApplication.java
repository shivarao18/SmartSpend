package com.smartspend;

import com.smartspend.config.SmartSpendProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(SmartSpendProperties.class)
public class SmartSpendApplication {

    public static void main(String[] args) {
        SpringApplication.run(SmartSpendApplication.class, args);
    }
}
