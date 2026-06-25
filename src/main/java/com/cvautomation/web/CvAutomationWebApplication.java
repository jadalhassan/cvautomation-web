package com.cvautomation.web;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class CvAutomationWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(CvAutomationWebApplication.class, args);
    }
}
