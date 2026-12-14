package com.example.hostmonitor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class HostMonitorApplication {
    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(HostMonitorApplication.class);
        application.addInitializers(new CassandraSchemaInitializer());
        application.run(args);
    }
}
