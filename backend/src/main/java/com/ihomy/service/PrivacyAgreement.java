package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StorePrivacyMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

/** Account-wide acknowledgement, separate from per-family guardian permissions. */
@Component
public final class PrivacyAgreement {
    private final StorePrivacyMapper privacy;
    private final StoreCaseMapper cases;
    private final Map<String,Object> document;
    private final String version;

    public PrivacyAgreement(StorePrivacyMapper privacy, StoreCaseMapper cases,
                            @Value("${ihomy.store.enabled:false}") boolean dedicated,
                            @Value("${ihomy.store.region:}") String region,
                            @Value("${ihomy.store.backup-days:0}") int backupDays) {
        this.privacy = privacy;
        this.cases = cases;
        JsonNode source = load();
        var edition = source.get("edition");
        var sections = source.get(dedicated ? "dedicated" : "standard");
        // Bind assent to this deployment's text, storage region and backup lifecycle.
        version = StoreAccountService.digest(edition + "\n" + sections + "\n" + region + "\n" + backupDays);
        document = Map.of("version", version, "edition", edition, "sections", sections);
    }

    private static JsonNode load() {
        try (var input = new ClassPathResource("privacy-agreement.json").getInputStream()) {
            return new ObjectMapper().readTree(input);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Map<String,Object> document() {
        return document;
    }

    public String accessState(long user, Long family) {
        return privacy.accessState(user, family, StoreService.VERSION, version);
    }

    public boolean accepted(long user) {
        return privacy.accepted(user, version);
    }

    public void validate(boolean accepted, String submitted) {
        if (!accepted) throw new BizException(ResultCode.BAD_REQUEST, "请先阅读并勾选同意隐私协议");
        if (!version.equals(submitted)) throw new BizException(ResultCode.CONFLICT, "隐私协议已更新，请重新阅读并确认");
    }

    public void record(long user) {
        cases.save(new StoreCaseMapper.Entry(0, "PRIVACY", 0, user, 0, "ACTIVE", version));
    }
}
