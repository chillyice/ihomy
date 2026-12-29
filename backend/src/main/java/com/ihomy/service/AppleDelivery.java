package com.ihomy.service;

import com.ihomy.common.ThirdPartyHttp;
import io.jsonwebtoken.Jwts;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.Date;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!apple-review")
@ConditionalOnProperty(name="ihomy.apns.enabled", havingValue="true")
public class AppleDelivery {
    private final String team;
    private final String keyId;
    private final ECPrivateKey signing;
    private String bearer;
    private long issued;

    public AppleDelivery(@Value("${ihomy.apns.team-id}") String team,
                         @Value("${ihomy.apns.key-id}") String keyId,
                         @Value("${ihomy.apns.key-file}") String file) {
        this.team = team;
        this.keyId = keyId;
        try {
            Path path = Path.of(file);
            if (!team.matches("[A-Z0-9]{10}") || !keyId.matches("[A-Z0-9]{10}")
                    || !path.isAbsolute() || Files.size(path)>4096) throw new IllegalArgumentException();
            String pem = Files.readString(path).replace("-----BEGIN PRIVATE KEY-----","")
                    .replace("-----END PRIVATE KEY-----","").replaceAll("\\s","");
            signing = (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
            authorization();
        } catch (Exception ignored) {
            throw new IllegalStateException("APNs signing configuration unavailable");
        }
    }

    private synchronized String authorization() {
        long now = System.currentTimeMillis();
        if (bearer == null || now-issued >= 45*60_000L || now < issued) {
            bearer = Jwts.builder().header().keyId(keyId).and().issuer(team).issuedAt(new Date(now))
                    .signWith(signing,Jwts.SIG.ES256).compact();
            issued = now;
        }
        return bearer;
    }

    static String payload(String lease, boolean chat) {
        if (!lease.matches("[a-f0-9-]{36}")) throw new IllegalArgumentException();
        return """
                {"aps":{"alert":{"title":"ihomy","body":"你有新的家庭动态"},"sound":"default"},"lease":"%s","link":"%s"}
                """.formatted(lease,chat ? "/chat" : "/notification");
    }

    int send(String token, String lease, boolean chat) throws Exception {
        return ThirdPartyHttp.applePush(token,authorization(),payload(lease,chat));
    }
}
