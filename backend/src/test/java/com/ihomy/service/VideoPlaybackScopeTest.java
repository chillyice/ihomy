package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.Video;
import com.ihomy.mapper.VideoMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.access.ViewerScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VideoPlaybackScopeTest {
    private final VideoMapper videos = mock(VideoMapper.class);
    private final SignedUrlService urls = mock(SignedUrlService.class);
    private final AudienceService audience = mock(AudienceService.class);
    private final VideoService service = new VideoService(videos, null, null, null, urls, null, null,
            new ContentAccessService(), audience);
    private final Video video = new Video();

    @BeforeEach
    void prepare() {
        video.setId(11L);
        video.setFamilyId(1L);
        video.setUploaderId(2L);
        video.setVisibility(DictConst.VIS_PRIVATE);
        video.setVideoUrl("/files/automation/demo.mp4");
        video.setDeleted(0);
        when(videos.selectById(11L)).thenReturn(video);
        when(urls.resolve(video.getVideoUrl())).thenReturn("authorized");
    }

    private void denied(ViewerScope viewer) {
        BizException error = assertThrows(BizException.class, () -> service.playUrl(11L, viewer));
        assertEquals(ResultCode.NOT_FOUND.getCode(), error.getCode());
    }

    private void allowed(ViewerScope viewer) {
        assertEquals("authorized", service.playUrl(11L, viewer).get("url"));
    }

    @Test
    void privateVideoChecksTheUploaderAndFamilyOwnerBeforeSigning() {
        denied(ViewerScope.of(3L, 1L, false));
        denied(ViewerScope.guest(1L));
        denied(ViewerScope.of(2L, 8L, true));
        verifyNoInteractions(urls);
        allowed(ViewerScope.of(2L, 1L, false));
        allowed(ViewerScope.of(3L, 1L, true));
    }

    @Test
    void anotherFamilyNeedsAnActiveAudienceAndPrivateCannotBeShared() {
        ViewerScope recipient = ViewerScope.of(7L, 8L, true);
        video.setVisibility(DictConst.VIS_CIRCLE);
        denied(recipient);
        verifyNoInteractions(urls);
        when(audience.sharedTo(ContentKind.VIDEO, 11L, 8L)).thenReturn(true);
        allowed(recipient);
        video.setVisibility(DictConst.VIS_PRIVATE);
        denied(recipient);
        video.setVisibility(DictConst.VIS_CIRCLE);
        when(audience.sharedTo(ContentKind.VIDEO, 11L, 8L)).thenReturn(false);
        denied(recipient);
    }

    @Test
    void guestRequestsStayInTheDemoFamilyAndDeletedVideosStayUnavailable() {
        video.setVisibility(DictConst.VIS_FAMILY);
        denied(ViewerScope.guest(1L));
        allowed(ViewerScope.of(9L, 1L, false));
        video.setVisibility(DictConst.VIS_PUBLIC);
        denied(ViewerScope.guest(null));
        denied(ViewerScope.guest(8L));
        allowed(ViewerScope.guest(1L));
        video.setDeleted(1);
        denied(ViewerScope.of(2L, 1L, true));
    }
}
