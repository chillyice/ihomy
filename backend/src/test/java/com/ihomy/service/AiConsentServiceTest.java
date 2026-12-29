package com.ihomy.service;

import com.ihomy.common.AiConst;
import com.ihomy.common.BizException;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.mapper.StoreCaseMapper.Member;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.AiConsentCatalog.Slot;
import com.ihomy.service.AiConsentCatalog.Target;
import com.ihomy.service.AiConsentService.Change;
import com.ihomy.service.AiConsentService.Option;
import com.ihomy.service.AiConsentService.Required;
import com.ihomy.service.FamilyAiConfigService.AiConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiConsentServiceTest {
    private final AiConsentCatalog catalog = mock(AiConsentCatalog.class);
    private final SecurityHelper security = mock(SecurityHelper.class);
    private final LoginUser user = mock(LoginUser.class);
    private final PrivacyAgreement agreement = mock(PrivacyAgreement.class);
    private final StoreCaseMapper cases = mock(StoreCaseMapper.class);
    private final Environment environment = mock(Environment.class);
    private final AiConsentService service = new AiConsentService(catalog, security, cases, agreement, environment);
    private final List<Entry> records = new ArrayList<>();
    private final Map<Slot,Target> targets = new LinkedHashMap<>();
    private final Slot primary = new Slot("CHAT", false);
    private final Slot backup = new Slot("CHAT", true);
    private final AiConfig model = config("https://models.invalid/private-path?test=opaque");
    private final AiConfig alternative = config("https://backup.invalid");

    private AiConfig config(String url) {
        return new AiConfig(url, "synthetic-only", "internal-label", 1000, "LLM", "OPENAI", null);
    }

    private Target target(long id, AiConfig config) {
        return new Target(id, "Home " + id, AiConsentCatalog.origin(config.baseUrl()), config.type(),
                config.provider(), config.baseUrl(), config.model());
    }

    @BeforeEach
    void setUp() {
        when(security.current()).thenReturn(user);
        when(user.getUserId()).thenReturn(7L);
        when(user.getFamilyId()).thenReturn(2L);
        when(cases.members(2)).thenReturn(List.of(new Member(7, "A", "MEMBER", false, false),
                new Member(8, "B", "OWNER", false, true)));
        when(cases.lockUser(7)).thenReturn(7L);
        when(cases.mine(anyLong(), anyLong())).thenReturn(records);
        when(cases.save(any())).thenAnswer(call -> {
            Entry next = call.getArgument(0);
            records.removeIf(e -> e.actorId()==next.actorId() && e.familyId()==next.familyId()
                    && e.kind().equals(next.kind()));
            records.add(next);
            return 1;
        });
        when(agreement.accessState(anyLong(), anyLong())).thenReturn("ACTIVE");
        when(agreement.document()).thenReturn(Map.of("version", "v1"));
        when(catalog.load(eq(2L), nullable(String.class))).thenReturn(targets);
        targets.put(primary, target(12L, model));
        targets.put(backup, target(13L, alternative));
    }

    private Option row(Slot slot) {
        return service.list().options().stream().filter(o -> o.feature().equals(slot.feature())
                && o.fallback()==slot.fallback()).findFirst().orElseThrow();
    }

    private Change decision(Slot slot, String action) {
        return new Change(7L, 2L, slot.feature(), slot.fallback(), action, row(slot).revision());
    }

    private void denied(AiConfig actual) {
        assertThatThrownBy(() -> service.require(2L, "CHAT", actual)).isInstanceOf(Required.class);
    }

    private AiConsentService.AllowAll pendingBatch() {
        var entries = service.list().options().stream().filter(Option::batchable)
                .map(o -> new AiConsentService.BatchEntry(o.feature(),o.fallback(),o.revision())).toList();
        return new AiConsentService.AllowAll(7,2,entries);
    }

    private AiConsentService.RevokeAll withdrawal() {
        var entries = service.list().options().stream().filter(Option::canRevoke)
                .map(o -> new AiConsentService.BatchEntry(o.feature(),o.fallback(),o.revision())).toList();
        return new AiConsentService.RevokeAll(7,2,entries);
    }

    @Test
    void withdrawsBothSlotsForAllUsesIncludingSensitiveContextAndCannotReplay() {
        for (String feature : AiConst.FEATURES) {
            targets.put(new Slot(feature,false),target(12L,model));
            targets.put(new Slot(feature,true),target(13L,alternative));
        }
        service.allowAll(pendingBatch());
        for (boolean fallback : List.of(false,true)) {
            service.change(decision(new Slot(AiConsentCatalog.CONTEXT,fallback),"ALLOW"));
        }
        assertThat(service.authorizeAssistant(2L,model)).isTrue();
        assertThat(service.authorizeAssistant(2L,alternative)).isTrue();
        var command = withdrawal();
        assertThat(command.entries()).hasSize(20);
        var untouched = List.of(
                new Entry(71,primary.kind(),3,7,0,"ACTIVE","other family"),
                new Entry(72,backup.kind(),2,8,0,"ACTIVE","other member"),
                new Entry(73,"GUARDIAN",2,7,8,"ACTIVE","unchanged"));
        records.addAll(untouched);
        service.revokeAll(command);
        assertThat(records).containsAll(untouched);
        assertThat(records.stream().filter(e -> e.actorId()==7 && e.familyId()==2 && e.kind().startsWith("AI_")))
                .hasSize(20).allMatch(e -> e.state().equals("REVOKED"));
        assertThat(withdrawal().entries()).isEmpty();
        denied(model);
        denied(alternative);
        assertThatThrownBy(() -> service.authorizeAssistant(2L,model)).isInstanceOf(Required.class);
        assertThatThrownBy(() -> service.revokeAll(command)).isInstanceOf(BizException.class);
        service.allowAll(pendingBatch());
        assertThat(service.authorizeAssistant(2L,model)).isFalse();
        assertThat(service.authorizeAssistant(2L,alternative)).isFalse();
    }

    @Test
    void withdrawnEvenWhenModelChangedOrRemovedAndNoActiveAgreement() {
        service.allowAll(pendingBatch());
        targets.put(primary,target(14L,model));
        targets.remove(backup);
        assertThat(row(primary).status()).isEqualTo("CHANGED");
        assertThat(row(backup).status()).isEqualTo("UNAVAILABLE");
        var before = withdrawal();
        assertThat(before.entries()).hasSize(2);
        service.revokeAll(before);
        assertThat(withdrawal().entries()).isEmpty();
        targets.put(backup,target(13L,alternative));
        assertThat(row(backup).status()).isEqualTo("REVOKED");
        service.change(decision(primary,"ALLOW"));
        when(agreement.accessState(7,2L)).thenReturn("GUARDIAN");
        assertThat(pendingBatch().entries()).isEmpty();
        service.revokeAll(withdrawal());
        when(agreement.accessState(7,2L)).thenReturn("ACTIVE");
        assertThat(row(primary).status()).isEqualTo("REVOKED");
    }

    @Test
    void rejectsEmptyPartialDuplicateStaleAndForeignWithdrawalListsBeforeWriting() {
        service.allowAll(pendingBatch());
        var command = withdrawal();
        var first = command.entries().getFirst();
        var fake = new AiConsentService.BatchEntry("IMAGE",false,first.revision());
        clearInvocations(cases);
        for (var entries : List.of(List.<AiConsentService.BatchEntry>of(), List.of(first),
                List.of(first,first), List.of(first,fake))) {
            var invalid = new AiConsentService.RevokeAll(7,2,entries);
            assertThatThrownBy(() -> service.revokeAll(invalid)).isInstanceOf(BizException.class);
        }
        assertThatThrownBy(() -> service.revokeAll(new AiConsentService.RevokeAll(8,2,command.entries())))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.revokeAll(new AiConsentService.RevokeAll(7,3,command.entries())))
                .isInstanceOf(BizException.class);
        targets.put(backup,target(99L,alternative));
        assertThatThrownBy(() -> service.revokeAll(command)).isInstanceOf(BizException.class);
        when(environment.matchesProfiles("apple-review")).thenReturn(true);
        assertThatThrownBy(() -> service.revokeAll(command)).isInstanceOf(BizException.class);
        verify(cases,never()).save(any());
    }

    @Test
    void anotherDeviceChangingItsMindInvalidatesTheEntireWithdrawal() {
        service.allowAll(pendingBatch());
        var shown = withdrawal();
        service.change(decision(backup,"REVOKE"));
        service.change(decision(backup,"ALLOW"));
        assertThatThrownBy(() -> service.revokeAll(shown)).isInstanceOf(BizException.class);
        assertThat(row(primary).status()).isEqualTo("ALLOWED");
        assertThat(row(backup).status()).isEqualTo("ALLOWED");
    }

    @Test
    void allowAllConfirmsBothDisplayedDestinationsWithoutGrantingSensitiveContext() {
        var ordinary = new Slot("ASSISTANT",false);
        var sensitive = new Slot(AiConsentCatalog.CONTEXT,false);
        targets.put(ordinary,target(12L,model));
        var request = pendingBatch();
        assertThat(request.entries()).hasSize(3);
        service.allowAll(request);
        assertThat(row(primary).status()).isEqualTo("ALLOWED");
        assertThat(row(backup).status()).isEqualTo("ALLOWED");
        assertThat(row(ordinary).status()).isEqualTo("ALLOWED");
        assertThat(service.authorizeAssistant(2L,model)).isFalse();
        assertThat(row(sensitive).canAllow()).isTrue();
        assertThat(row(sensitive).batchable()).isFalse();
        assertThat(pendingBatch().entries()).isEmpty();
        assertThatThrownBy(() -> service.allowAll(request)).isInstanceOf(BizException.class);
        service.change(decision(sensitive,"ALLOW"));
        service.change(decision(primary,"REVOKE"));
        var onlyWithdrawn = pendingBatch();
        assertThat(onlyWithdrawn.entries()).hasSize(1);
        assertThat(row(primary).status()).isEqualTo("REVOKED");
        service.allowAll(onlyWithdrawn);
        assertThat(row(primary).status()).isEqualTo("ALLOWED");
        assertThat(service.authorizeAssistant(2L,model)).isTrue();
    }

    @Test
    void staleMissingDuplicateAndExtraSlotsNeverStartWriting() {
        var request = pendingBatch();
        var entry = request.entries().getFirst();
        var other = request.entries().getLast();
        var fake = new AiConsentService.BatchEntry(AiConsentCatalog.CONTEXT,false,entry.revision());
        for (var entries : List.of(List.<AiConsentService.BatchEntry>of(), List.of(entry),
                List.of(entry,entry), List.of(entry,fake), List.of(entry,other,fake))) {
            var command = new AiConsentService.AllowAll(7,2,entries);
            assertThatThrownBy(() -> service.allowAll(command)).isInstanceOf(BizException.class);
        }
        targets.put(backup,target(14L,model));
        assertThatThrownBy(() -> service.allowAll(request)).isInstanceOf(BizException.class);
        targets.put(backup,target(13L,alternative));
        targets.put(new Slot("ASSISTANT",false),target(12L,model));
        assertThatThrownBy(() -> service.allowAll(request)).isInstanceOf(BizException.class);
        verify(cases,never()).save(any());
    }

    @Test
    void batchRejectsAnotherMemberFamilyReviewOrChangedPrivacyState() {
        var entries = pendingBatch().entries();
        assertThatThrownBy(() -> service.allowAll(new AiConsentService.AllowAll(8,2,entries)))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.allowAll(new AiConsentService.AllowAll(7,3,entries)))
                .isInstanceOf(BizException.class);
        var request = new AiConsentService.AllowAll(7,2,entries);
        when(agreement.accessState(7,2L)).thenReturn("GUARDIAN");
        assertThatThrownBy(() -> service.allowAll(request)).isInstanceOf(BizException.class);
        when(agreement.accessState(7,2L)).thenReturn("ACTIVE");
        when(environment.matchesProfiles("apple-review")).thenReturn(true);
        assertThatThrownBy(() -> service.allowAll(request)).isInstanceOf(BizException.class);
        verify(cases,never()).save(any());
    }

    @Test
    void withdrawnSinceOpeningDialogCannotBeSilentlyReenabled() {
        var request = pendingBatch();
        service.change(decision(backup,"ALLOW"));
        service.change(decision(backup,"REVOKE"));
        assertThatThrownBy(() -> service.allowAll(request)).isInstanceOf(BizException.class);
        assertThat(row(primary).status()).isEqualTo("ASK");
        assertThat(row(backup).status()).isEqualTo("REVOKED");
    }

    @Test
    void modelConfigurationAndOwnerRightsAreNotConsent() {
        assertThat(row(primary).status()).isEqualTo("ASK");
        denied(model);
        var page = new ObjectMapper().writeValueAsString(service.list());
        assertThat(page).contains("Home 12", "https://models.invalid", "purpose", "data")
                .doesNotContain("private-path", "opaque", "synthetic-only", "internal-label", "OPENAI");
        verify(cases, never()).save(any());
    }

    @Test
    void separatePurposesRecipientsAndPeopleWithImmediateWithdrawalAndReplayProtection() {
        var assistant = new Slot("ASSISTANT", false);
        targets.put(assistant, target(12L, model));
        Change first = decision(primary, "ALLOW");
        service.change(first);
        assertThat(row(primary).status()).isEqualTo("ALLOWED");
        service.require(2L, "CHAT", model);
        denied(alternative);
        assertThatThrownBy(() -> service.require(2L, "ASSISTANT", model)).isInstanceOf(Required.class);
        assertThatThrownBy(() -> service.require(3L, "CHAT", model)).isInstanceOf(Required.class);
        when(user.getUserId()).thenReturn(8L);
        denied(model);
        assertThatThrownBy(() -> service.change(first)).isInstanceOf(BizException.class);
        when(user.getUserId()).thenReturn(7L);
        service.change(decision(backup, "ALLOW"));
        service.change(decision(primary, "REVOKE"));
        denied(model);
        service.require(2L, "CHAT", alternative);
        assertThat(row(primary).status()).isEqualTo("REVOKED");
        assertThatThrownBy(() -> service.change(first)).isInstanceOf(BizException.class);
        assertThat(records).allSatisfy(e -> assertThat(e.note()).doesNotContain("models", "opaque", "internal", "synthetic"));
        service.change(decision(primary, "ALLOW"));
        service.require(2L, "CHAT", model);
    }

    @Test
    void changedPathBindingOrDisclosureRequiresAFreshDecisionAndOldGrantsRemainRevocable() {
        var stale = decision(primary, "ALLOW");
        var replaced = config("https://models.invalid/new-path");
        targets.put(primary, target(12L, replaced));
        assertThatThrownBy(() -> service.change(stale)).isInstanceOf(BizException.class);
        service.change(decision(primary, "ALLOW"));
        denied(model);
        service.require(2L, "CHAT", replaced);
        targets.put(primary, target(15L, replaced));
        assertThat(row(primary).status()).isEqualTo("CHANGED");
        denied(replaced);
        service.change(decision(primary, "ALLOW"));
        when(agreement.document()).thenReturn(Map.of("version", "v2"));
        denied(replaced);
        targets.clear();
        assertThat(row(primary).canAllow()).isFalse();
        assertThat(row(primary).canRevoke()).isTrue();
        service.change(decision(primary, "REVOKE"));
        assertThat(service.list().options()).isEmpty();
    }

    @Test
    void familyChangeInvalidAccessAndReviewHaveNoBypass() {
        Change allow = decision(primary, "ALLOW");
        when(user.getFamilyId()).thenReturn(3L);
        assertThatThrownBy(() -> service.change(allow)).isInstanceOf(BizException.class);
        when(user.getFamilyId()).thenReturn(2L);
        service.change(allow);
        for (String access : List.of("PRIVACY", "GUARDIAN", "SUSPENDED")) {
            when(agreement.accessState(7L, 2L)).thenReturn(access);
            denied(model);
            assertThat(row(primary).canAllow()).isFalse();
        }
        when(agreement.accessState(7L, 2L)).thenReturn("ACTIVE");
        when(cases.members(2)).thenReturn(List.of());
        denied(model);
        when(environment.matchesProfiles("apple-review")).thenReturn(true);
        assertThat(service.list().options()).isEmpty();
        assertThatThrownBy(() -> service.change(allow)).isInstanceOf(BizException.class);
        denied(model);
    }

    @Test
    void backgroundPhotoActorIsBoundToOneJobAndIsRecheckedAfterWithdrawal() {
        var photo = new Slot("PHOTO_CAPTION", false);
        targets.put(photo, target(12L, model));
        service.change(decision(photo, "ALLOW"));
        when(user.getUserId()).thenReturn(8L);
        Runnable send = () -> service.require(2L, "PHOTO_CAPTION", model);
        AiConsentService.runFor(7, 2, send);
        assertThatThrownBy(() -> AiConsentService.runFor(7, 3, send)).isInstanceOf(Required.class);
        assertThatThrownBy(send::run).isInstanceOf(Required.class);
        when(user.getUserId()).thenReturn(7L);
        service.change(decision(photo, "REVOKE"));
        assertThatThrownBy(() -> AiConsentService.runFor(7, 2, send)).isInstanceOf(Required.class);
        assertThatThrownBy(() -> AiConsentService.runFor(7, 2, () -> {
            throw new IllegalStateException();
        })).isInstanceOf(IllegalStateException.class);
        AiConsentService.runFor(8, 2, () -> {});
    }

    @Test
    void noGrantForInvalidAddressMissingActorOrUnknownDecision() {
        targets.put(primary, target(12L, config("https://user@models.invalid")));
        assertThat(row(primary).origin()).isEmpty();
        assertThatThrownBy(() -> service.change(decision(primary, "ALLOW"))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.change(decision(primary, "MAYBE"))).isInstanceOf(BizException.class);
        when(security.current()).thenReturn(null);
        denied(model);
        verify(cases, never()).save(any());
    }

    @Test
    void contextRequiresItsOwnActiveAssistantSlotAndNeverRevivesWithTheParent() {
        var main = new Slot("ASSISTANT", false);
        var secondary = new Slot("ASSISTANT", true);
        var extra = new Slot(AiConsentCatalog.CONTEXT, false);
        targets.put(main, target(12L, model));
        targets.put(secondary, target(13L, alternative));
        assertThat(row(extra).canAllow()).isFalse();
        assertThatThrownBy(() -> service.authorizeAssistant(2L, model)).isInstanceOf(Required.class);
        service.change(decision(main, "ALLOW"));
        service.change(decision(secondary, "ALLOW"));
        assertThat(service.authorizeAssistant(2L, model)).isFalse();
        service.change(decision(extra, "ALLOW"));
        assertThat(service.authorizeAssistant(2L, model)).isTrue();
        assertThat(service.authorizeAssistant(2L, alternative)).isFalse();
        service.change(decision(extra, "REVOKE"));
        assertThat(service.authorizeAssistant(2L, model)).isFalse();
        assertThat(row(main).status()).isEqualTo("ALLOWED");
        service.change(decision(extra, "ALLOW"));
        service.change(decision(main, "REVOKE"));
        assertThatThrownBy(() -> service.authorizeAssistant(2L, model)).isInstanceOf(Required.class);
        service.change(decision(main, "ALLOW"));
        assertThat(service.authorizeAssistant(2L, model)).isFalse();
        assertThat(row(extra).status()).isEqualTo("CHANGED");
    }

    @Test
    void everyConfiguredPurposeHasOneDisclosureAndFitsTheExistingStorage() {
        var purposes = new ArrayList<>(AiConst.FEATURES);
        purposes.add(AiConsentCatalog.CONTEXT);
        assertThat(AiConsentCatalog.USES.keySet()).containsExactlyInAnyOrderElementsOf(purposes);
        AiConsentCatalog.USES.forEach((code, use) -> {
            assertThat(new Slot(code, true).kind()).hasSizeLessThanOrEqualTo(24);
            assertThat(List.of(use.purpose(), use.data(), use.purposeEn(), use.dataEn())).doesNotContain("");
        });
    }
}
