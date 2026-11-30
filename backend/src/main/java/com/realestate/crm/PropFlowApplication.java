package com.realestate.crm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PropFlowApplication {
    public static void main(String[] args) {
        SpringApplication.run(PropFlowApplication.class, args);
    }
}
