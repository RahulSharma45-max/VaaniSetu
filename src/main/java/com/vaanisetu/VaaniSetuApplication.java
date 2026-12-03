package com.vaanisetu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class VaaniSetuApplication {

    public static void main(String[] args) {
        SpringApplication.run(VaaniSetuApplication.class, args);
    }
}
