package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.service.access.ViewerScope;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.HexFormat;

import static org.assertj.core.api.Assertions.*;

class ItemMediaTest {
    private static final String FILE = "/files/item-media/17_21/1711188_03f6c970-dfd4-4db8-a8fa-118936634745.png";

    @Test
    void preSavePreviewAndNewReferencesAreBoundToUploaderAndFamily() {
        var viewer = ViewerScope.of(21L, 17L, false);
        assertThat(ItemMedia.staged(FILE, 17L, 21L)).isTrue();
        assertThat(ItemMedia.staged(FILE, 17L, 99L)).isFalse();
        assertThat(ItemMedia.staged(FILE, 18L, 21L)).isFalse();
        assertThat(ItemMedia.staged(FILE, null, null)).isFalse();
        assertThat(ItemMedia.staged(FILE + "/../test.png", 17L, 21L)).isFalse();
        ItemMedia.requireUpload(FILE, null, viewer, false);
        assertThatThrownBy(() -> ItemMedia.requireUpload(FILE, null, ViewerScope.of(22L,17L,false), true))
                .isInstanceOf(BizException.class);
        // 已绑定的同一张图不阻止合法的协作者只修改资料。
        ItemMedia.requireUpload(FILE, FILE, ViewerScope.of(22L,18L,false), false);
    }

    @Test
    void legacyKitchenUploadAndExistingPhotosRemainAvailable() {
        var viewer = ViewerScope.of(21L, 17L, false);
        String old = "/files/files/202607/110_食材.jpeg";
        ItemMedia.requireUpload(old, null, viewer, true);
        ItemMedia.requireUpload(old, old, viewer, false);
        assertThatThrownBy(() -> ItemMedia.requireUpload(old, null, viewer, false)).isInstanceOf(BizException.class);
        for (String invalid : new String[]{"/files/files/202607/../a.jpg", "/files/files/202607/other/video.mp4", "/files/recipes/17/file.jpg"}) {
            assertThatThrownBy(() -> ItemMedia.requireUpload(invalid, null, viewer, true)).isInstanceOf(BizException.class);
        }
    }

    @Test
    void serverChoosesAnImageExtensionIndependentOfOriginalName() {
        byte[] prefix = HexFormat.of().parseHex("89504e470d0a1a0a0000000d49484452");
        assertThat(ItemMedia.extension(new MockMultipartFile("file","image.html","image/jpeg",prefix))).isEqualTo("png");
        assertThatThrownBy(() -> ItemMedia.extension(new MockMultipartFile("file","floor.png","image/png",new byte[120])))
                .isInstanceOf(BizException.class);
    }
}
