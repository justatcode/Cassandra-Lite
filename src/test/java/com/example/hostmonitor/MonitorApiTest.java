package com.example.hostmonitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
    "monitor.interval-seconds=3600",
    "monitor.process-control-token=0123456789abcdef0123456789abcdef",
    "monitor.prometheus.enabled=false"
})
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

    @MockitoBean
    private CassandraAlertEventStore alertEventStore;

    @BeforeEach
    void resetThresholds() throws Exception {
        reset(alertEventStore);
        when(alertEventStore.read(
                org.mockito.ArgumentMatchers.any(LocalDate.class),
                nullable(UUID.class),
                anyInt()))
                .thenReturn(List.of());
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
    void reportsThatAiAdviceIsDisabledByDefault() throws Exception {
        mockMvc.perform(get("/api/v1/alerts/advice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.status").value("disabled"))
                .andExpect(jsonPath("$.dropped_requests").value(0))
                .andExpect(jsonPath("$.latest").doesNotExist());
    }

    @Test
    void readsReadOnlyPagedProcessDetails() throws Exception {
        mockMvc.perform(get("/api/v1/processes").param("offset", "1").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offset").value(1))
                .andExpect(jsonPath("$.limit").value(1))
                .andExpect(jsonPath("$.has_more").value(false))
                .andExpect(jsonPath("$.processes[0].process_id").value(456))
                .andExpect(jsonPath("$.processes[0].parent_process_id").value(123))
                .andExpect(jsonPath("$.processes[0].name").value("worker"))
                .andExpect(jsonPath("$.processes[0].state").value("RUNNING"))
                .andExpect(jsonPath("$.processes[0].resident_memory_bytes").value(4096))
                .andExpect(jsonPath("$.processes[0].virtual_memory_bytes").value(8192))
                .andExpect(jsonPath("$.processes[0].uptime_millis").value(12000))
                .andExpect(jsonPath("$.processes[0].start_time_epoch_millis")
                        .value(1760000001000L))
                .andExpect(jsonPath("$.processes[0].bitness").value(64));
    }

    @Test
    void rejectsProcessQueriesOutsideSafeBounds() throws Exception {
        mockMvc.perform(get("/api/v1/processes").param("limit", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("limit must be between 1 and 100"));

        mockMvc.perform(get("/api/v1/processes").param("offset", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("offset must be between 0 and 10000"));
    }

    @Test
    void requiresBearerTokenAndRequestsNormalTermination() throws Exception {
        mockMvc.perform(post("/api/v1/processes/4242/stop")
                        .param("start_time_epoch_millis", "1760000000000"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));

        mockMvc.perform(post("/api/v1/processes/4242/stop")
                        .param("start_time_epoch_millis", "1760000000000")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer incorrect-token"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/processes/4242/stop")
                        .param("start_time_epoch_millis", "1760000000000")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer 0123456789abcdef0123456789abcdef"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.process_id").value(4242))
                .andExpect(jsonPath("$.status").value("termination_requested"));
    }

    @Test
    void refusesToStopPidOneOrTheMonitorProcess() throws Exception {
        String token = "Bearer 0123456789abcdef0123456789abcdef";
        mockMvc.perform(post("/api/v1/processes/1/stop")
                        .param("start_time_epoch_millis", "1760000000000")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/processes/" + ProcessHandle.current().pid() + "/stop")
                        .param("start_time_epoch_millis", "1760000000000")
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isForbidden());
    }

    @Test
    void requiresTheProcessStartTimeToStop() throws Exception {
        mockMvc.perform(post("/api/v1/processes/4242/stop")
                        .header(HttpHeaders.AUTHORIZATION,
                                "Bearer 0123456789abcdef0123456789abcdef"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void disablesProcessControlWithoutAConfiguredToken() {
        ProcessControlService service = new ProcessControlService("", (processId, startTime) -> {
            throw new AssertionError("disabled process control must not reach the terminator");
        });

        assertThatThrownBy(() -> service.stop(4242, 1760000000000L, "Bearer token"))
                .isInstanceOfSatisfying(ProcessControlException.class, exception ->
                        assertThat(exception.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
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
    void readsPagedAlertHistoryAndActiveAlertReadsDoNotWrite() throws Exception {
        AlertEvent newest = historyEvent("2026-01-01T00:00:02Z");
        AlertEvent older = historyEvent("2026-01-01T00:00:01Z");
        when(alertEventStore.read(LocalDate.parse("2026-01-01"), null, 2))
                .thenReturn(List.of(newest, older));

        mockMvc.perform(get("/api/v1/alerts/history")
                        .param("date", "2026-01-01")
                        .param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-01-01"))
                .andExpect(jsonPath("$.limit").value(1))
                .andExpect(jsonPath("$.has_more").value(true))
                .andExpect(jsonPath("$.next_cursor").value(newest.eventId().toString()))
                .andExpect(jsonPath("$.events[0].event_type").value("TRIGGERED"));
        verify(alertEventStore).read(LocalDate.parse("2026-01-01"), null, 2);

        mockMvc.perform(get("/api/v1/alerts"))
                .andExpect(status().isOk());
        verify(alertEventStore).read(LocalDate.parse("2026-01-01"), null, 2);
    }

    @Test
    void rejectsInvalidHistoryQueriesAndReportsStoreOutages() throws Exception {
        mockMvc.perform(get("/api/v1/alerts/history").param("limit", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("limit must be between 1 and 100"));
        mockMvc.perform(get("/api/v1/alerts/history").param("date", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("date must use YYYY-MM-DD format"));

        when(alertEventStore.read(
                org.mockito.ArgumentMatchers.any(LocalDate.class),
                nullable(UUID.class),
                anyInt()))
                .thenThrow(new IllegalStateException("test database outage"));
        mockMvc.perform(get("/api/v1/alerts/history"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Cassandra alert history is unavailable"));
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

    private static AlertEvent historyEvent(String timestamp) {
        return AlertEvent.triggered(
                Instant.parse(timestamp),
                new Alert("cpu_percent", 90, 85, "warning", "CPU is high"));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedMetricsConfiguration {
        @Bean
        @Primary
        MetricsCollector fixedMetricsCollector() {
            return () -> SAMPLE;
        }

        @Bean
        @Primary
        ProcessCollector fixedProcessCollector() {
            List<HostProcess> processes = List.of(
                    new HostProcess(
                            123, 1, "parent", "SLEEPING", 2, 2048, 4096,
                            24000, 1760000000000L, 64),
                    new HostProcess(
                            456, 123, "worker", "RUNNING", 4, 4096, 8192,
                            12000, 1760000001000L, 64));
            return (offset, limit) -> {
                List<HostProcess> page = processes.stream().skip(offset).limit(limit).toList();
                return new HostProcessPage(offset, limit, offset + limit < processes.size(), page);
            };
        }

        @Bean
        @Primary
        ProcessTerminator fixedProcessTerminator() {
            return (processId, startTime) ->
                    new ProcessStopResult(processId, "termination_requested");
        }
    }
}
