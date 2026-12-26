package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.dto.AlbumBackupDTO;
import com.ihomy.entity.Album;
import com.ihomy.entity.Photo;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.AlbumMapper;
import com.ihomy.mapper.FamilyMapper;
import com.ihomy.mapper.PhotoMapper;
import com.ihomy.mapper.StorageDeviceMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 照片删除即收回分享:接收方不再看到已删照片,恢复也不自动恢复分享。
 */
class AlbumServiceTest {

    private static final Long FAMILY = 2L;
    private static final Long USER = 7L;
    private static final Long PHOTO = 11L;

    private final AlbumMapper albumMapper = mock(AlbumMapper.class);
    private final PhotoMapper photoMapper = mock(PhotoMapper.class);
    private final FamilyMapper familyMapper = mock(FamilyMapper.class);
    private final StorageDeviceMapper storageDeviceMapper = mock(StorageDeviceMapper.class);
    private final FileService fileService = mock(FileService.class);
    private final SignedUrlService signedUrlService = mock(SignedUrlService.class);
    private final AlbumMapService albumMapService = mock(AlbumMapService.class);
    private final ThumbnailService thumbnailService = mock(ThumbnailService.class);
    private final AudienceService audienceService = mock(AudienceService.class);
    private final ContentAccessService contentAccess = mock(ContentAccessService.class);
    private final AlbumService service = new AlbumService(albumMapper, photoMapper, familyMapper,
            storageDeviceMapper, fileService, signedUrlService, albumMapService, thumbnailService,
            audienceService, contentAccess);

    @Test
    void deletePhotoRevokesShare() {
        when(photoMapper.selectById(PHOTO)).thenReturn(photo());

        service.deletePhoto(PHOTO, user(USER), false);

        verify(photoMapper).softDeleteById(PHOTO);
        verify(audienceService).revokeContent(ContentKind.PHOTO, PHOTO);
    }

    @Test
    void nonUploaderCannotDeletePhotoOrRevokeShare() {
        when(photoMapper.selectById(PHOTO)).thenReturn(photo());

        assertThatThrownBy(() -> service.deletePhoto(PHOTO, user(99L), false))
                .isInstanceOf(BizException.class);

        verify(photoMapper, never()).softDeleteById(PHOTO);
        verify(audienceService, never()).revokeContent(ContentKind.PHOTO, PHOTO);
    }

    @Test
    void backupKeyIsSharedAcrossValidationAndService() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var form = new AlbumBackupDTO();
            form.setName("手机备份");
            for (String prefix : new String[]{"android:", "ios:", "mac:"}) {
                String key = prefix + "a_9-" + "x".repeat(52);
                form.setKey(key);
                assertThat(validator.validate(form)).isEmpty();
                Album created = service.backupAlbum(user(USER), FAMILY, key, form.getName());
                assertThat(created.getFamilyId()).isEqualTo(FAMILY);
                assertThat(created.getBackupKey()).isEqualTo(key);
                assertThat(created.getType()).isEqualTo("private");
                when(albumMapper.selectByBackupKeyAny(FAMILY, key)).thenReturn(created);
                assertThat(service.backupAlbum(user(USER), FAMILY, key, "改名")).isSameAs(created);
                verify(albumMapper).insert(created);
            }
            for (String key : new String[]{"android:", "mac:/path", "ios:" + "x".repeat(57), "windows:abc"}) {
                form.setKey(key);
                assertThat(validator.validate(form)).isNotEmpty();
                assertThatThrownBy(() -> service.backupAlbum(user(USER), FAMILY, key, form.getName()))
                        .isInstanceOf(BizException.class);
            }
        }
    }

    private Photo photo() {
        Photo p = new Photo();
        p.setId(PHOTO);
        p.setFamilyId(FAMILY);
        p.setAuthorId(USER);
        return p;
    }

    private SysUser user(Long id) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setFamilyId(FAMILY);
        return u;
    }
}
