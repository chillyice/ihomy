package com.ihomy.config;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Set;
import java.util.UUID;

/** Non-secret, operator-controlled deployment contract. Never selected by an HTTP header. */
public record ReviewPlan(Path path, String host, String cycle, long family, long owner, long peer, long disposable) {
    static final String PROFILE = "apple-review";
    static final String FILES = "/srv/ihomy-review/uploads";
    static final String JDBC = "jdbc:mysql://mysql-review:3306/ihomy_review";
    static final Set<String> FIELDS = Set.of("state", "cycle", "host", "family", "owner", "peer", "disposable");

    private static void require(boolean valid) {
        if (!valid) throw new IllegalStateException("Review instance isolation check failed");
    }

    static ReviewPlan load(Path file) {
        try {
            require(file.isAbsolute() && file.normalize().equals(file)
                    && "review.plan".equals(file.getFileName().toString())
                    && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= 1024);
            var fields = new HashMap<String, String>();
            for (String line : Files.readAllLines(file)) {
                String[] pair = line.split("=", -1);
                require(pair.length == 2 && fields.putIfAbsent(pair[0], pair[1]) == null);
            }
            require(fields.keySet().equals(FIELDS) && "ACTIVE".equals(fields.get("state")));
            String host = fields.get("host");
            require(host.length() <= 253 && host.matches("review(?:-[a-z0-9]{1,20})?\\.(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}"));
            String cycle = fields.get("cycle");
            UUID uuid = UUID.fromString(cycle);
            require(uuid.version() == 4 && uuid.variant() == 2 && uuid.toString().equals(cycle));
            for (String field : Set.of("family", "owner", "peer", "disposable"))
                require(fields.get(field).matches("[1-9][0-9]{0,17}"));
            require(Set.of(fields.get("owner"), fields.get("peer"), fields.get("disposable")).size() == 3);
            return new ReviewPlan(file, host, cycle, Long.parseLong(fields.get("family")),
                    Long.parseLong(fields.get("owner")), Long.parseLong(fields.get("peer")),
                    Long.parseLong(fields.get("disposable")));
        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalStateException("Review plan unavailable or invalid");
        }
    }

    public static final class Bootstrap implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override public void initialize(ConfigurableApplicationContext context) {
            Environment env = context.getEnvironment();
            String file = env.getProperty("ihomy.review.plan");
            boolean profile = Arrays.asList(env.getActiveProfiles()).contains(PROFILE);
            String url = env.getProperty("spring.datasource.url", "");
            String redis = env.getProperty("spring.data.redis.host", "");
            String uploads = env.getProperty("file.upload-dir", "");
            if (!profile && file == null && !url.startsWith(JDBC) && !"redis-review".equals(redis)
                    && !FILES.equals(uploads)) return;
            // Do not let a missing override select the normal application's defaults.
            require(profile && env.getActiveProfiles().length == 1 && file != null);
            // Review must never inherit either provider, even if a production override is mounted.
            require(!env.getProperty("ihomy.apns.enabled", Boolean.class, false)
                    && !env.containsProperty("ihomy.apns.key-file")
                    && !env.containsProperty("ihomy.apns.storage-salt")
                    && env.getProperty("ihomy.kitchen.push.private-key", "").isBlank());
            require(JDBC.equals(url) && "redis-review".equals(redis)
                    && "6379".equals(env.getProperty("spring.data.redis.port"))
                    && FILES.equals(uploads) && !env.getProperty("ihomy.store.enabled", Boolean.class, false));
            for (String override : Set.of("spring.datasource.jndi-name", "spring.datasource.hikari.jdbc-url",
                    "spring.datasource.hikari.data-source-class-name", "spring.data.redis.url",
                    "spring.data.redis.cluster.nodes", "spring.data.redis.sentinel.master"))
                require(!env.containsProperty(override));
            ReviewPlan plan = load(Path.of(file));
            context.getBeanFactory().registerSingleton("appleReviewPlan", plan);
        }
    }
}
