package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.GameSaveName;
import com.ihomy.common.PhotoThumbnail;
import com.ihomy.common.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/**
 * 文件存储(本地磁盘,V4.1 分类目录):
 * - 通用上传:音乐(audio/*)进 {uploadDir}/music/,其余进 {uploadDir}/files/{yyyyMM}
 * - 相册图片:进 {uploadDir}/pictures/{相册名}/(相册名为空则平铺)
 * - 视频/海报:进 {uploadDir}/videos/   (上传时影片名不可知,平铺+时间戳前缀)
 * 返回可经 /files/ 访问的 URL。目标目录由 nginx /files/ 托管,开发期经 /api/files/。
 *
 * 性能:大文件(视频/海报)用流式 transferTo,不再 getBytes() 全量入堆,
 * 生产 -Xmx384m 上传 200MB 视频不再 OOM。小文件仍走 byte[] 重载(简单)。
 */
@Slf4j
@Service
public class FileService {

    @Value("${file.upload-dir}")
    private String uploadDir;

    @Value("${file.url-prefix}")
    private String urlPrefix;

    private static final Set<String> RECIPE_MEDIA = Set.of(
            "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "avif",
            "mp4", "mov", "m4v", "webm", "3gp", "m4a", "aac", "wav", "mp3", "ogg");

    /** 物品照片和户型底图使用独立目录，避免未绑定时经通用图片权限读取。 */
    public String uploadItemImage(MultipartFile file, Long familyId, Long userId) {
        String ext = ItemMedia.extension(file);
        String url = saveTo(file, UUID.randomUUID() + "." + ext, ItemMedia.DIRECTORY,
                ItemMedia.folder(familyId, userId), null);
        generateThumbIfImage(url, "image/" + ext);
        return url;
    }

    /** 步骤媒体按当前家庭分目录，不暴露原始文件名，也不进入通用音乐库。 */
    public String uploadRecipeMedia(MultipartFile file, Long familyId) {
        if (familyId == null) throw new BizException(ResultCode.FORBIDDEN);
        String name = file.getOriginalFilename();
        String type = file.getContentType();
        String ext = name == null || !name.contains(".") ? ""
                : name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (file.isEmpty() || !RECIPE_MEDIA.contains(ext) || (type != null
                && !type.startsWith("image/") && !type.startsWith("video/") && !type.startsWith("audio/")
                && !"application/octet-stream".equals(type))) {
            throw new BizException(ResultCode.BAD_REQUEST, "请选择照片、视频或语音文件");
        }
        return saveTo(file, UUID.randomUUID() + "." + ext, "recipes", familyId.toString(), null);
    }

    /** 通用上传:音乐按内容类型识别进 music/,其余按月分类进 files/ */
    public String upload(byte[] bytes, String originalName, String contentType) {
        if (contentType != null && contentType.startsWith("audio/")) {
            return saveTo(bytes, originalName, "music", null, null);
        }
        String yyyyMM = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        return saveTo(bytes, originalName, "files", yyyyMM, null);
    }

    /** 相册图片上传:按相册名建子目录(相册名为空时平铺) */
    public String upload(byte[] bytes, String originalName, String contentType, Long albumId, String albumName) {
        String url = saveTo(bytes, originalName, "pictures", albumName, albumId);
        generateThumbIfImage(url, contentType);
        return url;
    }

    /** 视频/海报上传:统一进 videos/ 平铺 */
    public String uploadVideo(byte[] bytes, String originalName, String contentType) {
        return saveTo(bytes, originalName, "videos", null, null);
    }

    /** 通用上传(流式):大文件优先用这个,避免 getBytes() 全量入堆 */
    public String upload(MultipartFile file, String originalName, String contentType) {
        if (contentType != null && contentType.startsWith("audio/")) {
            return saveTo(file, originalName, "music", null, null);
        }
        String yyyyMM = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        String url = saveTo(file, originalName, "files", yyyyMM, null);
        generateThumbIfImage(url, contentType);
        return url;
    }

    /** 通用上传(本地文件源,流式 Files.copy):MultipartFile 已被 transferTo 消费后用这个 */
    public String upload(Path source, String originalName, String contentType) {
        if (contentType != null && contentType.startsWith("audio/")) {
            return saveTo(source, originalName, "music", null, null);
        }
        String yyyyMM = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        String url = saveTo(source, originalName, "files", yyyyMM, null);
        generateThumbIfImage(url, contentType);
        return url;
    }

    /** 相册图片上传(流式) */
    public String upload(MultipartFile file, String originalName, String contentType, Long albumId, String albumName) {
        String url = saveTo(file, originalName, "pictures", albumName, albumId);
        generateThumbIfImage(url, contentType);
        return url;
    }

    /** 相册图片上传(本地文件源,流式 Files.copy):外部抓图先落临时文件再转存用这个 */
    public String upload(Path source, String originalName, String contentType, Long albumId, String albumName) {
        String url = saveTo(source, originalName, "pictures", albumName, albumId);
        generateThumbIfImage(url, contentType);
        return url;
    }

    /** 视频/海报上传(流式) */
    public String uploadVideo(MultipartFile file, String originalName, String contentType) {
        return saveTo(file, originalName, "videos", null, null);
    }

    /** 电子书上传(流式):存 books/{yyyyMM}/ */
    public String uploadBook(MultipartFile file, String originalName, String contentType) {
        String yyyyMM = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        return saveTo(file, originalName, "books", yyyyMM, null);
    }

    /** 小游戏上传(流式):存 games/{游戏名}/ 平铺 */
    public String uploadGame(MultipartFile file, String gameName) {
        return saveTo(file, file.getOriginalFilename(), "games", gameName, null);
    }

    /**
     * 桌面游戏安装包上传(流式):存 games/{游戏名}/ 平铺。
     * 唯一允许 .exe/.msi 的入口(其余上传仍被扩展名黑名单挡住);文件由成员下载到自己电脑安装。
     */
    public String uploadDesktopGame(MultipartFile file, String gameName) {
        return saveTo(file, file.getOriginalFilename(), "games", gameName, null, true);
    }

    /**
     * 小游戏目录:{uploadDir}/games/{游戏名},由游戏文件 URL 反推。
     * URL 不在 /files/games/<一层目录>/ 下(外链、历史数据)时返回 null。
     */
    public Path gameDirectory(String gameFileUrl) {
        if (gameFileUrl == null) return null;
        String prefix = urlPrefix.replaceAll("/+$", "");
        if (!gameFileUrl.startsWith(prefix + "/games/")) return null;
        Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path gamesRoot = root.resolve("games");
        String rel = gameFileUrl.substring(prefix.length()).replace('\\', '/').replaceFirst("^/+", "");
        Path dir = root.resolve(rel).normalize().getParent();
        if (dir == null || dir.equals(gamesRoot) || !dir.startsWith(gamesRoot)) return null;
        return dir;
    }

    /** 成员存档目录 {游戏目录}/saves/u{成员id},不存在时创建;每个成员只读写自己的目录 */
    public Path gameSaveDir(Path gameDir, Long userId) {
        Path dir = gameSaveRoot(gameDir).resolve("u" + userId);
        try {
            Files.createDirectories(dir);
            return dir;
        } catch (IOException e) {
            log.error("存档目录创建失败", e);
            throw new RuntimeException("存档目录创建失败");
        }
    }

    /** 存档总目录 {游戏目录}/saves(建目录/清理用,业务读写一律走成员子目录) */
    private Path gameSaveRoot(Path gameDir) {
        return gameDir.resolve("saves");
    }

    /**
     * 归置 V11.2 的共享存档:旧实现把存档直接放在 saves/ 根下(全家共用一份),
     * 现在按成员隔离。首次访问时把根下文件搬进游戏导入者的成员目录,同名文件不覆盖。
     * 只处理普通文件(成员子目录不会被误搬);幂等,搬空后无操作。
     */
    public void migrateLegacyGameSaves(Path gameDir, Long ownerUserId) {
        Path root = gameSaveRoot(gameDir);
        if (ownerUserId == null || !Files.isDirectory(root)) return;
        List<Path> legacy;
        try (Stream<Path> files = Files.list(root)) {
            legacy = files.filter(Files::isRegularFile)
                    .filter(p -> GameSaveName.allowed(p.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            log.warn("读取历史存档失败(忽略): {}", root);
            return;
        }
        if (legacy.isEmpty()) return;
        Path targetDir = gameSaveDir(gameDir, ownerUserId);
        for (Path p : legacy) {
            Path target = targetDir.resolve(p.getFileName().toString());
            try {
                if (Files.exists(target)) {
                    Files.deleteIfExists(p);
                } else {
                    Files.move(p, target);
                }
                log.info("历史存档已归属到成员目录: {}", target);
            } catch (IOException e) {
                log.warn("历史存档迁移失败(忽略): {}", p);
            }
        }
    }

    /** 列出某成员的存档文件(扩展名白名单内),按最后修改时间倒序;目录不存在返回空列表 */
    public List<Path> listGameSaves(Path gameDir, Long userId) {
        Path dir = gameSaveRoot(gameDir).resolve("u" + userId);
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> GameSaveName.allowed(p.getFileName().toString()))
                    .sorted(Comparator.comparingLong(this::lastModifiedSafe).reversed())
                    .toList();
        } catch (IOException e) {
            log.warn("读取存档目录失败(忽略): {}", dir);
            return List.of();
        }
    }

    /** 某成员的存档文件路径(下载用),文件名不合法或文件不存在返回 null */
    public Path findGameSave(Path gameDir, Long userId, String name) {
        String safe = GameSaveName.sanitize(name);
        if (safe == null || !GameSaveName.allowed(safe)) return null;
        Path file = gameSaveRoot(gameDir).resolve("u" + userId).resolve(safe);
        return Files.isRegularFile(file) ? file : null;
    }

    /** 写入存档(同名覆盖,流式);返回落盘路径。文件名必须已过 GameSaveName 校验 */
    public Path writeGameSave(Path gameDir, Long userId, String name, MultipartFile file) {
        String safe = GameSaveName.sanitize(name);
        if (safe == null || !GameSaveName.allowed(safe)) {
            throw new BizException(ResultCode.BAD_REQUEST, "存档文件名不合法");
        }
        Path target = gameSaveDir(gameDir, userId).resolve(safe);
        try {
            try {
                file.transferTo(target.toFile());
            } catch (Exception fallback) {
                try (InputStream in = file.getInputStream()) {
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            log.info("存档已保存: {}", target);
            return target;
        } catch (IOException e) {
            log.error("存档写入失败: {}", target, e);
            throw new RuntimeException("存档写入失败");
        }
    }

    /** 删除某成员的存档;文件名不合法或文件不存在返回 false */
    public boolean deleteGameSave(Path gameDir, Long userId, String name) {
        String safe = GameSaveName.sanitize(name);
        if (safe == null || !GameSaveName.allowed(safe)) return false;
        try {
            return Files.deleteIfExists(gameSaveRoot(gameDir).resolve("u" + userId).resolve(safe));
        } catch (IOException e) {
            log.warn("删除存档失败(忽略): {}", name);
            return false;
        }
    }

    /** 删除整个游戏(ROM + saves/ 下所有成员存档 + 游戏目录):删游戏时存档一并清理 */
    public void deleteGameFiles(String gameFileUrl) {
        Path dir = gameDirectory(gameFileUrl);
        deleteByUrl(gameFileUrl);
        if (dir == null) return;
        try {
            Path saves = gameSaveRoot(dir);
            if (Files.isDirectory(saves)) {
                try (Stream<Path> walk = Files.walk(saves)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                            // 单个文件删不掉不影响后续
                        }
                    });
                }
            }
            try (Stream<Path> files = Files.list(dir)) {
                if (files.findAny().isEmpty()) Files.deleteIfExists(dir);
            }
        } catch (IOException e) {
            log.warn("清理游戏目录失败(忽略): {}", dir);
        }
    }

    private long lastModifiedSafe(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    /** 按 URL 删除已上传文件:仅处理本站 URL(外链/空直接忽略),文件不存在容忍,失败仅告警 */
    public void deleteByUrl(String url) {
        String prefix = urlPrefix.replaceAll("/+$", "");
        if (url == null || !url.startsWith(prefix + "/")) return;
        try {
            Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
            String rel = url.substring(prefix.length()).replace('\\', '/').replaceFirst("^/+", "");
            Path target = root.resolve(rel).normalize();
            if (!target.startsWith(root)) return;   // URL 逃逸防御
            Files.deleteIfExists(target);
            // 顺带删除缩略图(约定:原图 xxx.jpg → xxx_thumb.jpg)
            Path thumb = thumbPath(target);
            if (thumb != null) Files.deleteIfExists(thumb);
            if (rel.startsWith("pictures/")) {
                Path albumThumb = albumThumbPath(target, false);
                if (!Files.isSymbolicLink(albumThumb.getParent())) {
                    Files.deleteIfExists(albumThumb);
                    Files.deleteIfExists(albumThumbPath(target, true));
                    try {
                        Files.deleteIfExists(albumThumb.getParent());
                    } catch (java.nio.file.DirectoryNotEmptyException ignored) {
                        // Other photos still have previews in this album.
                    }
                }
            }
            Path parent = target.getParent();
            if (parent != null && !parent.equals(root)) {
                Files.delete(parent);  // 尝试清空父目录(如已空的相册目录),失败忽略
            }
        } catch (IOException e) {
            log.warn("删除文件失败(忽略): {}", url);
        }
    }

    /**
     * 咔哒社区卡带:人工审核通过后写到 {uploadDir}/kada/snippets/community/{id}.json。
     * 文件名由服务端生成(数字 id / 固定 index.json),不接受用户传路径;原子写替换。
     */
    public String saveKadaSnippet(long id, String json) {
        return saveKadaCommunityFile(id + ".json", json);
    }

    /** 社区卡带索引(与官方 index.json 分开,镜像每天覆盖官方索引不会动它)。 */
    public String saveKadaCommunityIndex(String json) {
        return saveKadaCommunityFile("index.json", json);
    }

    /** 下架时删掉卡带文件(索引由审核服务重建);不存在忽略。 */
    public void deleteKadaSnippet(long id) {
        try {
            Files.deleteIfExists(Paths.get(uploadDir, "kada", "snippets", "community", id + ".json"));
        } catch (IOException e) {
            log.warn("删除社区卡带文件失败(忽略): id={}", id);
        }
    }

    private String saveKadaCommunityFile(String fileName, String json) {
        try {
            Path dir = Paths.get(uploadDir, "kada", "snippets", "community");
            Files.createDirectories(dir);
            Path tmp = dir.resolve(fileName + ".tmp");
            Path target = dir.resolve(fileName);
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return urlPrefix.replaceAll("/+$", "") + "/kada/snippets/community/" + fileName;
        } catch (IOException e) {
            log.error("写入社区卡带文件失败: {}", fileName, e);
            throw new RuntimeException("卡带文件写入失败");
        }
    }

    /** 扩展名黑名单 + 路径组装,byte[] 写入版本(小文件) */
    private String saveTo(byte[] bytes, String originalName, String root, String sub, Long albumId) {
        validateName(originalName);
        try {
            String[] parts = buildPath(originalName, root, sub, albumId);
            Path dir = Paths.get(parts[0]);
            Files.createDirectories(dir);
            Files.write(dir.resolve(parts[1]), bytes);
            return parts[2];
        } catch (IOException e) {
            log.error("文件上传失败", e);
            throw new RuntimeException("文件上传失败");
        }
    }

    /** 流式版本(大文件优先):直接 transferTo 不入堆 */
    private String saveTo(MultipartFile file, String originalName, String root, String sub, Long albumId) {
        return saveTo(file, originalName, root, sub, albumId, false);
    }

    /** 流式版本;allowInstaller=true 时放行 .exe/.msi(仅桌面游戏安装包入口传 true) */
    private String saveTo(MultipartFile file, String originalName, String root, String sub, Long albumId,
                          boolean allowInstaller) {
        validateName(originalName, allowInstaller);
        try {
            String[] parts = buildPath(originalName, root, sub, albumId);
            Path dir = Paths.get(parts[0]);
            Files.createDirectories(dir);
            Path target = dir.resolve(parts[1]);
            // 优先用 MultipartFile.transferTo(底层可能零拷贝),失败回退 InputStream + Files.copy
            try {
                file.transferTo(target.toFile());
            } catch (Exception fallback) {
                try (InputStream in = file.getInputStream()) {
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            log.info("文件已保存: {}", parts[2]);
            return parts[2];
        } catch (IOException e) {
            log.error("文件上传失败", e);
            throw new RuntimeException("文件上传失败");
        }
    }

    /** 本地文件源版本:Files.copy 不入堆 */
    private String saveTo(Path source, String originalName, String root, String sub, Long albumId) {
        validateName(originalName);
        try {
            String[] parts = buildPath(originalName, root, sub, albumId);
            Path dir = Paths.get(parts[0]);
            Files.createDirectories(dir);
            Files.copy(source, dir.resolve(parts[1]), StandardCopyOption.REPLACE_EXISTING);
            log.info("文件已保存: {}", parts[2]);
            return parts[2];
        } catch (IOException e) {
            log.error("文件上传失败", e);
            throw new RuntimeException("文件上传失败");
        }
    }

    /** 一律拒绝的可执行/脚本类扩展名(防存储型 XSS、防站内托管可执行文件) */
    private static final java.util.Set<String> BLOCKED_EXTENSIONS = java.util.Set.of(
            "html", "htm", "xhtml", "xht", "shtml", "phtml", "mhtml", "xml", "svg", "js",
            "jsp", "jspx", "php", "asp", "aspx", "exe", "bat", "cmd", "sh", "css");

    /** 安装包扩展名:只有 uploadDesktopGame 一个入口放行,其余上传路径仍按黑名单拒绝 */
    private static final java.util.Set<String> INSTALLER_EXTENSIONS = java.util.Set.of("exe", "msi");

    /** 校验文件名扩展名黑名单(防存储型 XSS) */
    private void validateName(String originalName) {
        validateName(originalName, false);
    }

    private void validateName(String originalName, boolean allowInstaller) {
        if (originalName != null) {
            int dot = originalName.lastIndexOf('.');
            if (dot >= 0) {
                String ext = originalName.substring(dot + 1).toLowerCase();
                boolean installer = allowInstaller && INSTALLER_EXTENSIONS.contains(ext);
                if (!installer && BLOCKED_EXTENSIONS.contains(ext)) {
                    throw new BizException(ResultCode.BAD_REQUEST, "不支持的文件类型: " + ext);
                }
            }
        }
    }

    /**
     * 组装保存路径 + URL,返回 [dirAbsolute, fileName, urlPath]
     * dirAbsolute: 磁盘绝对路径(用于 Files.write)
     * fileName:    最终文件名(albumId_时间戳_原名)
     * urlPath:     可访问 URL(/files/pictures/相册名/xxx.jpg)
     */
    private String[] buildPath(String originalName, String root, String sub, Long albumId) {
        String base = originalName == null ? "file" : originalName.replaceAll("[^\\w.\\-\\u4e00-\\u9fa5]", "_");
        String fileName = (albumId == null ? "" : albumId + "_") + System.currentTimeMillis() + "_" + base;
        String cleanSub = sub == null || sub.isBlank() ? null
                : sub.replaceAll("[^\\w.\\-\\u4e00-\\u9fa5]", "_");
        String dirStr = cleanSub == null ? Paths.get(uploadDir, root).toString()
                : Paths.get(uploadDir, root, cleanSub).toString();
        String prefix = urlPrefix.replaceAll("/+$", "");
        String urlPath = prefix + "/" + root + (cleanSub == null ? "" : "/" + cleanSub) + "/" + fileName;
        return new String[]{ dirStr, fileName, urlPath };
    }

    /**
     * 图片上传后生成缩略图(约定:原图 xxx.jpg → xxx_thumb.jpg,maxWidth 480px)。
     * 列表/瀑布流用缩略图 URL,大图 viewer 用原图,省手机原图流量(单张可 5-10MB)。
     * 失败仅告警(不影响上传主流程)。
     */
    private void generateThumbIfImage(String url, String contentType) {
        if (contentType == null || !contentType.startsWith("image/")) return;
        try {
            Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
            String prefix = urlPrefix.replaceAll("/+$", "");
            if (!url.startsWith(prefix + "/")) return;
            String rel = url.substring(prefix.length()).replace('\\', '/').replaceFirst("^/+", "");
            Path source = root.resolve(rel).normalize();
            if (!source.startsWith(root) || !Files.exists(source)) return;
            if (rel.startsWith("pictures/") || rel.startsWith(ItemMedia.DIRECTORY + "/")) {
                try (var input = ImageIO.createImageInputStream(source.toFile())) {
                    PhotoThumbnail.Encoded preview = PhotoThumbnail.create(input);
                    if (preview == null) return;
                    Path thumb = albumThumbPath(source, preview.png());
                    if (Files.isSymbolicLink(thumb.getParent())) return;
                    Files.createDirectories(thumb.getParent());
                    Files.write(thumb, preview.bytes());
                }
                return;
            }
            Path thumb = thumbPath(source);
            if (thumb == null || Files.exists(thumb)) return;
            BufferedImage src = ImageIO.read(source.toFile());
            if (src == null) return;  // 非 ImageIO 可读图片(如 HEIC),跳过
            int w = src.getWidth(), h = src.getHeight();
            int maxW = 480;
            if (w <= maxW) {
                // 小图直接复制,不缩放
                Files.copy(source, thumb, StandardCopyOption.REPLACE_EXISTING);
                return;
            }
            int newH = Math.round(h * ((float) maxW / w));
            BufferedImage dst = new BufferedImage(maxW, newH, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = dst.createGraphics();
            g.drawImage(src, 0, 0, maxW, newH, null);
            g.dispose();
            ImageIO.write(dst, "jpg", thumb.toFile());
        } catch (Exception e) {
            log.warn("缩略图生成失败(忽略): {} | {}", url, e.toString());
        }
    }

    /** 原图路径 → 缩略图路径(xxx.jpg → xxx_thumb.jpg);非图片返回 null */
    private static Path thumbPath(Path source) {
        String name = source.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot < 0) return null;
        String thumbName = name.substring(0, dot) + "_thumb.jpg";
        return source.resolveSibling(thumbName);
    }

    /** Album previews keep the full original filename in a dedicated directory to avoid extension collisions. */
    public static Path albumThumbPath(Path source, boolean png) {
        return source.getParent().resolve("@thumbnails-v2").resolve(source.getFileName() + (png ? ".png" : ".jpg"));
    }
}
