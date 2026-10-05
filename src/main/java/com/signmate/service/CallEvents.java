package com.signmate.service;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Local delivery optimization; persisted REST cursors remain the recovery path. */
@Component
public class CallEvents {

    public record Event(UUID callId, String type, Map<String, Object> data) {}

    private final Map<UUID, Set<SseEmitter>> listeners = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID callId, Map<String, Object> state) {
        SseEmitter emitter = new SseEmitter(55000L);

        listeners.computeIfAbsent(callId, (key) -> ConcurrentHashMap.newKeySet()).add(emitter);
        Runnable remove = () ->
            listeners.computeIfPresent(callId, (key, set) -> {
                set.remove(emitter);

                return set.isEmpty() ? null : set;
            });

        emitter.onCompletion(remove);
        emitter.onTimeout(() -> {
            remove.run();
            emitter.complete();
        });
        emitter.onError((error) -> remove.run());

        try {
            emitter.send(SseEmitter.event().name("ready").data(state));
        } catch (IOException error) {
            remove.run();
            emitter.completeWithError(error);
        }

        return emitter;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(Event event) {
        for (SseEmitter emitter : listeners.getOrDefault(event.callId(), Set.of())) {
            try {
                emitter.send(SseEmitter.event().name(event.type()).data(event.data()));
            } catch (IOException | IllegalStateException error) {
                emitter.completeWithError(error);
            }
        }
    }
}
