package com.avx.migration.api.rest;

import com.avx.migration.config.MigrationUtilsProperties;
import com.avx.migration.datasource.DataSourceRegistry;
import com.avx.migration.dto.Migration;
import com.avx.migration.dto.MigrationRequestDto;
import com.avx.migration.dto.RollBackRequestDto;
import com.avx.migration.dto.SettingsDto;
import com.avx.migration.engine.MigrationEngine;
import com.avx.migration.events.MigrationEvent;
import com.avx.migration.events.MigrationEventBus;
import com.avx.migration.history.Execution;
import com.avx.migration.history.HistoryEvent;
import com.avx.migration.history.HistoryRepository;
import com.avx.migration.history.OperationType;
import com.avx.migration.jobs.spec.MigrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Conditional;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * REST API of DB Migrator, used by the UI. Registered in INTERACTIVE mode or when the UI is enabled.
 */
@Slf4j
@RestController
@RequestMapping("/api/migrations")
@Tag(name = "Migration API", description = "Endpoints for managing migrations")
@Conditional(MigrationApiCondition.class)
public class MigrationController {

    private final MigrationService migrationService;
    private final MigrationEngine engine;
    private final HistoryRepository history;
    private final MigrationEventBus bus;
    private final DataSourceRegistry registry;
    private final MigrationUtilsProperties properties;
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
        var t = new Thread(r, "dbm-sse-heartbeat");
        t.setDaemon(true);
        return t;
    });
    private final Runnable unsubscribe;

    public MigrationController(MigrationService migrationService, MigrationEngine engine, HistoryRepository history,
                               MigrationEventBus bus, DataSourceRegistry registry, MigrationUtilsProperties properties) {
        this.migrationService = migrationService;
        this.engine = engine;
        this.history = history;
        this.bus = bus;
        this.registry = registry;
        this.properties = properties;
        this.unsubscribe = bus.subscribe(this::broadcast);
        heartbeat.scheduleAtFixedRate(this::ping, 15, 15, TimeUnit.SECONDS);
    }

    // ------------------------------------------------------------------ catalog & runs

    @GetMapping
    @Operation(summary = "Get all migrations", description = "Every version with its jobs and their status.")
    public List<Migration> getMigrations() {
        return migrationService.getMigrations();
    }

    @PostMapping("/migrate")
    @Operation(summary = "Perform migration", description = "Migrates versions in [from, to]. Runs asynchronously.")
    public ResponseEntity<Map<String, Object>> migrate(@RequestBody MigrationRequestDto request) {
        return async(() -> engine.migrate(request.from(), request.to(), Boolean.TRUE.equals(request.force())));
    }

    @PostMapping("/rollback")
    @Operation(summary = "Rollback migration", description = "Rolls back versions in [to, from], newest first. Runs asynchronously.")
    public ResponseEntity<Map<String, Object>> rollback(@RequestBody RollBackRequestDto request) {
        return async(() -> engine.rollback(request.from(), request.to(), Boolean.TRUE.equals(request.force())));
    }

    @PostMapping("/jobs/{version}/{name}/{operation}")
    @Operation(summary = "Run one job", description = "operation = migrate | rollback")
    public ResponseEntity<Map<String, Object>> runJob(@PathVariable String version, @PathVariable String name,
                                                      @PathVariable String operation) {
        var op = OperationType.valueOf(operation.toUpperCase());
        return async(() -> engine.runJob(version + "/" + name, op));
    }

    private ResponseEntity<Map<String, Object>> async(Supplier<?> run) {
        if (engine.isRunning()) {
            throw new IllegalStateException("A migration is already running");
        }
        Thread.ofVirtual().name("dbm-run").start(() -> {
            try {
                run.get();
            } catch (RuntimeException e) {
                log.error("Run rejected: {}", e.getMessage());
                bus.status("Run rejected: " + e.getMessage(), Map.of());
            }
        });
        return ResponseEntity.accepted().body(Map.of("accepted", true));
    }

    @GetMapping("/status")
    @Operation(summary = "Engine status")
    public Map<String, Object> status() {
        var status = new LinkedHashMap<String, Object>();
        status.put("running", engine.isRunning());
        status.put("current", engine.currentRun());
        status.put("last", engine.lastRun());
        status.put("versions", engine.versions());
        status.put("mode", properties.getMode());
        status.put("historyPersistent", history.persistent());
        status.put("datasources", registry.names());
        return status;
    }

    // ------------------------------------------------------------------ history & events

    @GetMapping("/history")
    @Operation(summary = "Execution history, most recent first")
    public List<Execution> history(@RequestParam(defaultValue = "100") int limit) {
        return history.findExecutions(Math.min(Math.max(limit, 1), 1000));
    }

    @GetMapping("/history/{executionId}/events")
    @Operation(summary = "Events of one execution")
    public List<HistoryEvent> executionEvents(@PathVariable String executionId) {
        return history.findEvents(executionId);
    }

    @GetMapping("/events")
    @Operation(summary = "Recent events and log lines kept in memory")
    public List<MigrationEvent> events() {
        return bus.recent();
    }

    @GetMapping(path = "/events/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Server-sent events: event, log, progress and status messages")
    public SseEmitter stream() {
        var emitter = new SseEmitter(0L);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        try {
            emitter.send(SseEmitter.event().name("hello").data(Map.of("connected", true)));
        } catch (IOException e) {
            emitters.remove(emitter);
        }
        return emitter;
    }

    private void broadcast(MigrationEvent event) {
        for (var emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name(event.kind().name().toLowerCase()).data(event, MediaType.APPLICATION_JSON));
            } catch (Exception e) {
                emitters.remove(emitter);
            }
        }
    }

    private void ping() {
        for (var emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().comment("ping"));
            } catch (Exception e) {
                emitters.remove(emitter);
            }
        }
    }

    // ------------------------------------------------------------------ data sources & settings

    @GetMapping("/datasources")
    @Operation(summary = "Configured data sources and their health")
    public List<Map<String, Object>> datasources() {
        return registry.names().stream().map(registry::describe).toList();
    }

    @GetMapping("/settings")
    @Operation(summary = "Current runtime settings")
    public SettingsDto settings() {
        return new SettingsDto(properties.getBatchSize(), properties.getExecutor(), properties.getParallel().getThreads(),
                properties.getRollbackStrategy(), properties.isSkipExecuted(), properties.getMode());
    }

    @PutMapping("/settings")
    @Operation(summary = "Update runtime settings", description = "Applies to the next run, not persisted.")
    public SettingsDto updateSettings(@RequestBody SettingsDto update) {
        if (engine.isRunning()) {
            throw new IllegalStateException("Settings cannot change while a migration is running");
        }
        if (update.batchSize() != null) {
            if (update.batchSize() < 1 || update.batchSize() > 1_000_000) {
                throw new IllegalArgumentException("batchSize must be between 1 and 1000000");
            }
            properties.setBatchSize(update.batchSize());
        }
        if (update.parallelThreads() != null) {
            if (update.parallelThreads() < 1 || update.parallelThreads() > 256) {
                throw new IllegalArgumentException("parallelThreads must be between 1 and 256");
            }
            properties.getParallel().setThreads(update.parallelThreads());
        }
        if (update.executor() != null) properties.setExecutor(update.executor());
        if (update.rollbackStrategy() != null) properties.setRollbackStrategy(update.rollbackStrategy());
        if (update.skipExecuted() != null) properties.setSkipExecuted(update.skipExecuted());
        var current = settings();
        log.info("Settings updated from the API: {}", current);
        bus.status("Settings updated", Map.of("settings", current));
        return current;
    }

    // ------------------------------------------------------------------ errors

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", String.valueOf(e.getMessage())));
    }

    @PreDestroy
    void close() {
        unsubscribe.run();
        heartbeat.shutdownNow();
        emitters.forEach(SseEmitter::complete);
    }
}
