package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "monitor.interval-seconds=3600")
@AutoConfigureMockMvc
@Import(MonitorApiTest.FixedMetricsConfiguration.class)
class MonitorApiTest {
    private static final Metrics SAMPLE = new Metrics(
            Instant.parse("2026-01-01T00:00:00Z"),
            86,
            91,
            910,
            1000,
            70,
            70,
            100,
            "/",
            90,
            900,
            1000,
            List.of(1.0, 0.8, 0.6),
            12,
            3600);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MonitorService monitorService;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void resetThresholds() throws Exception {
        monitorService.updateThresholds(objectMapper.readTree(
                """
                {
                  "cpu_percent": 85,
                  "memory_percent": 90,
                  "disk_percent": 90,
                  "swap_percent": 75
                }
                """));
    }

    @Test
    void convertsSystemUsageFractionsToPercentages() {
        assertThat(OshiMetricsCollector.percentage(840, 1000)).isEqualTo(84.0);
        assertThat(OshiMetricsCollector.percentage(0, 0)).isZero();
    }

    @Test
    void readsLatestMetrics() throws Exception {
        mockMvc.perform(get("/api/v1/metrics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cpu_percent").value(86))
                .andExpect(jsonPath("$.memory_used_bytes").value(910))
                .andExpect(jsonPath("$.disk_path").value("/"))
                .andExpect(jsonPath("$.load_average[0]").value(1.0));
    }

    @Test
    void reportsActiveAlertsAndAllowsPartialThresholdUpdates() throws Exception {
        mockMvc.perform(get("/api/v1/alerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].metric",
                        containsInAnyOrder("cpu_percent", "memory_percent", "disk_percent")));

        mockMvc.perform(patch("/api/v1/config")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cpu_percent":95,"disk_percent":95}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cpu_percent").value(95))
                .andExpect(jsonPath("$.memory_percent").value(90));

        mockMvc.perform(get("/api/v1/alerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].metric").value("memory_percent"));
    }

    @Test
    void rejectsInvalidThresholdUpdatesWithoutChangingConfig() throws Exception {
        mockMvc.perform(patch("/api/v1/config")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cpu_percent":0}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail")
                        .value("cpu_percent must be greater than 0 and at most 100"));

        mockMvc.perform(get("/api/v1/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cpu_percent").value(85));
    }

    @Test
    void hasNoNotificationsEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/notifications"))
                .andExpect(status().isNotFound());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedMetricsConfiguration {
        @Bean
        @Primary
        MetricsCollector fixedMetricsCollector() {
            return () -> SAMPLE;
        }
    }
}
