package com.bankace.treasury;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.bankace.treasury.infra.TreasuryProperties;

@SpringBootApplication
@EnableConfigurationProperties(TreasuryProperties.class)
public class TreasuryApplication {
    public static void main(String[] args) {
        SpringApplication.run(TreasuryApplication.class, args);
    }
}
