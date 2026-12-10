package com.ihomy.service;

import com.ihomy.common.DictConst;
import com.ihomy.dto.CommentDTO;
import com.ihomy.entity.Blog;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.BlogMapper;
import com.ihomy.mapper.CommentMapper;
import com.ihomy.mapper.DiaryMapper;
import com.ihomy.mapper.PhotoMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 跨家庭回复通知分桶:只落内容所属家庭或回复者自家;被回复人属于第三个家庭时不扩散。
 */
class CommentServiceTest {

    private static final Long OWNER_FAMILY = 9L;
    private static final Long REPLIER_FAMILY = 2L;
    private static final Long OTHER_FAMILY = 3L;
    private static final Long BLOG_ID = 50L;

    private final CommentMapper commentMapper = mock(CommentMapper.class);
    private final SysUserMapper userMapper = mock(SysUserMapper.class);
    private final BlogMapper blogMapper = mock(BlogMapper.class);
    private final DiaryMapper diaryMapper = mock(DiaryMapper.class);
    private final PhotoMapper photoMapper = mock(PhotoMapper.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final AudienceService audienceService = mock(AudienceService.class);
    private final ContentAccessService contentAccess = mock(ContentAccessService.class);
    private final CommentService service = new CommentService(commentMapper, userMapper, blogMapper, diaryMapper,
            photoMapper, notificationService, audienceService, contentAccess);

    @Test
    void replyToOwnerFamilyMemberLandsInOwnerFamily() {
        givenSharedBlog();
        when(notificationService.isFamilyMember(300L, OWNER_FAMILY)).thenReturn(true);

        service.create(user(REPLIER_FAMILY), reply(300L));

        verify(notificationService).createInFamily(eq(300L), eq(OWNER_FAMILY), eq("reply"),
                contains("谢谢"), isNull(), eq("blog"), eq(BLOG_ID));
        verify(notificationService, never()).createInFamily(any(), eq(REPLIER_FAMILY), any(), any(), any(), any(), any());
    }

    @Test
    void replyToOwnFamilyMemberStaysInReplierFamily() {
        givenSharedBlog();
        when(notificationService.isFamilyMember(301L, OWNER_FAMILY)).thenReturn(false);
        when(notificationService.isFamilyMember(301L, REPLIER_FAMILY)).thenReturn(true);

        service.create(user(REPLIER_FAMILY), reply(301L));

        verify(notificationService).createInFamily(eq(301L), eq(REPLIER_FAMILY), eq("reply"),
                contains("谢谢"), isNull(), eq("blog"), eq(BLOG_ID));
    }

    @Test
    void replyToThirdFamilyMemberIsDropped() {
        givenSharedBlog();
        when(notificationService.isFamilyMember(302L, OWNER_FAMILY)).thenReturn(false);
        when(notificationService.isFamilyMember(302L, REPLIER_FAMILY)).thenReturn(false);
        when(notificationService.isFamilyMember(302L, OTHER_FAMILY)).thenReturn(false);

        service.create(user(REPLIER_FAMILY), reply(302L));

        verify(notificationService, never()).createInFamily(any(), any(), any(), any(), any(), any(), any());
    }

    private void givenSharedBlog() {
        Blog blog = new Blog();
        blog.setId(BLOG_ID);
        blog.setAuthorId(100L);
        blog.setFamilyId(OWNER_FAMILY);
        blog.setVisibility(DictConst.VIS_CIRCLE);
        when(blogMapper.selectById(BLOG_ID)).thenReturn(blog);
        when(audienceService.sharedTo(ContentKind.BLOG, BLOG_ID, REPLIER_FAMILY)).thenReturn(true);
    }

    private CommentDTO reply(Long replyToUserId) {
        CommentDTO dto = new CommentDTO();
        dto.setContentType("blog");
        dto.setContentId(BLOG_ID);
        dto.setParentId(1L);
        dto.setReplyToUserId(replyToUserId);
        dto.setContent("谢谢你的分享");
        return dto;
    }

    private SysUser user(Long familyId) {
        SysUser u = new SysUser();
        u.setId(7L);
        u.setFamilyId(familyId);
        return u;
    }
}
