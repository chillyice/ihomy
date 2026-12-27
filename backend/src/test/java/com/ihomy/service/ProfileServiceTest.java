package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.BizException;
import com.ihomy.dto.ProfileDTO;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.SecurityHelper;
import jakarta.validation.Validation;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {
    private static final JsonMapper JSON = new JsonMapper();

    @Mock SysUserMapper users;
    @Mock SecurityHelper security;
    private ProfileService service;
    private SysUser user;

    @BeforeAll
    static void mapping() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), SysUser.class);
    }

    @BeforeEach
    void init() {
        service = new ProfileService(users, security);
        user = new SysUser();
        user.setId(41L);
        user.setFamilyId(82L);
        user.setBirthday(LocalDate.of(1980, 5, 6));
        user.setPresenceStatus("AWAY");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private LambdaUpdateWrapper<SysUser> update(String body, String... columns) {
        SysUser refreshed = new SysUser();
        refreshed.setId(user.getId());
        refreshed.setFamilyId(user.getFamilyId());
        when(security.currentUser()).thenReturn(user, refreshed);
        assertSame(refreshed, service.update(JSON.readValue(body, ProfileDTO.class)));
        ArgumentCaptor<LambdaUpdateWrapper<SysUser>> captor = ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        var order = inOrder(security, users);
        order.verify(security).currentUser();
        order.verify(users).update(isNull(SysUser.class), captor.capture());
        order.verify(security).invalidateUser(41L);
        order.verify(security).currentUser();
        verifyNoMoreInteractions(users);
        var delta = captor.getValue();
        assertEquals(List.of(columns), Arrays.stream(delta.getSqlSet().split(","))
                .map(item -> item.split("=")[0].trim()).toList());
        assertTrue(delta.getSqlSegment().contains("id = "));
        assertTrue(delta.getParamNameValuePairs().containsValue(41L));
        return delta;
    }

    @Test
    void nicknameOnlyNeverWritesTheCurrentFamilyOrPresence() {
        var change = update("{\"nickname\":\"  小禾  \"}", "nickname");
        assertTrue(change.getParamNameValuePairs().containsValue("小禾"));
        assertFalse(change.getParamNameValuePairs().containsValue(82L));
        assertEquals(LocalDate.of(1980, 5, 6), user.getBirthday());
    }

    @Test
    void explicitNullClearsBirthdayAndEmptyStringRemovesAvatar() {
        var change = update("{\"avatar\":\"\",\"birthday\":null}", "avatar", "birthday");
        assertTrue(change.getParamNameValuePairs().containsValue(""));
        assertTrue(change.getParamNameValuePairs().containsValue(null));
    }

    @Test
    void dateAndZeroGenderAreBothWritten() {
        var change = update("{\"gender\":0,\"birthday\":\"2000-02-29\"}", "birthday", "gender");
        assertTrue(change.getParamNameValuePairs().containsValue(LocalDate.of(2000, 2, 29)));
        assertTrue(change.getParamNameValuePairs().containsValue(0));
    }

    @Test
    void presenceFlagIsInternalAndAnEmptyPatchDoesNothing() {
        when(security.currentUser()).thenReturn(user);
        var form = JSON.readValue("{\"birthdaySubmitted\":true}", ProfileDTO.class);
        assertFalse(form.isBirthdaySubmitted());
        assertFalse(JSON.writeValueAsString(form).contains("birthdaySubmitted"));
        assertSame(user, service.update(form));
        verifyNoInteractions(users);
        verify(security, never()).invalidateUser(anyLong());
    }

    @Test
    void rejectsBlankNicknameAndOutOfBoundsFields() {
        when(security.currentUser()).thenReturn(user);
        var form = new ProfileDTO();
        form.setNickname("  ");
        assertThrows(BizException.class, () -> service.update(form));
        verifyNoInteractions(users);
        form.setNickname("名".repeat(51));
        form.setAvatar("x".repeat(256));
        form.setGender(3);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertEquals(3, factory.getValidator().validate(form).size());
        }
    }

    @Test
    void anonymousPatchNeverWrites() {
        assertThrows(BizException.class, () -> service.update(new ProfileDTO()));
        verifyNoInteractions(users);
    }
}
