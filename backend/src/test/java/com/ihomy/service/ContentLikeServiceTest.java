package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.BizException;
import com.ihomy.entity.Anniversary;
import com.ihomy.entity.ContentLike;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.AnniversaryMapper;
import com.ihomy.mapper.BlogMapper;
import com.ihomy.mapper.ContentLikeMapper;
import com.ihomy.mapper.DiaryMapper;
import com.ihomy.mapper.PhotoMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 亲友圈祝福:跨家庭送达 24h 幂等、自家祝福不通知、谁送了祝福不暴露外部成员账号。
 */
class ContentLikeServiceTest {

    private static final Long OWNER_FAMILY = 2L;
    private static final Long LIKER_FAMILY = 9L;
    private static final Long AUTHOR = 100L;
    private static final Long LIKER = 200L;
    private static final Long ANNIV = 31L;

    private final ContentLikeMapper likeMapper = mock(ContentLikeMapper.class);
    private final BlogMapper blogMapper = mock(BlogMapper.class);
    private final DiaryMapper diaryMapper = mock(DiaryMapper.class);
    private final PhotoMapper photoMapper = mock(PhotoMapper.class);
    private final AnniversaryMapper anniversaryMapper = mock(AnniversaryMapper.class);
    private final SysUserMapper sysUserMapper = mock(SysUserMapper.class);
    private final AudienceService audienceService = mock(AudienceService.class);
    private final ContentAccessService contentAccess = mock(ContentAccessService.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);

    private final ContentLikeService service = new ContentLikeService(likeMapper, blogMapper, diaryMapper,
            photoMapper, anniversaryMapper, sysUserMapper, audienceService, contentAccess,
            notificationService, redis);

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ContentLike.class);
    }

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(anniversaryMapper.selectById(ANNIV)).thenReturn(anniversary(OWNER_FAMILY, "外婆生日"));
        when(audienceService.sharedTo(ContentKind.ANNIVERSARY, ANNIV, LIKER_FAMILY)).thenReturn(true);
    }

    @Test
    void crossFamilyBlessingNotifiesOwnerFamily() {
        when(valueOps.setIfAbsent(anyString(), eq("1"), eq(Duration.ofHours(24)))).thenReturn(true);
        when(audienceService.displayName(OWNER_FAMILY, LIKER_FAMILY)).thenReturn("老屋");

        Map<String, Object> result = service.toggle(LIKER, LIKER_FAMILY, "anniversary", ANNIV);

        assertThat(result).containsEntry("liked", true);
        verify(notificationService).createInFamily(eq(AUTHOR), eq(OWNER_FAMILY), eq("bless"),
                contains("老屋"), eq(ANNIV), eq("anniversary"), eq(ANNIV));
    }

    @Test
    void repeatedBlessingWithin24hDoesNotNotifyAgain() {
        when(valueOps.setIfAbsent(anyString(), eq("1"), eq(Duration.ofHours(24)))).thenReturn(false);

        service.toggle(LIKER, LIKER_FAMILY, "anniversary", ANNIV);

        verify(notificationService, never()).createInFamily(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void ownFamilyBlessingDoesNotNotify() {
        when(anniversaryMapper.selectById(ANNIV)).thenReturn(anniversary(OWNER_FAMILY, "外婆生日"));

        service.toggle(AUTHOR, OWNER_FAMILY, "anniversary", ANNIV);

        verify(notificationService, never()).createInFamily(any(), any(), any(), any(), any(), any(), any());
        verify(valueOps, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void blessersHideMemberNamesForExternalFamilies() {
        ContentLike external = like(LIKER, LIKER_FAMILY);
        ContentLike own = like(AUTHOR, OWNER_FAMILY);
        when(likeMapper.selectList(any())).thenReturn(List.of(external, own));
        SysUser ownUser = user(AUTHOR, "小明");
        when(sysUserMapper.selectBatchIds(any())).thenReturn(List.of(ownUser));
        when(audienceService.familyLabels(eq(OWNER_FAMILY), anyList())).thenReturn(Map.of(
                LIKER_FAMILY, Map.of("familyName", "爸妈家", "alias", "老屋"),
                OWNER_FAMILY, Map.of("familyName", "我家")));

        List<Map<String, Object>> result = service.blessers(OWNER_FAMILY, "anniversary", ANNIV);

        assertThat(result).hasSize(2);
        assertThat(result.get(0)).containsEntry("familyName", "爸妈家").containsEntry("alias", "老屋")
                .containsEntry("memberName", null);
        assertThat(result.get(1)).containsEntry("memberName", "小明");
    }

    @Test
    void blessersRejectOtherFamilies() {
        assertThatThrownBy(() -> service.blessers(LIKER_FAMILY, "anniversary", ANNIV))
                .isInstanceOf(BizException.class);
    }

    private Anniversary anniversary(Long familyId, String name) {
        Anniversary a = new Anniversary();
        a.setId(ANNIV);
        a.setFamilyId(familyId);
        a.setCreatedBy(AUTHOR);
        a.setName(name);
        return a;
    }

    private ContentLike like(Long userId, Long familyId) {
        ContentLike like = new ContentLike();
        like.setUserId(userId);
        like.setFamilyId(familyId);
        return like;
    }

    private SysUser user(Long id, String nickname) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setNickname(nickname);
        return u;
    }
}
