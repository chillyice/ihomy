package com.ihomy.service;

import com.ihomy.mapper.StoreCaseMapper;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import java.time.*;
import java.util.concurrent.*;

@Service
@Slf4j
@Profile("!apple-review")
@ConditionalOnProperty(name="ihomy.apns.enabled", havingValue="true")
public class PushDispatch {
    private final PushRegistry registry;
    private final AppleDelivery apple;
    private final ChatService chat;
    private final NotificationService notices;
    private final StoreCaseMapper safety;
    private final PrivacyAgreement privacy;
    private final ThreadPoolExecutor queue = new ThreadPoolExecutor(1,1,30,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128),Thread.ofPlatform().daemon().name("ihomy-apns").factory(),
            new ThreadPoolExecutor.DiscardPolicy());

    public PushDispatch(PushRegistry registry, AppleDelivery apple, ChatService chat,
                        NotificationService notices, StoreCaseMapper safety, PrivacyAgreement privacy) {
        this.registry=registry;
        this.apple=apple;
        this.chat=chat;
        this.notices=notices;
        this.safety=safety;
        this.privacy=privacy;
    }

    @PreDestroy void close() { queue.shutdownNow(); }

    @TransactionalEventListener(fallbackExecution=true)
    public void committed(PushSignal signal) {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(60);
        queue.execute(() -> {
            try {
                for (String key : registry.targets(signal)) {
                    if (System.nanoTime() > deadline || Thread.currentThread().isInterrupted()) return;
                    send(key,signal,LocalTime.now(ZoneId.of("Asia/Shanghai")));
                }
            } catch (Exception e) { failed(e); }
        });
    }

    boolean allows(PushRegistry.Binding b, PushSignal s, LocalTime now) {
        if (b == null || b.user() <= 0 || b.family() <= 0
                || (b.quiet() && (now.getHour() >= 22 || now.getHour() < 8))
                || (s.family()!=null && s.family()!=b.family())
                || (s.receiver()!=null && s.receiver()!=b.user())
                || (s.sender()!=null && s.sender()==b.user())
                || !"ACTIVE".equals(privacy.accessState(b.user(),b.family()))
                || !notices.isFamilyMember(b.user(),b.family())) return false;
        return switch(s.kind()) {
            case FAMILY -> b.notices() && s.receiver()!=null && s.family()!=null;
            case DM -> b.chat() && s.receiver()!=null && s.sender()!=null
                    && !safety.communicationDenied(b.user(),s.sender(),"DM_DENY")
                    && chat.canChat(s.sender(),b.user());
            case ROOM -> b.chat() && s.family()!=null && s.sender()!=null
                    && !safety.communicationDenied(b.user(),s.sender(),"ROOM_HIDE")
                    && notices.isFamilyMember(s.sender(),b.family());
        };
    }

    void send(String key, PushSignal signal, LocalTime now) {
        try {
            var b=registry.read(key);
            if (!allows(b,signal,now)) return;
            String token=registry.token(b);
            if (!b.equals(registry.read(key))) return;
            int status=apple.send(token,b.lease(),signal.kind()!=PushSignal.Kind.FAMILY);
            if (status==410) registry.invalidate(key,b);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (Exception e) { failed(e); }
    }

    private void failed(Exception error) {
        // Transport errors may contain the device URL. Preserve frames only.
        var redacted = new IllegalStateException(error.getClass().getSimpleName());
        redacted.setStackTrace(error.getStackTrace());
        log.warn("APNs delivery skipped",redacted);
    }
}
