package com.ihomy.service;

/** Metadata only. No chat body, account name, file URL or health data crosses this boundary. */
public record PushSignal(Kind kind, Long family, Long receiver, Long sender) {
    @org.springframework.stereotype.Component
    @org.springframework.context.annotation.Profile("!apple-review")
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="ihomy.apns.enabled", havingValue="true")
    public static class Publisher {
        private final org.springframework.context.ApplicationEventPublisher events;
        public Publisher(org.springframework.context.ApplicationEventPublisher events) { this.events=events; }
        public void emit(PushSignal signal) { events.publishEvent(signal); }
    }

    public enum Kind { ROOM, DM, FAMILY }
}
