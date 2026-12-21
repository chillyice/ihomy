package com.ihomy.controller;

import com.ihomy.common.BizException;
import com.ihomy.entity.Album;
import com.ihomy.entity.SysUser;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.AlbumService;
import com.ihomy.service.FileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class PhotoShareTest {
    private static final String SHARE = "1234567890abcdef1234567890abcdef-0";
    private static final String KEY = "ihomy:photo:share:3:7:8:" + SHARE;
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final FileService files = mock(FileService.class);
    private final AlbumService albums = mock(AlbumService.class);
    private final SecurityHelper security = mock(SecurityHelper.class);
    private final PhotoController controller = new PhotoController(albums, redis, files, null, null, null, security, null);
    private final MultipartFile[] images = {
            new MockMultipartFile("files", "test.jpg", "image/jpeg", new byte[]{1, 2})
    };

    @BeforeEach
    void prepare() {
        SysUser user = new SysUser();
        user.setId(7L);
        when(security.currentUser()).thenReturn(user);
        when(security.current()).thenReturn(new LoginUser(7L, "user", "MEMBER", 3L));
        Album album = new Album();
        album.setFamilyId(3L);
        when(albums.getById(8L)).thenReturn(album);
    }

    @Test
    @SuppressWarnings("unchecked")
    void retryAfterLostResponseDoesNotWriteAgain() throws Exception {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(KEY, "pending", Duration.ofMinutes(5))).thenReturn(false);
        when(values.get(KEY)).thenReturn("saved", "pending");
        assertThat(controller.upload(8L, images, SHARE).getData()).isEmpty();
        assertThatThrownBy(() -> controller.upload(8L, images, SHARE)).isInstanceOf(BizException.class);
        verifyNoInteractions(files);
    }

    @Test
    void failsBeforeAccessingReceiptsOnForeignAlbumOrMalformedBatch() {
        assertThatThrownBy(() -> controller.upload(8L, images, "bad")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> controller.upload(9L, images, SHARE)).isInstanceOf(BizException.class);
        verifyNoInteractions(redis, files);
    }
}
