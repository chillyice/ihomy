package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.common.ThirdPartyHttp;
import com.ihomy.dto.MealDTO;
import com.ihomy.mapper.MealMapper;
import com.ihomy.security.LoginUser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.*;
import java.util.*;

import static java.util.Base64.getUrlEncoder;

/** Web Push 只发送无载荷唤醒，菜名等内容留在本机。 */
@Service
@Slf4j
public class MealPush {
    private static final String PREFIX = "ihomy:kitchen:push:";
    private static final String QUEUE = PREFIX + "due";
    private final StringRedisTemplate redis;
    private final MealMapper mapper;
    private final ObjectMapper json;
    private final String publicKey;
    private final String contact;
    private final PrivateKey key;

    public MealPush(StringRedisTemplate redis, MealMapper mapper, ObjectMapper json,
                    @Value("${ihomy.kitchen.push.public-key:}") String publicKey,
                    @Value("${ihomy.kitchen.push.private-key:}") String secret,
                    @Value("${ihomy.kitchen.push.contact:}") String contact) {
        this.redis = redis;
        this.mapper = mapper;
        this.json = json;
        this.contact = contact;
        this.publicKey = publicKey;
        PrivateKey signing = null;
        if (!secret.isBlank()) try {
            byte[] raw = Base64.getUrlDecoder().decode(publicKey);
            if (raw.length != 65 || raw[0] != 4 || !(contact.startsWith("mailto:") || contact.startsWith("https://")))
                throw new IllegalArgumentException("Invalid Web Push configuration");
            signing = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(secret)));
        } catch (GeneralSecurityException | IllegalArgumentException bad) {
            log.warn("厨房 Web Push 配置无效，已停用");
        }
        key = signing;
    }

    public String key() { return key == null ? "" : publicKey; }

    static URI endpoint(String token) {
        if (token == null || token.length() > 2048) throw new IllegalArgumentException();
        URI uri = URI.create(token);
        if (!"https".equals(uri.getScheme()) || uri.getRawUserInfo() != null || uri.getPort() != -1 ||
                uri.getRawFragment() != null || uri.getHost() == null || !uri.getHost().equals(uri.getRawAuthority()))
            throw new IllegalArgumentException();
        String path = uri.getRawPath();
        boolean valid = switch (uri.getHost()) {
            case "fcm.googleapis.com" -> path.startsWith("/fcm/send/") || path.startsWith("/wp/");
            case "updates.push.services.mozilla.com" -> path.startsWith("/wpush/");
            case "web.push.apple.com" -> path.matches("/[a-zA-Z0-9_-]{12,}");
            default -> uri.getHost().matches("[a-z0-9-]+\\.notify\\.windows\\.com") && path.startsWith("/w/");
        };
        if (!valid || path.length() < 12 || path.contains("..")) throw new IllegalArgumentException();
        return uri;
    }

    private static String subscription(long family, long user, String device) {
        return PREFIX+"sub:"+family+":"+user+":"+device;
    }

    public boolean subscribe(LoginUser user, String device, String token) {
        if (user == null || user.getFamilyId() == null ||
                !("MEMBER".equals(user.getRole()) || "OWNER".equals(user.getRole())))
            throw new BizException(ResultCode.FORBIDDEN);
        if (device == null || !device.matches("[a-zA-Z0-9_-]{16,100}")) throw new BizException(ResultCode.BAD_REQUEST);
        String id = subscription(user.getFamilyId(),user.getUserId(),device);
        if (token == null || token.isEmpty()) { redis.delete(id); return false; }
        if (key == null) return false;
        try { endpoint(token); } catch (IllegalArgumentException ex) { throw new BizException(ResultCode.BAD_REQUEST); }
        redis.opsForValue().set(id,token,Duration.ofDays(7));
        return true;
    }

    static Set<Long> times(MealDTO m) {
        Set<Long> due = new TreeSet<>();
        if ("DONE".equals(m.status)) return due;
        for (var alarm : m.alarms) if (alarm.end() > 0) {
            for (int n=0; n<=alarm.repeats(); n++) due.add(alarm.end()+1000L*n*alarm.interval());
        }
        return due;
    }

    @TransactionalEventListener
    public void saved(MealService.Saved event) {
        if (key == null) return;
        var m = event.meal();
        if (m.primaryAccount == null || m.primaryDevice.isBlank() || m.primaryDevice.startsWith("android-") ||
                m.primaryDevice.startsWith("ios-")) return;
        try {
            long now = System.currentTimeMillis();
            for (long end : times(m)) if (end > now - 1500)
                redis.opsForZSet().add(QUEUE,event.family()+":"+m.day+":"+m.slot+":"+end,end);
        } catch (RuntimeException e) { log.error("厨房提醒入队失败",e); }
    }

    private static String encode(byte[] bytes) { return getUrlEncoder().withoutPadding().encodeToString(bytes); }
    String authorization(URI uri, long now) throws GeneralSecurityException {
        String jwt = encode("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8))+"."+
                encode(json.writeValueAsBytes(Map.of("aud","https://"+uri.getHost(),"exp",now/1000+3600,"sub",contact)));
        Signature sig = Signature.getInstance("SHA256withECDSAinP1363Format");
        sig.initSign(key);
        sig.update(jwt.getBytes(StandardCharsets.US_ASCII));
        return "vapid t="+jwt+"."+encode(sig.sign())+", k="+publicKey;
    }

    @Scheduled(fixedDelay = 2000)
    public void run() {
        if (key == null) return;
        long now = System.currentTimeMillis();
        var queue = redis.opsForZSet();
        queue.removeRangeByScore(QUEUE,0,now-120000);
        var due = queue.rangeByScore(QUEUE,now-120000,now,0,16);
        if (due == null) return;
        for (String id : due) {
            String claim = PREFIX+"once:"+id;
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(claim,"1",Duration.ofMinutes(5)))) continue;
            try {
                if (dispatch(id,now)) queue.remove(QUEUE,id);
                else redis.expire(claim,Duration.ofSeconds(10));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                redis.expire(claim,Duration.ofSeconds(10));
                // 第三方异常可能带订阅地址，不记入日志。
                log.warn("厨房 Web Push 暂未送达 ({})",e.getClass().getSimpleName());
            }
        }
    }

    boolean dispatch(String id, long now) throws Exception {
        String[] parts = id.split(":");
        long family = Long.parseLong(parts[0]);
        String raw = mapper.find(family, LocalDate.parse(parts[1]), parts[2]);
        if (raw == null) return true;
        MealDTO m = json.readValue(raw,MealDTO.class);
        if (m.primaryAccount == null || m.primaryDevice.isBlank() || !times(m).contains(Long.valueOf(parts[3]))) return true;
        String sub = subscription(family,m.primaryAccount,m.primaryDevice);
        String token = redis.opsForValue().get(sub);
        if (token == null) return true;
        URI uri = endpoint(token);
        int status = ThirdPartyHttp.pushSignal(uri,authorization(uri,now));
        if (status == 404 || status == 410) redis.delete(sub);
        return status != 429 && status < 500;
    }
}
