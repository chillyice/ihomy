package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.DictConst;
import com.ihomy.entity.Anniversary;
import com.ihomy.entity.ContentAudience;
import com.ihomy.entity.FamilyAnniversaryMember;
import com.ihomy.mapper.AnniversaryMapper;
import com.ihomy.mapper.ContentAudienceMapper;
import com.ihomy.mapper.FamilyAnniversaryMemberMapper;
import com.ihomy.mapper.SysUserMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 首页纪念日统计:分享来的纪念日只对登录成员计入,并带来源角标字段;游客视图不碰受众表。
 */
class HomeStatsServiceTest {

    private static final Long FAMILY = 2L;
    private static final Long OTHER = 9L;

    private final SysUserMapper userMapper = mock(SysUserMapper.class);
    private final AnniversaryMapper anniversaryMapper = mock(AnniversaryMapper.class);
    private final FamilyAnniversaryMemberMapper memberMapper = mock(FamilyAnniversaryMemberMapper.class);
    private final ContentAudienceMapper audienceMapper = mock(ContentAudienceMapper.class);
    private final HomeStatsService service =
            new HomeStatsService(userMapper, anniversaryMapper, memberMapper, audienceMapper);

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Anniversary.class);
        TableInfoHelper.initTableInfo(assistant, FamilyAnniversaryMember.class);
        TableInfoHelper.initTableInfo(assistant, ContentAudience.class);
    }

    @Test
    void sharedAnniversaryJoinsMemberStatsWithSource() {
        LocalDate next = LocalDate.now().plusDays(6);
        Anniversary own = anniversary(1L, FAMILY, "我们的纪念日", next.plusDays(5));
        Anniversary shared = anniversary(2L, OTHER, "外婆生日", next);
        when(userMapper.countActiveMembers(FAMILY)).thenReturn(3L);
        when(anniversaryMapper.selectList(any())).thenReturn(List.of(own));
        when(memberMapper.selectList(any())).thenReturn(List.of());
        when(audienceMapper.selectList(any())).thenReturn(List.of(audienceRow(2L, OTHER)));
        when(anniversaryMapper.selectBatchIds(List.of(2L))).thenReturn(List.of(shared));
        when(audienceMapper.selectSharedSources(eq("anniversary"), eq(FAMILY), anyList()))
                .thenReturn(List.of(Map.of("contentId", 2L, "familyName", "爸妈家", "alias", "老屋")));

        Map<String, Object> stats = service.getStats(FAMILY, true);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> events = (List<Map<String, Object>>) stats.get("upcomingEvents");
        assertThat(events).hasSize(2);
        assertThat(events.get(0)).containsEntry("id", 2L).containsEntry("label", "外婆生日")
                .containsEntry("readOnly", true);
        @SuppressWarnings("unchecked")
        Map<String, Object> source = (Map<String, Object>) events.get(0).get("sharedFrom");
        assertThat(source).containsEntry("alias", "老屋").containsEntry("familyName", "爸妈家");
        assertThat(events.get(1)).doesNotContainKey("readOnly");
    }

    @Test
    void guestViewDoesNotReadAudienceRows() {
        when(userMapper.countActiveMembers(FAMILY)).thenReturn(3L);
        when(anniversaryMapper.selectList(any())).thenReturn(List.of());
        when(memberMapper.selectList(any())).thenReturn(List.of());

        Map<String, Object> stats = service.getStats(FAMILY, false);

        assertThat((List<?>) stats.get("upcomingEvents")).isEmpty();
        verify(audienceMapper, never()).selectList(any());
        verify(audienceMapper, never()).selectSharedSources(anyString(), any(), anyList());
    }

    private Anniversary anniversary(Long id, Long familyId, String name, LocalDate next) {
        Anniversary a = new Anniversary();
        a.setId(id);
        a.setFamilyId(familyId);
        a.setName(name);
        a.setCalendar("solar");
        a.setMonth(next.getMonthValue());
        a.setDay(next.getDayOfMonth());
        a.setRecurring(DictConst.RECUR_YEARLY);
        a.setIsLeap(0);
        return a;
    }

    private ContentAudience audienceRow(Long contentId, Long ownerFamilyId) {
        ContentAudience row = new ContentAudience();
        row.setContentType("anniversary");
        row.setContentId(contentId);
        row.setOwnerFamilyId(ownerFamilyId);
        row.setTargetType(DictConst.AUDIENCE_FAMILY);
        row.setTargetId(FAMILY);
        return row;
    }
}
