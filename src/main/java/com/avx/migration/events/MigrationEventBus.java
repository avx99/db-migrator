package com.avx.migration.events;

import com.avx.migration.config.MigrationUtilsProperties;
import com.avx.migration.enumeration.EventType;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * In-memory publish/subscribe hub for {@link MigrationEvent}s.
 * <p>
 * Keeps the last {@code migration.ui.buffer-size} events so a UI that connects late still sees what
 * happened, and forwards every new event to subscribers (SSE connections, custom listeners...).
 */
@Component
public class MigrationEventBus {

    private final Deque<MigrationEvent> buffer = new ArrayDeque<>();
    private final List<Consumer<MigrationEvent>> subscribers = new CopyOnWriteArrayList<>();
    private final int capacity;

    public MigrationEventBus(MigrationUtilsProperties properties) {
        this.capacity = Math.max(50, properties.getUi().getBufferSize());
    }

    public void publish(MigrationEvent event) {
        if (event.kind() != MigrationEvent.Kind.PROGRESS) {
            synchronized (buffer) {
                buffer.addLast(event);
                while (buffer.size() > capacity) {
                    buffer.removeFirst();
                }
            }
        }
        for (var subscriber : subscribers) {
            try {
                subscriber.accept(event);
            } catch (RuntimeException ignored) {
                // a broken subscriber must never break a migration
            }
        }
    }

    public void status(String message, Map<String, Object> data) {
        publish(MigrationEvent.of(MigrationEvent.Kind.STATUS, EventType.INFO, message, null, null, null, data));
    }

    public List<MigrationEvent> recent() {
        synchronized (buffer) {
            return new ArrayList<>(buffer);
        }
    }

    public Runnable subscribe(Consumer<MigrationEvent> subscriber) {
        subscribers.add(subscriber);
        return () -> subscribers.remove(subscriber);
    }
}
