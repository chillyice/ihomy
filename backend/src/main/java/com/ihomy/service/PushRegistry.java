package com.ihomy.service;

import com.ihomy.common.AesUtil;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.security.LoginUser;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Service
@Profile("!apple-review")
@ConditionalOnProperty(name="ihomy.apns.enabled", havingValue="true")
public class PushRegistry {
    static final String PREFIX = "ihomy:push:daily:ios:";
    static final long TTL = 604800;
    private static final String UUID_RE = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";
    public record Device(@NotBlank @Pattern(regexp=UUID_RE) String installation,
                         @NotBlank @Pattern(regexp=UUID_RE) String lease, @Positive long revision,
                         @NotNull @Pattern(regexp="(?:[a-f0-9]{2}){0,256}") String token,
                         boolean chat, boolean family, boolean quiet) {
        @Override public String toString() { return "Device[redacted]"; }
    }
    record Binding(long user, long family, String lease, boolean chat, boolean notices,
                   boolean quiet, String fingerprint, String cipher) {
        String encode() {
            return user+":"+family+":"+lease+":"+chat+":"+notices+":"+quiet+":"+fingerprint+":"+cipher;
        }
        static Binding decode(String value) {
            String[] p = value.split(":",8);
            return new Binding(Long.parseLong(p[0]),Long.parseLong(p[1]),p[2],Boolean.parseBoolean(p[3]),
                    Boolean.parseBoolean(p[4]),Boolean.parseBoolean(p[5]),p[6],p[7]);
        }
        @Override public String toString() { return "Binding[redacted]"; }
    }

    // One active ownership per installation AND per Apple token. Old index entries are never authoritative.
    private static final DefaultRedisScript<Long> UPDATE = new DefaultRedisScript<>("""
        local old = redis.call('GET',KEYS[1])
        local rev = tonumber(redis.call('GET',KEYS[2]) or '0')
        local revoked = tonumber(redis.call('GET',KEYS[6]) or '0')
        if tonumber(ARGV[1]) <= math.max(rev, revoked) then return 0 end
        if ARGV[2] == '' and old and string.sub(old,1,#ARGV[3]) ~= ARGV[3] then
          -- A disable may arrive before its own enable. Fence only that lease, not the current owner.
          redis.call('SET',KEYS[6],ARGV[1],'EX',ARGV[4])
          return 0
        end
        redis.call('SET',KEYS[2],ARGV[1],'EX',ARGV[4])
        if ARGV[2] == '' then redis.call('DEL',KEYS[1]); return 1 end
        redis.call('SET',KEYS[1],ARGV[2],'EX',ARGV[4])
        redis.call('SET',KEYS[3],KEYS[1],'EX',ARGV[4])
        for i=4,5 do
          redis.call('ZREMRANGEBYSCORE',KEYS[i],'-inf',ARGV[5])
          redis.call('ZADD',KEYS[i],ARGV[6],KEYS[1])
          redis.call('EXPIRE',KEYS[i],ARGV[4])
        end
        return 1
        """,Long.class);
    private static final DefaultRedisScript<Long> REMOVE = new DefaultRedisScript<>("""
        if redis.call('GET',KEYS[1]) == ARGV[1] then return redis.call('DEL',KEYS[1]) end
        return 0
        """,Long.class);
    private final StringRedisTemplate redis;
    private final String salt;
    public PushRegistry(StringRedisTemplate redis, @Value("${ihomy.apns.storage-salt}") String salt) {
        this.redis = redis;
        if (Base64.getDecoder().decode(salt).length < 32) throw new IllegalStateException("Invalid push storage configuration");
        this.salt = salt;
    }
    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public boolean update(LoginUser who, Device device) {
        if (who == null || who.getUserId() == null || who.getFamilyId() == null)
            throw new BizException(ResultCode.UNAUTHORIZED);
        long user = who.getUserId(), family = who.getFamilyId();
        boolean enable = device.chat() || device.family();
        if (enable != !device.token().isEmpty() || (enable && device.token().length() < 32)
                || device.revision() > 9007199254740991L) throw new BizException(ResultCode.FORBIDDEN);
        String id = digest(device.installation()), fingerprint = digest(device.token());
        String value = enable ? new Binding(user, family, device.lease(), device.chat(), device.family(),
                device.quiet(), fingerprint, AesUtil.encrypt(device.token(),salt)).encode() : "";
        String owner = user+":"+family+":"+device.lease()+":";
        long now = System.currentTimeMillis()/1000;
        return Long.valueOf(1).equals(redis.execute(UPDATE,List.of(PREFIX+"device:"+id,PREFIX+"rev:"+id,
                PREFIX+"token:"+fingerprint,PREFIX+"user:"+user,PREFIX+"family:"+family,
                PREFIX+"revoked:"+digest(id+":"+owner)),
                Long.toString(device.revision()),value,owner,
                Long.toString(TTL),Long.toString(now),Long.toString(now+TTL)));
    }

    Set<String> targets(PushSignal signal) {
        String key = signal.kind()==PushSignal.Kind.ROOM ? "family:"+signal.family() : "user:"+signal.receiver();
        return redis.opsForZSet().rangeByScore(PREFIX+key,System.currentTimeMillis()/1000+1,Double.POSITIVE_INFINITY);
    }
    Binding read(String key) {
        if (!key.startsWith(PREFIX+"device:")) return null;
        String raw = redis.opsForValue().get(key);
        if (raw == null) return null;
        Binding b = Binding.decode(raw);
        return key.equals(redis.opsForValue().get(PREFIX+"token:"+b.fingerprint())) ? b : null;
    }
    String token(Binding binding) { return AesUtil.decrypt(binding.cipher(),salt); }
    void invalidate(String key, Binding binding) {
        redis.execute(REMOVE,List.of(key),binding.encode());
    }
}
