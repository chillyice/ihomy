package com.ihomy.service;

import com.ihomy.common.AiConst;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.AiConsentCatalog.Slot;
import com.ihomy.service.AiConsentCatalog.Target;
import com.ihomy.service.FamilyAiConfigService.AiConfig;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

import static com.ihomy.service.StoreAccountService.digest;

/** 当前成员对家庭外部模型的逐用途授权。账号协议、家庭配置权和系统权限均不构成此授权。 */
@Service
@RequiredArgsConstructor
public class AiConsentService {
    private final AiConsentCatalog catalog;
    private final SecurityHelper security;
    private final StoreCaseMapper cases;
    private final PrivacyAgreement agreement;
    private final Environment environment;

    public record Change(@Positive long userId, @Positive long familyId, @NotBlank @Size(max=24) String feature,
                         @NotNull Boolean fallback, @NotNull @Pattern(regexp="ALLOW|REVOKE") String action,
                         @NotNull @Pattern(regexp="[0-9a-f]{64}") String revision) {}

    public record Option(String feature, boolean fallback, String purpose, String data, String purposeEn, String dataEn,
                         String name, String origin, String status, boolean canAllow, boolean canRevoke, String revision) {}

    public record Page(long userId, long familyId, List<Option> options) {}

    static final class Required extends BizException {
        Required() {
            super(ResultCode.BAD_REQUEST, "未向该模型发送数据。请到设置中的「账号与家庭安全」查看 AI 数据授权");
        }
    }

    private record Actor(long user, long family) {}
    private record State(Actor actor, Map<String, Entry> decisions, boolean eligible, String privacyVersion) {}
    private record Choice(Option option, String fingerprint) {}

    // 仅由已校验归属的后台任务传递发起人，绝不传递登录态或缓存授权结果。
    private static final ThreadLocal<Actor> TASK = new ThreadLocal<>();

    static void runFor(long user, long family, Runnable task) {
        if (user <= 0 || family <= 0 || TASK.get() != null) throw new Required();
        TASK.set(new Actor(user, family));
        try {
            task.run();
        } finally {
            TASK.remove();
        }
    }

    private Actor current() {
        var login = security.current();
        if (login == null || login.getUserId() == null) throw new BizException(ResultCode.UNAUTHORIZED);
        return new Actor(login.getUserId(), Objects.requireNonNullElse(login.getFamilyId(), 0L));
    }

    private State state(Actor actor) {
        if (environment.matchesProfiles("apple-review") || actor.family <= 0 || actor.user <= 0
                || cases.members(actor.family).stream().noneMatch(m -> m.id() == actor.user)) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        Map<String, Entry> decisions = new HashMap<>();
        for (Entry e : cases.mine(actor.user, actor.family)) {
            if (e.actorId() == actor.user && e.familyId() == actor.family && e.subjectId() == 0
                    && e.kind().startsWith("AI_")) decisions.put(e.kind(), e);
        }
        return new State(actor, decisions, "ACTIVE".equals(agreement.accessState(actor.user, actor.family)),
                (String) agreement.document().get("version"));
    }

    public Page list() {
        Actor actor = current();
        if (actor.family == 0 || environment.matchesProfiles("apple-review")) {
            return new Page(actor.user, actor.family, List.of());
        }
        var state = state(actor);
        var targets = catalog.load(actor.family, null);
        List<Option> options = new ArrayList<>();
        var purposes = new ArrayList<>(AiConst.FEATURES);
        purposes.add(AiConsentCatalog.CONTEXT);
        for (String feature : purposes) {
            for (boolean fallback : List.of(false, true)) {
                Slot slot = new Slot(feature, fallback);
                var target = targets.get(new Slot(AiConsentCatalog.binding(feature), fallback));
                var value = choice(state, slot, target).option;
                if (target != null || value.canRevoke) options.add(value);
            }
        }
        return new Page(actor.user, actor.family, options);
    }

    @Transactional
    public void change(Change command) {
        var actor = current();
        if (actor.user != command.userId || actor.family != command.familyId || actor.family <= 0
                || environment.matchesProfiles("apple-review") || cases.lockUser(actor.user) == null) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        if (!AiConsentCatalog.USES.containsKey(command.feature) || command.fallback == null) {
            throw new BizException(ResultCode.BAD_REQUEST);
        }
        var state = state(actor);
        var slot = new Slot(command.feature, command.fallback);
        var target = new Slot(AiConsentCatalog.binding(slot.feature()), slot.fallback());
        var choice = choice(state, slot, catalog.load(actor.family, target.feature()).get(target));
        var option = choice.option;
        if (!option.revision.equals(command.revision)) {
            throw new BizException(ResultCode.CONFLICT, "模型或授权状态已变化，请刷新后重新确认");
        }
        boolean allow = "ALLOW".equals(command.action);
        if (allow ? !option.canAllow : !"REVOKE".equals(command.action) || !option.canRevoke) {
            throw new BizException(ResultCode.BAD_REQUEST, "当前无法执行这项授权操作");
        }
        // 随机代次让另一台设备撤回后，先前的同意请求无法再次生效。
        String note = (allow ? choice.fingerprint : "") + "." + UUID.randomUUID();
        cases.save(new Entry(0, slot.kind(), actor.family, actor.user, 0, allow ? "ACTIVE" : "REVOKED", note));
    }

    private Choice choice(State state, Slot slot, Target target) {
        var use = AiConsentCatalog.USES.get(slot.feature());
        var previous = state.decisions.get(slot.kind());
        String name = target == null ? "" : target.label();
        String origin = target == null ? "" : target.origin();
        boolean usable = target != null && !origin.isEmpty() && !name.isBlank()
                && target.model() != null && !target.model().isBlank() && state.privacyVersion != null && state.eligible;
        // 不持久化原始连接信息。路径、参数、模型、名称、用途或协议变更均需重新确认。
        String targetHash = target == null ? "" : hash(target.id(), name, target.type(), target.provider(),
                target.url(), target.model());
        // 绑定同一主备位置的问答授权代次。撤回问答后重新开启，不自动恢复敏感资料权限。
        if (AiConsentCatalog.CONTEXT.equals(slot.feature())) {
            Option base = choice(state, new Slot(AiConst.FEATURE_ASSISTANT, slot.fallback()), target).option;
            usable &= "ALLOWED".equals(base.status);
            targetHash = hash(targetHash, base.revision);
        }
        String fingerprint = hash("ai-consent-v1", state.actor.user, state.actor.family, state.privacyVersion,
                slot.kind(), use.purpose(), use.data(), use.purposeEn(), use.dataEn(), targetHash);
        boolean active = previous != null && "ACTIVE".equals(previous.state());
        boolean granted = usable && active && previous.note() != null && previous.note().startsWith(fingerprint + ".");
        String revision = hash(fingerprint, previous == null ? "" : previous.state(),
                previous == null ? "" : previous.note());
        String status = !usable ? "UNAVAILABLE" : granted ? "ALLOWED" : active ? "CHANGED"
                : previous != null ? "REVOKED" : "ASK";
        Option option = new Option(slot.feature(), slot.fallback(), use.purpose(), use.data(),
                use.purposeEn(), use.dataEn(), name, origin, status, usable && !granted, active, revision);
        return new Choice(option, fingerprint);
    }

    private static String hash(Object... fields) {
        var input = new StringBuilder();
        for (Object field : fields) {
            String s = Objects.toString(field, "");
            input.append(s.length()).append('#').append(s);
        }
        return digest(input.toString());
    }

    /** 每次出站和兼容重试均重新读取。不能沿用外层事务在撤回前创建的快照。 */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public void require(Long family, String feature, AiConfig actual) {
        authorize(family, feature, actual);
    }

    /** 单次读取同一个模型的问答许可和可选的敏感资料许可，问答未授权时直接拒绝。 */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public boolean authorizeAssistant(Long family, AiConfig actual) {
        return authorize(family, AiConst.FEATURE_ASSISTANT, actual);
    }

    private boolean authorize(Long family, String feature, AiConfig actual) {
        try {
            var actor = TASK.get() == null ? current() : TASK.get();
            if (family == null || family != actor.family || feature == null
                    || !AiConsentCatalog.USES.containsKey(feature)) throw new Required();
            var state = state(actor);
            if (!state.eligible) throw new Required();
            for (var entry : catalog.load(family, feature).entrySet()) {
                var slot = entry.getKey();
                if (!feature.equals(slot.feature()) || !entry.getValue().matches(actual)) continue;
                if (!"ALLOWED".equals(choice(state, slot, entry.getValue()).option.status)) throw new Required();
                return AiConst.FEATURE_ASSISTANT.equals(feature) && "ALLOWED".equals(
                        choice(state, new Slot(AiConsentCatalog.CONTEXT, slot.fallback()), entry.getValue()).option.status);
            }
        } catch (RuntimeException ignored) {
            // 身份或授权不可核实时，不尝试其他接收方，不暴露配置错误的细节。
        }
        throw new Required();
    }
}
