package com.ihomy.service;

import com.ihomy.common.DictConst;
import com.ihomy.entity.Album;

/** 普通相册、手机备份和设备映射使用同一份可见性规则。 */
final class AlbumVisibility {
    private AlbumVisibility() {}

    static String of(Album album) {
        String visibility = album.getVisibility();
        if (visibility != null && !visibility.isBlank()) return visibility;
        return "private".equalsIgnoreCase(album.getType()) ? DictConst.VIS_PRIVATE : DictConst.VIS_PUBLIC;
    }

    /** 旧版 type 只能表达两档。原有家庭或亲友圈相册不能因旧客户端回传 public 而扩大范围。 */
    static void apply(Album album, String visibility, String type) {
        String next;
        if (visibility != null && !visibility.isBlank()) {
            next = DictConst.visibility(visibility);
        } else if ("private".equalsIgnoreCase(type)) {
            next = DictConst.VIS_PRIVATE;
        } else if ("public".equalsIgnoreCase(type) && DictConst.VIS_PRIVATE.equals(of(album))) {
            next = DictConst.VIS_PUBLIC;
        } else {
            next = of(album);
        }
        album.setVisibility(next);
        album.setType(DictConst.VIS_PRIVATE.equals(next) ? "private" : "public");
    }

    static String forPhoto(Album album) {
        return switch (of(album)) {
            case DictConst.VIS_PUBLIC -> DictConst.VIS_PUBLIC;
            case DictConst.VIS_CIRCLE -> DictConst.VIS_CIRCLE;
            case DictConst.VIS_PRIVATE -> DictConst.VIS_PRIVATE;
            default -> DictConst.VIS_FAMILY;
        };
    }
}
