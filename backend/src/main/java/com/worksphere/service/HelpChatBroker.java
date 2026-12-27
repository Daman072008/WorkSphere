package com.worksphere.service;

import com.worksphere.dto.HelpDtos.HelpMessageDto;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Lightweight in-memory Server-Sent Events (SSE) broker for real-time help request chat.
 * Works natively with Spring MVC + JWT Bearer headers without external CDN/WebSocket brokers.
 */
@Component
public class HelpChatBroker {

    private static final long SSE_TIMEOUT_MS = 30 * 60 * 1000L; // 30 minutes
    private final Map<Long, CopyOnWriteArrayList<SseEmitter>> channels = new ConcurrentHashMap<>();

    public SseEmitter subscribe(Long requestId) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        channels.computeIfAbsent(requestId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        Runnable cleanup = () -> remove(requestId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().name("connected").data("ready"));
        } catch (IOException e) {
            remove(requestId, emitter);
        }
        return emitter;
    }

    public void publishMessage(Long requestId, HelpMessageDto message) {
        List<SseEmitter> list = channels.get(requestId);
        if (list == null || list.isEmpty()) return;

        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("message").data(message));
            } catch (IOException e) {
                remove(requestId, emitter);
            }
        }
    }

    public void publishStatus(Long requestId, String status) {
        List<SseEmitter> list = channels.get(requestId);
        if (list == null || list.isEmpty()) return;

        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("status").data(status));
            } catch (IOException e) {
                remove(requestId, emitter);
            }
        }
    }

    private void remove(Long requestId, SseEmitter emitter) {
        List<SseEmitter> list = channels.get(requestId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                channels.remove(requestId);
            }
        }
    }
}
