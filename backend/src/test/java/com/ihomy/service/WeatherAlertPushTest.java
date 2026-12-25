package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.WeatherConst;
import com.ihomy.entity.Family;
import com.ihomy.entity.SysUserRole;
import com.ihomy.entity.WeatherCredential;
import com.ihomy.mapper.FamilyMapper;
import com.ihomy.mapper.SysUserRoleMapper;
import com.ihomy.mapper.WeatherCredentialMapper;
import com.ihomy.mapper.WeatherLogMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 天气预警主动推送:多家庭成员按「用户」去重,同类型同级别(继续发布换 id)只推一次。
 */
class WeatherAlertPushTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SysUserRole.class);
    }

    @SuppressWarnings("unchecked")
    @Test
    void multiFamilyUserGetsSingleNotificationPerAlertType() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        WeatherCredentialMapper credentialMapper = mock(WeatherCredentialMapper.class);
        WeatherLogMapper weatherLogMapper = mock(WeatherLogMapper.class);
        ParameterService parameterService = mock(ParameterService.class);
        FamilyMapper familyMapper = mock(FamilyMapper.class);
        SysUserRoleMapper sysUserRoleMapper = mock(SysUserRoleMapper.class);
        NotificationService notificationService = mock(NotificationService.class);
        IpGeoService ipGeo = mock(IpGeoService.class);
        WeatherProvider provider = mock(WeatherProvider.class);

        WeatherCredential cred = new WeatherCredential();
        cred.setProvider(WeatherConst.PROVIDER_QWEATHER);
        cred.setPrivateKey("ENC(x)");
        when(credentialMapper.selectOne(any())).thenReturn(cred);
        when(parameterService.decrypt(anyString())).thenReturn("decrypted");

        Family f1 = new Family();
        f1.setId(2L);
        f1.setDeleted(0);
        Family f2 = new Family();
        f2.setId(41L);
        f2.setDeleted(0);
        when(familyMapper.selectList(any())).thenReturn(List.of(f1, f2));

        SysUserRole r1 = new SysUserRole();
        r1.setUserId(6L);
        r1.setFamilyId(2L);
        SysUserRole r2 = new SysUserRole();
        r2.setUserId(7L);
        r2.setFamilyId(2L);
        when(sysUserRoleMapper.selectList(any())).thenReturn(List.of(r1, r2));

        List<Map<String, Object>> alerts = new ArrayList<>();
        alerts.add(alert("id-a", "temp", "寒潮", "蓝色"));
        alerts.add(alert("id-b", "temp", "寒潮", "蓝色")); // 继续发布换 id,同类型同级别
        alerts.add(alert("id-c", "wind", "海上大风", "黄色"));
        when(provider.code()).thenReturn(WeatherConst.PROVIDER_QWEATHER);
        when(provider.alerts(anyString(), any())).thenReturn(alerts);

        SetOperations<String, String> setOps = mock(SetOperations.class);
        Map<String, Set<String>> seen = new HashMap<>();
        when(redis.opsForSet()).thenReturn(setOps);
        when(setOps.add(anyString(), any(String[].class))).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            Object raw = inv.getArgument(1);
            String[] values = raw instanceof String[] arr ? arr : new String[]{(String) raw};
            boolean changed = false;
            for (String v : values) {
                changed |= seen.computeIfAbsent(key, k -> new HashSet<>()).add(v);
            }
            return changed ? 1L : 0L;
        });

        WeatherService service = new WeatherService(redis, credentialMapper, weatherLogMapper,
                parameterService, familyMapper, sysUserRoleMapper, notificationService, ipGeo, List.of(provider));
        service.initProviders();
        service.pushWeatherAlerts();
        service.pushWeatherAlerts();

        // 2 个家庭 × 2 个用户,但按用户去重:每人只收到 寒潮 + 海上大风 各一条,共 4 次
        verify(notificationService, times(4)).create(anyLong(), eq("system"), anyString(), isNull(),
                eq("weather_alert"), isNull());
        verify(notificationService, times(2)).create(eq(6L), eq("system"), anyString(), isNull(),
                eq("weather_alert"), isNull());
        verify(notificationService, times(2)).create(eq(7L), eq("system"), anyString(), isNull(),
                eq("weather_alert"), isNull());
    }

    private static Map<String, Object> alert(String id, String code, String typeName, String level) {
        Map<String, Object> a = new HashMap<>();
        a.put("id", id);
        a.put("code", code);
        a.put("typeName", typeName);
        a.put("level", level);
        a.put("title", "山东省气象台继续发布" + typeName + level + "预警");
        return a;
    }
}
