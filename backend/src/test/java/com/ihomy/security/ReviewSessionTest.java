package com.ihomy.security;

import com.ihomy.config.ReviewPlan;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReviewSessionTest {
    private JwtUtils sessions(String ephemeral, String cycle) {
        var jwt = new JwtUtils();
        ReflectionTestUtils.setField(jwt, "secret", ephemeral);
        ReflectionTestUtils.setField(jwt, "accessExpire", 300L);
        ReflectionTestUtils.setField(jwt, "refreshExpire", 600L);
        ReflectionTestUtils.setField(jwt, "widgetExpire", 600L);
        if (cycle != null) jwt.bindReview(new ReviewPlan(null, "review.example.invalid", cycle, 71, 711, 712, 713));
        jwt.init();
        return jwt;
    }

    @Test void evenIdenticalSyntheticIdentitiesAndSigningMaterialCannotCrossCycles() {
        String ephemeral = UUID.randomUUID().toString() + UUID.randomUUID();
        var normal = sessions(ephemeral, null);
        var first = sessions(ephemeral, UUID.randomUUID().toString());
        var next = sessions(ephemeral, UUID.randomUUID().toString());
        var instances = java.util.List.of(normal, first, next);
        for (var origin : instances) {
            for (String value : java.util.List.of(origin.generateAccessToken(711L, "sample", "OWNER", 71L, false),
                    origin.generateAccessToken(711L, "sample", "OWNER", 71L, true),
                    origin.generateRefreshToken(711L, "sample", 71L),
                    origin.generateWidgetToken(711L, "sample", "OWNER", 71L),
                    origin.generateWallpaperToken(711L, "sample", 71L))) {
                for (var target : instances) assertEquals(origin == target, target.isValid(value));
            }
        }
    }
}
