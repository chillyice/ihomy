package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.service.access.ViewerScope;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.regex.Pattern;

/** 新文件独立存放。没有绑定时只能由原上传者在原家庭预览，绑定后以实时物品或房屋权限为准。 */
public final class ItemMedia {
    private ItemMedia() {}

    static final String DIRECTORY = "item-media";
    private static final String PREFIX = "/files/" + DIRECTORY + "/";
    private static final Pattern FILE = Pattern.compile(
            "/files/item-media/[1-9][0-9]*_[1-9][0-9]*/[0-9]+_[a-f0-9-]{36}[.](png|jpg|webp|gif|bmp|heic|avif)");
    private static final Pattern LEGACY = Pattern.compile("/files/files/[0-9]{6}/[^/\\\\?#%]+[.](?i:png|jpeg|jpg|webp|gif|bmp|heic|heif|avif)");

    static String folder(Long familyId, Long userId) {
        if (familyId == null || userId == null) throw new BizException(ResultCode.NOT_FOUND);
        return familyId + "_" + userId;
    }

    public static boolean dedicated(String path) {
        return path != null && path.regionMatches(true, 0, PREFIX, 0, PREFIX.length());
    }

    public static boolean imagePath(String path) {
        return path != null && (FILE.matcher(path).matches() || LEGACY.matcher(path).matches());
    }

    static boolean staged(String path, Long familyId, Long userId) {
        return familyId != null && userId != null && path != null
                && path.startsWith(PREFIX + folder(familyId, userId) + "/") && FILE.matcher(path).matches();
    }

    static void requireUpload(String path, String current, ViewerScope viewer, boolean compatible) {
        if (path == null || path.isEmpty() || Objects.equals(path, current)) return;
        if (staged(path, viewer.familyId(), viewer.userId()) || compatible && LEGACY.matcher(path).matches()) return;
        throw new BizException(ResultCode.BAD_REQUEST, "请重新选择要上传的物品照片或底图");
    }

    /** 依据文件头选择扩展名，不采用客户端传来的文件名或 MIME。 */
    static String extension(MultipartFile file) {
        if (file != null && !file.isEmpty() && file.getSize() <= 30L * 1024 * 1024) {
            try (var in = file.getInputStream()) {
                var bytes = in.readNBytes(32);
                if (bytes.length >= 12) {
                    var prefix = new String(bytes, StandardCharsets.ISO_8859_1);
                    if (prefix.startsWith("\211PNG\r\n\032\n")) return "png";
                    if (prefix.startsWith("\377\330\377")) return "jpg";
                    if (prefix.startsWith("GIF87a") || prefix.startsWith("GIF89a")) return "gif";
                    if (prefix.startsWith("BM")) return "bmp";
                    if (prefix.startsWith("RIFF") && prefix.startsWith("WEBP", 8)) return "webp";
                    if (prefix.startsWith("ftypavif", 4)) return "avif";
                    if (prefix.startsWith("ftypheic", 4) || prefix.startsWith("ftypheix", 4)
                            || prefix.startsWith("ftypmif1", 4)) return "heic";
                }
            } catch (IOException ex) {
                throw new BizException(ResultCode.BAD_REQUEST, "无法读取图片");
            }
        }
        throw new BizException(ResultCode.BAD_REQUEST, "请选择 30 MB 以内的有效图片");
    }
}
