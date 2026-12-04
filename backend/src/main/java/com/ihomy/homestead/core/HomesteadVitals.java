package com.ihomy.homestead.core;

/** Persist the minute anchor so polling more frequently never reduces regeneration. */
public record HomesteadVitals(long hp, long at, long reviveAt) {
    public static HomesteadVitals full(long max, long now) { return new HomesteadVitals(max, now, 0); }
    public HomesteadVitals rest(long max, long now) {
        if (reviveAt > now) return this;
        long anchor = reviveAt > 0 ? reviveAt : at;
        // 休养结束即回满血,不再半血出门
        long start = reviveAt > 0 ? max : Math.min(max, hp);
        long minutes = Math.max(0, now - anchor) / 60_000;
        long recovered = Math.min(max, start + minutes * Math.max(1, max / 100));
        return new HomesteadVitals(recovered, recovered == max ? Math.max(now,anchor) : anchor + minutes * 60_000, 0);
    }
    public HomesteadVitals after(long remaining, int tier, long now) {
        return new HomesteadVitals(remaining, now, remaining > 0 ? 0 : now + Math.min(300,60 + 20 * tier) * 1000L);
    }
}
