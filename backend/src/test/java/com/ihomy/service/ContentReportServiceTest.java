package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.entity.*;
import com.ihomy.mapper.*;
import com.ihomy.service.access.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ContentReportServiceTest {
    private final BlogMapper blogs = mock(BlogMapper.class);
    private final CommentMapper comments = mock(CommentMapper.class);
    private final PhotoMapper photos = mock(PhotoMapper.class);
    private final AlbumMapper albums = mock(AlbumMapper.class);
    private final AudienceService audience = mock(AudienceService.class);
    private final ViewerScope viewer = ViewerScope.of(1L,11L,false);
    private final ContentReportService reports = new ContentReportService(blogs,photos,albums,comments,
            new ContentAccessService(), audience);

    @Test void commentsFollowParentAndCannotTargetSelf() {
        Blog blog = new Blog();
        blog.setFamilyId(22L);
        blog.setVisibility("CIRCLE");
        blog.setAuthorId(3L);
        when(blogs.selectById(8L)).thenReturn(blog);
        Comment item = new Comment();
        item.setContentId(8L);
        item.setContentType("blog");
        item.setAuthorId(4L);
        when(comments.selectById(5L)).thenReturn(item);
        assertThrows(BizException.class, () -> reports.author("COMMENT",5,viewer));
        when(audience.sharedTo(ContentKind.BLOG,8L,11L)).thenReturn(true);
        assertEquals(4L, reports.author("COMMENT",5,viewer));
        assertEquals(3L, reports.author("BLOG",8,viewer));
        item.setAuthorId(1L);
        assertThrows(BizException.class, () -> reports.author("COMMENT",5,viewer));
        blog.setVisibility("PRIVATE");
        assertThrows(BizException.class, () -> reports.author("BLOG",8,viewer));
        assertThrows(BizException.class, () -> reports.author("BLOG",8,ViewerScope.publicView(22L)));
    }

    @Test void photoMustBelongToAccessibleAlbum() {
        Album album = new Album();
        album.setFamilyId(22L);
        album.setCreatedBy(8L);
        album.setVisibility("CIRCLE");
        Photo photo = new Photo();
        photo.setAuthorId(9L);
        photo.setAlbumId(30L);
        photo.setFamilyId(22L);
        photo.setVisibility("FAMILY");
        when(photos.selectById(20L)).thenReturn(photo);
        when(albums.selectById(30L)).thenReturn(album);
        assertThrows(BizException.class, () -> reports.author("PHOTO",20,viewer));
        when(audience.sharedTo(ContentKind.ALBUM,30L,11L)).thenReturn(true);
        assertEquals(9L, reports.author("PHOTO",20,viewer));
        photo.setVisibility("PRIVATE");
        assertThrows(BizException.class, () -> reports.author("PHOTO",20,viewer));
        photo.setVisibility("PUBLIC");
        photo.setFamilyId(33L);
        assertThrows(BizException.class, () -> reports.author("PHOTO",20,viewer));
    }
}
