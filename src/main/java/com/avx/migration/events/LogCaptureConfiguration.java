package com.avx.migration.events;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import com.avx.migration.config.MigrationUtilsProperties;
import com.avx.migration.engine.JobCatalog;
import com.avx.migration.enumeration.EventType;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Streams the log lines of DB Migrator and of the migration jobs to the {@link MigrationEventBus}, so
 * the UI console shows what the jobs log. Active only with Logback (Spring Boot's default).
 */
@Configuration
@ConditionalOnClass(name = "ch.qos.logback.classic.LoggerContext")
public class LogCaptureConfiguration {

    private final MigrationEventBus bus;
    private final Set<String> prefixes = ConcurrentHashMap.newKeySet();
    private final ThreadLocal<Boolean> publishing = ThreadLocal.withInitial(() -> false);
    private CaptureAppender appender;

    public LogCaptureConfiguration(MigrationEventBus bus, MigrationUtilsProperties properties) {
        this.bus = bus;
        prefixes.add("com.avx.migration");
        if (properties.getJobsPackage() != null && !properties.getJobsPackage().isBlank()) {
            prefixes.add(properties.getJobsPackage());
        }
        prefixes.addAll(properties.getUi().getLogPackages());
        if (LoggerFactory.getILoggerFactory() instanceof LoggerContext context) {
            appender = new CaptureAppender();
            appender.setContext(context);
            appender.setName("DB_MIGRATOR_UI");
            appender.start();
            context.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(appender);
        }
    }

    /** Also capture the packages of the Java jobs, wherever they live. */
    @EventListener(ApplicationStartedEvent.class)
    public void addJobPackages(ApplicationStartedEvent event) {
        var catalog = event.getApplicationContext().getBeanProvider(JobCatalog.class).getIfAvailable();
        if (catalog == null) {
            return;
        }
        try {
            catalog.all().stream()
                    .map(j -> j.details().get("class"))
                    .filter(c -> c instanceof String)
                    .map(c -> ((String) c).substring(0, Math.max(0, ((String) c).lastIndexOf('.'))))
                    .filter(p -> !p.isBlank())
                    .forEach(prefixes::add);
        } catch (RuntimeException ignored) {
            // invalid catalog is reported by the launcher
        }
    }

    @PreDestroy
    void detach() {
        if (appender != null && LoggerFactory.getILoggerFactory() instanceof LoggerContext context) {
            context.getLogger(Logger.ROOT_LOGGER_NAME).detachAppender(appender);
            appender.stop();
        }
    }

    private class CaptureAppender extends AppenderBase<ILoggingEvent> {
        @Override
        protected void append(ILoggingEvent e) {
            if (publishing.get() || prefixes.stream().noneMatch(p -> e.getLoggerName().startsWith(p))) {
                return;
            }
            publishing.set(true);
            try {
                var level = switch (e.getLevel().toInt()) {
                    case ch.qos.logback.classic.Level.ERROR_INT -> EventType.ERROR;
                    case ch.qos.logback.classic.Level.WARN_INT -> EventType.WARN;
                    case ch.qos.logback.classic.Level.INFO_INT -> EventType.INFO;
                    default -> EventType.DEBUG;
                };
                var message = e.getFormattedMessage();
                if (e.getThrowableProxy() != null) {
                    message += "\n" + ThrowableProxyUtil.asString(e.getThrowableProxy());
                }
                var logger = e.getLoggerName();
                bus.publish(MigrationEvent.of(MigrationEvent.Kind.LOG, level, message, null, null, null,
                        Map.of("logger", logger.substring(logger.lastIndexOf('.') + 1), "thread", e.getThreadName())));
            } finally {
                publishing.set(false);
            }
        }
    }
}
