package com.fatih.bgremover;

import com.fatih.bgremover.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
@EnableScheduling
public class BgRemoverBackendApplication {
    public static void main(String[] args) {
        SpringApplication.run(BgRemoverBackendApplication.class, args);
    }
}
