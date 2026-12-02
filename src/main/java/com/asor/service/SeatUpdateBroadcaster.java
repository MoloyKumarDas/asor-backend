package com.asor.service;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.asor.dto.EventDtos.SeatUpdate;

/**
 * Real-time seat availability via Server-Sent Events.
 * The Angular app opens {@code new EventSource('/api/events/{id}/stream')} on the event page and gets a
 * "seats" message whenever a seat is held, booked or released.
 * <p>
 * This registry is in-memory, so with several backend instances you would fan messages out through
 * Redis pub/sub or PostgreSQL LISTEN/NOTIFY. The database locks stay correct either way.
 */
@Component
public class SeatUpdateBroadcaster {

    private static final long TIMEOUT_MS = 30 * 60 * 1000L;

    private final Map<Long, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(Long eventId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        List<SseEmitter> list = emitters.computeIfAbsent(eventId, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        Runnable cleanup = () -> list.remove(emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());
        try {
            emitter.send(SseEmitter.event().name("connected").data("ok"));
        } catch (IOException e) {
            cleanup.run();
        }
        return emitter;
    }

    public void publish(SeatUpdate update) {
        List<SseEmitter> list = emitters.get(update.eventId());
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("seats").data(update, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                list.remove(emitter);
            }
        }
    }

    /** Keeps connections alive through proxies and drops dead ones. */
    @Scheduled(fixedDelay = 25_000)
    public void heartbeat() {
        emitters.values().forEach(list -> {
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException e) {
                    list.remove(emitter);
                }
            }
        });
    }
}
