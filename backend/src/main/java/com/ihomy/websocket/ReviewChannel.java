package com.ihomy.websocket;

import com.ihomy.config.ReviewPlan;
import java.util.Map;
import java.util.Set;

/** Native review sockets carry text and invitation control, never media negotiation. */
public record ReviewChannel(ReviewPlan plan, long actor, long expiresAt) {
    public Map<String,Object> identity() {
        return Map.of("cycle", "review/" + plan.cycle(), "actor", actor, "family", plan.family());
    }

    private boolean peer(Object value) {
        if (!(value instanceof Long || value instanceof Integer)) return false;
        long id = ((Number)value).longValue();
        return id != actor && (id == plan.owner() || id == plan.peer() || id == plan.disposable());
    }

    public boolean permits(String type, Map<?,?> data) {
        if ("ping".equals(type)) return true;
        if ("call-signal".equals(type)) {
            return data.keySet().equals(Set.of("event", "to", "callId")) && peer(data.get("to"))
                    && ("reject".equals(data.get("event")) || "busy".equals(data.get("event")))
                    && data.get("callId") instanceof String id && !id.isBlank() && id.length() <= 64;
        }
        if (!"message".equals(type) || !(data.get("content") instanceof String text)
                || text.isBlank() || text.length() > 2000) return false;
        if (data.keySet().equals(Set.of("content", "dm"))) {
            return data.get("dm") instanceof Map<?,?> dm && dm.size() == 1 && peer(dm.get("userId"));
        }
        Object family = data.get("familyId");
        return data.keySet().equals(Set.of("content", "familyId"))
                && (family instanceof Long || family instanceof Integer)
                && ((Number)family).longValue() == plan.family();
    }

    boolean receives(String type, Map<String,Object> data) {
        if (!"call-signal".equals(type)) return true;
        return peer(data.get("from")) && ("invite".equals(data.get("event"))
                || "leave".equals(data.get("event")) || "end".equals(data.get("event")))
                && data.get("callId") instanceof String id && !id.isBlank() && id.length() <= 64;
    }
}
