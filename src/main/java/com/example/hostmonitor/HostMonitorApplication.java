package com.example.hostmonitor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class HostMonitorApplication {
    public static void main(String[] args) {
        SpringApplication.run(HostMonitorApplication.class, args);
    }
}
