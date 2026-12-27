package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.AlbumBackupDTO;
import com.ihomy.dto.AlbumDTO;
import com.ihomy.entity.Album;
import com.ihomy.entity.Family;
import com.ihomy.entity.Photo;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.AlbumMapper;
import com.ihomy.mapper.FamilyMapper;
import com.ihomy.mapper.PhotoMapper;
import com.ihomy.mapper.StorageDeviceMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.access.ViewerScope;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 照片删除即收回分享:接收方不再看到已删照片,恢复也不自动恢复分享。
 */
class AlbumServiceTest {

    private static final Long FAMILY = 2L;
    private static final Long USER = 7L;
    private static final Long PHOTO = 11L;
    private static final Long ALBUM = 12L;

    private final AlbumMapper albumMapper = mock(AlbumMapper.class);
    private final PhotoMapper photoMapper = mock(PhotoMapper.class);
    private final FamilyMapper familyMapper = mock(FamilyMapper.class);
    private final StorageDeviceMapper storageDeviceMapper = mock(StorageDeviceMapper.class);
    private final FileService fileService = mock(FileService.class);
    private final SignedUrlService signedUrlService = mock(SignedUrlService.class);
    private final AlbumMapService albumMapService = mock(AlbumMapService.class);
    private final ThumbnailService thumbnailService = mock(ThumbnailService.class);
    private final AudienceService audienceService = mock(AudienceService.class);
    private final ContentAccessService contentAccess = new ContentAccessService();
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
                assertThat(created.getVisibility()).isEqualTo("PRIVATE");
                assertThat(created.getShareToken()).isNull();
                when(albumMapper.selectByBackupKeyAny(FAMILY, key)).thenReturn(created);
                assertThat(service.backupAlbum(user(USER), FAMILY, key, "改名")).isEqualTo(created);
            }
            var stored = ArgumentCaptor.forClass(Album.class);
            verify(albumMapper, times(3)).insert(stored.capture());
            assertThat(stored.getAllValues()).allSatisfy(a -> {
                assertThat(a.getShareToken()).hasSize(16);
                assertThat(a.getVisibility()).isEqualTo("PRIVATE");
            });
            for (String key : new String[]{"android:", "mac:/path", "ios:" + "x".repeat(57), "windows:abc"}) {
                form.setKey(key);
                assertThat(validator.validate(form)).isNotEmpty();
                assertThatThrownBy(() -> service.backupAlbum(user(USER), FAMILY, key, form.getName()))
                        .isInstanceOf(BizException.class);
            }
        }
    }

    @Test
    void writesHideInactiveLinksWithoutChangingPersistedTokens() {
        var family = new Family();
        family.setId(FAMILY);
        family.setIsPublic(0);
        when(familyMapper.selectById(FAMILY)).thenReturn(family);
        var form = new AlbumDTO();
        form.setName("相册");
        form.setVisibility("PUBLIC");
        Album created = service.create(user(USER), FAMILY, form);
        assertThat(created.getShareToken()).isNull();
        var saved = ArgumentCaptor.forClass(Album.class);
        verify(albumMapper).insert(saved.capture());
        Album stored = saved.getValue();
        assertThat(stored.getShareToken()).hasSize(16);
        stored.setId(ALBUM);
        when(albumMapper.selectById(ALBUM)).thenReturn(stored);
        assertThat(service.update(ALBUM, user(USER), false, form).getShareToken()).isNull();
        family.setIsPublic(1);
        assertThat(service.update(ALBUM, user(USER), false, form).getShareToken()).isEqualTo(stored.getShareToken());
        for (String level : List.of("FAMILY", "CIRCLE", "PRIVATE")) {
            form.setVisibility(level);
            assertThat(service.update(ALBUM, user(USER), false, form).getShareToken()).isNull();
            assertThat(stored.getShareToken()).hasSize(16);
        }
    }

    @Test
    void legacyTypeCannotPublishARestrictedAlbumByRenamingIt() {
        Album a = album("CIRCLE");
        var form = new AlbumDTO();
        form.setName("改名");
        form.setType("public");
        Album result = service.update(ALBUM, user(USER), false, form);
        assertThat(result.getVisibility()).isEqualTo("CIRCLE");
        assertThat(AlbumVisibility.forPhoto(a)).isEqualTo("CIRCLE");
        assertThat(result.getShareToken()).isNull();
        form.setType("private");
        result = service.update(ALBUM, user(USER), false, form);
        assertThat(result.getVisibility()).isEqualTo("PRIVATE");
        assertThat(AlbumVisibility.forPhoto(a)).isEqualTo("PRIVATE");
        assertThat(a.getShareToken()).isEqualTo("album-link");
        verify(audienceService).revokeContent(ContentKind.ALBUM, ALBUM);
        verifyNoInteractions(familyMapper);
    }

    @Test
    void guestCannotBrowseAClosedDemoFamilyOrHiddenRelatives() {
        Album source = album("PUBLIC");
        var family = new Family();
        family.setId(FAMILY);
        family.setIsPublic(0);
        when(familyMapper.selectDefault()).thenReturn(family);
        when(familyMapper.selectById(FAMILY)).thenReturn(family);
        var visitor = ViewerScope.guest(FAMILY);
        assertThat(service.list(visitor)).isEmpty();
        assertThatThrownBy(() -> service.detail(ALBUM, null, visitor)).isInstanceOf(BizException.class);
        family.setIsPublic(1);
        Album relative = new Album();
        relative.setFamilyId(FAMILY);
        relative.setId(15L);
        relative.setVisibility("FAMILY");
        relative.setCreatedBy(USER);
        source.setParentId(15L);
        when(albumMapper.selectById(15L)).thenReturn(relative);
        when(albumMapper.selectList(any())).thenReturn(List.of(relative));
        var data = service.detail(ALBUM, null, visitor);
        assertThat((List<?>) data.get("children")).isEmpty();
        assertThat((List<?>) data.get("parents")).isEmpty();
    }

    @Test
    void restoredBackupKeepsItsVisibilityAndDoesNotExposeTheStoredLink() {
        Album stored = album("FAMILY");
        stored.setDeleted(1);
        when(albumMapper.selectByBackupKeyAny(FAMILY, "ios:device1")).thenReturn(stored);
        Album result = service.backupAlbum(user(USER), FAMILY, "ios:device1", "手机备份");
        verify(albumMapper).restoreByIds(List.of(ALBUM));
        assertThat(result.getDeleted()).isZero();
        assertThat(result.getVisibility()).isEqualTo("FAMILY");
        assertThat(result.getShareToken()).isNull();
        assertThat(stored.getShareToken()).isEqualTo("album-link");
    }

    @Test
    void publicLinkFollowsFamilySettingWithoutChangingStoredTokenOrCover() {
        Album stored = album("PUBLIC");
        stored.setCoverPhotoUrl("/files/cover.jpg");
        when(signedUrlService.resolve("/files/cover.jpg")).thenReturn("signed-cover");
        when(albumMapper.selectOne(any())).thenReturn(stored);
        Family family = new Family();
        family.setId(FAMILY);
        family.setIsPublic(0);
        when(familyMapper.selectById(FAMILY)).thenReturn(family);

        Album hidden = detail();
        assertThat(hidden).isNotSameAs(stored);
        assertThat(hidden.getShareToken()).isNull();
        assertThat(hidden.getCoverPhotoUrl()).isEqualTo("signed-cover");
        assertThat(stored.getShareToken()).isEqualTo("album-link");
        assertThat(stored.getCoverPhotoUrl()).isEqualTo("/files/cover.jpg");
        assertThatThrownBy(() -> service.shared("album-link"))
                .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(ResultCode.NOT_FOUND.getCode()));

        family.setIsPublic(1);
        assertThat(detail().getShareToken()).isEqualTo("album-link");
        assertThat(service.shared("album-link")).containsKey("album");
        verify(albumMapper, never()).updateById(stored);
    }

    @Test
    void noExtraFamilyLookupForNonPublicAlbumsMissingTokensOrGuests() {
        Album stored = album("FAMILY");
        for (String visibility : new String[]{"FAMILY", "CIRCLE", "PRIVATE"}) {
            stored.setVisibility(visibility);
            assertThat(detail().getShareToken()).isNull();
            assertThat(stored.getShareToken()).isEqualTo("album-link");
        }
        stored.setVisibility("PUBLIC");
        stored.setShareToken(" ");
        assertThat(detail().getShareToken()).isNull();
        verifyNoInteractions(familyMapper);

        stored.setShareToken("album-link");
        Family demo = new Family();
        demo.setId(FAMILY);
        demo.setIsPublic(1);
        when(familyMapper.selectDefault()).thenReturn(demo);
        Album guest = (Album) service.detail(ALBUM, null, ViewerScope.guest(FAMILY)).get("album");
        assertThat(guest.getShareToken()).isEqualTo("album-link");
        verify(familyMapper, never()).selectById(FAMILY);
    }

    @Test
    void staleAudienceCannotOpenPrivateAlbumButExplicitFamilyAndCircleSharesStayReadOnly() {
        Album stored = album("PRIVATE");
        SysUser recipient = user(99L);
        recipient.setFamilyId(3L);
        when(audienceService.sharedTo(ContentKind.ALBUM, ALBUM, 3L)).thenReturn(true);
        for (boolean owner : new boolean[]{true, false}) {
            ViewerScope viewer = ViewerScope.of(99L, 3L, owner);
            assertThatThrownBy(() -> service.detail(ALBUM, recipient, viewer))
                    .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(ResultCode.NOT_FOUND.getCode()));
        }
        verifyNoInteractions(photoMapper);
        for (String visibility : new String[]{"FAMILY", "CIRCLE"}) {
            stored.setVisibility(visibility);
            var received = service.detail(ALBUM, recipient, ViewerScope.of(99L, 3L, false));
            assertThat(received).containsEntry("readOnly", true);
            assertThat(((Album) received.get("album")).getShareToken()).isNull();
        }
        verifyNoInteractions(familyMapper);
    }

    @Test
    void enteringAndLeavingPrivateRevokesOldAudienceWithoutRotatingLink() {
        Album stored = album("FAMILY");
        var form = new AlbumDTO();
        form.setName("家庭旅行");
        form.setVisibility("CIRCLE");
        service.update(ALBUM, user(USER), false, form);
        verifyNoInteractions(audienceService);

        form.setVisibility("PRIVATE");
        service.update(ALBUM, user(USER), false, form);
        verify(audienceService).revokeContent(ContentKind.ALBUM, ALBUM);
        form.setVisibility("FAMILY");
        service.update(ALBUM, user(USER), false, form);
        verify(audienceService, times(2)).revokeContent(ContentKind.ALBUM, ALBUM);
        assertThat(stored.getShareToken()).isEqualTo("album-link");
        assertThat(stored.getVisibility()).isEqualTo("FAMILY");
    }

    private Album album(String visibility) {
        Album a = new Album();
        a.setId(ALBUM);
        a.setFamilyId(FAMILY);
        a.setCreatedBy(USER);
        a.setVisibility(visibility);
        a.setShareToken("album-link");
        when(albumMapper.selectById(ALBUM)).thenReturn(a);
        return a;
    }

    private Album detail() {
        return (Album) service.detail(ALBUM, user(USER), ViewerScope.of(USER, FAMILY, false)).get("album");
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
