package com.example.hostmonitor;

import org.springframework.boot.autoconfigure.cassandra.CqlSessionBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CassandraConfig {

    @Bean
    public CqlSessionBuilderCustomizer cqlSessionBuilderCustomizer() {
        return builder -> builder.withLocalDatacenter("datacenter1");
    }
}