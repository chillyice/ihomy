package com.ihomy.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 家庭封面:空串归一为 NULL、换图/清除时才删旧文件 */
class CoverImageUrlTest {

    @Test
    void normalize_trimsAndTurnsBlankIntoNull() {
        assertEquals("/files/202611/abc.jpg", CoverImageUrl.normalize("  /files/202611/abc.jpg  ", null));
        assertNull(CoverImageUrl.normalize("", "ihomy.top"));
        assertNull(CoverImageUrl.normalize("   ", "ihomy.top"));
        assertNull(CoverImageUrl.normalize(null, "ihomy.top"));
    }

    @Test
    void nativeRoundTrip_keepsTheExistingFileAndRelativePath() {
        String old = "/files/files/202612/cover.jpg";
        String saved = CoverImageUrl.normalize("https://ihomy.top" + old, "ihomy.top");
        assertEquals(old, saved);
        assertNull(CoverImageUrl.obsoleteFile(old, saved));
        String changed = CoverImageUrl.normalize("https://ihomy.top/files/new.jpg", "ihomy.top");
        assertEquals(old, CoverImageUrl.obsoleteFile(old, changed));
    }

    @Test
    void normalize_leavesOtherHostsAndStaticImagesAlone() {
        for (String url : new String[]{"https://ihomy.top.example/files/photo.jpg", "https://cdn.example/files/photo.jpg",
                "https://ihomy.top/demo/photo.svg", "/demo/photo.svg"}) {
            assertEquals(url, CoverImageUrl.normalize(url, "ihomy.top"));
        }
    }

    @Test
    void obsoleteFile_onlyWhenCoverActuallyChanged() {
        assertEquals("/files/202610/old.jpg", CoverImageUrl.obsoleteFile("/files/202610/old.jpg", "/files/202611/new.jpg"));
        assertEquals("/files/202610/old.jpg", CoverImageUrl.obsoleteFile("/files/202610/old.jpg", null));
        assertNull(CoverImageUrl.obsoleteFile("/files/202610/old.jpg", "/files/202610/old.jpg"));
        assertNull(CoverImageUrl.obsoleteFile(null, "/files/202611/new.jpg"));
        assertNull(CoverImageUrl.obsoleteFile("", "/files/202611/new.jpg"));
        assertNull(CoverImageUrl.obsoleteFile("  ", null));
    }
}
