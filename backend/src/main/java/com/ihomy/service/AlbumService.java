package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.AlbumBackupDTO;
import com.ihomy.dto.AlbumDTO;
import com.ihomy.dto.PhotoBackupResult;
import com.ihomy.dto.PhotoDTO;
import com.ihomy.entity.Album;
import com.ihomy.entity.Family;
import com.ihomy.entity.Photo;
import com.ihomy.entity.StorageDevice;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.AlbumMapper;
import com.ihomy.mapper.FamilyMapper;
import com.ihomy.mapper.PhotoMapper;
import com.ihomy.mapper.StorageDeviceMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 相册业务:按家庭管理相册与照片(含设备目录映射的层级相册)。
 * 权限:成员可管理自己创建/上传的相册与照片,OWNER 可管理任何;游客仅可读默认家庭的公开相册。
 * 映射相册:sourceDeviceId 非空,照片为影子记录(url=storage:// 逻辑地址),出接口时换成签名中转 URL。
 */
@Service
@RequiredArgsConstructor
public class AlbumService {

    /** 天气生图落库相册:与前端 useWeatherBg 的 ALBUM_NAME 一致(天气图回退时从这里取最新一张) */
    private static final String AI_IMAGE_ALBUM = "AI 生图";

    /** 备份相册标识:沿用已分配的稳定键，不从历史前缀推断设备平台 */
    private static final Pattern BACKUP_KEY = Pattern.compile(AlbumBackupDTO.KEY_PATTERN);
    /** 客户端算的 SHA-256(小写十六进制) */
    private static final Pattern CHECKSUM = Pattern.compile("[a-f0-9]{64}");

    private final AlbumMapper albumMapper;
    private final PhotoMapper photoMapper;
    private final FamilyMapper familyMapper;
    private final StorageDeviceMapper storageDeviceMapper;
    private final FileService fileService;
    private final SignedUrlService signedUrlService;
    private final AlbumMapService albumMapService;
    private final ThumbnailService thumbnailService;
    private final com.ihomy.service.AudienceService audienceService;
    private final ContentAccessService contentAccess;

    /** 相册列表(全部层级):游客只返回 public;含来源设备名/映射状态/子相册数/子树照片合计。
     *  登录用户额外混入「别人家分享给我家」的相册(带 sharedFrom 角标信息)。 */
    public List<Map<String, Object>> list(ViewerScope viewer) {
        List<Map<String, Object>> result = new ArrayList<>();
        Long familyId = viewer.familyId();
        if (familyId == null) return result;
        LambdaQueryWrapper<Album> qw = new LambdaQueryWrapper<>();
        Map<Long, Map<String, Object>> sharedSources = Map.of();
        if (viewer.guest()) {
            // 游客只看演示家庭的公开相册(不能跨家庭取 PUBLIC)
            qw.eq(Album::getFamilyId, familyId);
            qw.eq(Album::getVisibility, DictConst.VIS_PUBLIC);
        } else {
            List<Long> sharedIds = audienceService.sharedIds(ContentKind.ALBUM, familyId);
            if (!sharedIds.isEmpty()) {
                sharedSources = audienceService.sharedSources(ContentKind.ALBUM, sharedIds, familyId);
            }
            contentAccess.applyVisible(qw, ContentKind.ALBUM, viewer,
                    Album::getFamilyId, Album::getCreatedBy, Album::getVisibility, Album::getId);
        }
        qw.orderByDesc(Album::getId);
        List<Album> albums = albumMapper.selectList(qw);
        if (albums.isEmpty()) return result;

        Map<Long, Long> photoCounts = batchPhotoCounts(albums);
        Map<Long, List<Album>> byParent = albums.stream()
                .filter(a -> a.getParentId() != null)
                .collect(Collectors.groupingBy(Album::getParentId));
        Map<Long, String> deviceNames = batchDeviceNames(albums);
        Map<Long, Long> subtreeMemo = new HashMap<>();

        for (Album a : albums) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", a.getId());
            m.put("name", a.getName());
            m.put("type", a.getType());
            m.put("visibility", albumVisibility(a));
            m.put("coverPhotoUrl", a.getCoverPhotoUrl());
            m.put("cover", signedUrlService.resolve(resolveCover(a)));
            m.put("photoCount", photoCounts.getOrDefault(a.getId(), 0L));
            m.put("totalPhotoCount", subtreePhotoCount(a, byParent, photoCounts, subtreeMemo));
            m.put("childCount", byParent.getOrDefault(a.getId(), List.of()).size());
            m.put("parentId", a.getParentId());
            m.put("sourceDeviceId", a.getSourceDeviceId());
            m.put("sourceDeviceName", deviceNames.get(a.getSourceDeviceId()));
            m.put("sourcePath", a.getSourcePath());
            m.put("syncStatus", a.getSyncStatus());
            m.put("lastSyncedAt", a.getLastSyncedAt());
            m.put("createdBy", a.getCreatedBy());
            m.put("createdAt", a.getCreatedAt());
            Map<String, Object> source = sharedSources.get(a.getId());
            if (source != null) {
                m.put("sharedFrom", source);
                m.put("readOnly", true);
            }
            result.add(m);
        }
        return result;
    }

    /** 按主键取相册(PhotoController 上传时取相册名建目录) */
    public Album getById(Long id) {
        return albumMapper.selectById(id);
    }

    /** 相册详情+照片+子相册;游客仅可访问默认家庭的公开相册。
     *  跨家庭只放行「相册被分享给我家」的情形,且只出非 PRIVATE 照片、不暴露子相册与成员信息。 */
    public Map<String, Object> detail(Long albumId, SysUser user, ViewerScope viewer) {
        Album a = albumMapper.selectById(albumId);
        if (a == null) throw new BizException(ResultCode.NOT_FOUND);
        boolean shared = false;
        Family family = null;
        if (user == null) {
            if (!DictConst.VIS_PUBLIC.equals(albumVisibility(a))) throw new BizException(ResultCode.FORBIDDEN);
            family = familyMapper.selectDefault();
            if (family == null || !family.getId().equals(a.getFamilyId())) throw new BizException(ResultCode.FORBIDDEN);
        } else if (!a.getFamilyId().equals(viewer.familyId())) {
            shared = viewer.familyId() != null && audienceService.sharedTo(ContentKind.ALBUM, albumId, viewer.familyId());
            if (!shared || !contentAccess.canView(ContentKind.ALBUM, a.getFamilyId(), a.getCreatedBy(),
                    albumVisibility(a), viewer, true)) throw new BizException(ResultCode.NOT_FOUND);
        } else if (!contentAccess.canView(ContentKind.ALBUM, a.getFamilyId(), a.getCreatedBy(),
                albumVisibility(a), viewer)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }

        LambdaQueryWrapper<Photo> qw = new LambdaQueryWrapper<>();
        qw.eq(Photo::getAlbumId, albumId);
        if (shared) qw.ne(Photo::getVisibility, DictConst.VIS_PRIVATE);
        qw.orderByDesc(Photo::getCreatedAt);
        List<Photo> photos = photoMapper.selectList(qw);
        for (Photo p : photos) {
            p.setUrl(signedUrlService.resolve(p.getUrl()));
        }

        // 子相册(层级映射):卡片式入口,含各自照片数与状态
        List<Album> children = albumMapper.selectList(new LambdaQueryWrapper<Album>()
                .eq(Album::getParentId, albumId).orderByAsc(Album::getName));
        Map<Long, Long> childCounts = batchPhotoCounts(children);
        Map<Long, List<Album>> childByParent = children.stream()
                .filter(c -> c.getParentId() != null)
                .collect(Collectors.groupingBy(Album::getParentId));
        Map<Long, String> deviceNames = batchDeviceNames(children);
        List<Map<String, Object>> childMaps = new ArrayList<>();
        for (Album c : children) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", c.getId());
            m.put("createdBy", c.getCreatedBy());
            m.put("name", c.getName());
            m.put("cover", signedUrlService.resolve(resolveCover(c)));
            m.put("photoCount", childCounts.getOrDefault(c.getId(), 0L));
            m.put("childCount", childByParent.getOrDefault(c.getId(), List.of()).size());
            m.put("syncStatus", c.getSyncStatus());
            m.put("lastSyncedAt", c.getLastSyncedAt());
            m.put("sourceDeviceName", deviceNames.get(c.getSourceDeviceId()));
            childMaps.add(m);
        }

        // 映射相册还会用原实体异步刷新。只在响应副本上签名和裁剪，重新公开后原链接仍有效。
        Album response = new Album();
        BeanUtils.copyProperties(a, response);
        if (!publicLinkAvailable(a, family)) response.setShareToken(null);
        if (a.getCoverPhotoUrl() != null) {
            response.setCoverPhotoUrl(signedUrlService.resolve(a.getCoverPhotoUrl()));
        }
        if (user != null && a.getSourceDeviceId() != null) {
            albumMapService.autoRefresh(a); // 静默刷新当前层(2 分钟节流,异步不阻塞响应)
        }

        // 父级相册链(面包屑导航用,从根到父)
        List<Map<String, Object>> parents = new ArrayList<>();
        Long pid = a.getParentId();
        int depth = 0;
        while (pid != null && depth++ < 10) {
            Album p = albumMapper.selectById(pid);
            if (p == null) break;
            Map<String, Object> pm = new HashMap<>();
            pm.put("id", p.getId());
            pm.put("name", p.getName());
            parents.add(0, pm);
            pid = p.getParentId();
        }

        Map<String, Object> data = new HashMap<>();
        data.put("album", response);
        data.put("photos", photos);
        data.put("children", shared ? List.of() : childMaps);
        data.put("parents", shared ? List.of() : parents);
        if (shared) {
            // 被分享进来的相册:标出来源家庭,前端隐藏一切编辑入口(只留点赞/评论)
            data.put("sharedFrom", audienceService.sharedSources(ContentKind.ALBUM, List.of(albumId), viewer.familyId())
                    .get(albumId));
            data.put("readOnly", true);
        }
        return data;
    }

    /** 新建相册,归属当前用户所在家庭;生成 16 位混淆分享令牌 */
    public Album create(SysUser user, Long currentFamilyId, AlbumDTO dto) {
        Album a = new Album();
        a.setName(dto.getName());
        String type = dto.getType() == null || dto.getType().isBlank() ? "public" : dto.getType();
        a.setType(type);
        a.setVisibility(resolveAlbumVisibility(dto.getVisibility(), type));
        a.setShareToken(java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        a.setFamilyId(currentFamilyId);
        a.setCreatedBy(user.getId());
        albumMapper.insert(a);
        return a;
    }

    private boolean publicLinkAvailable(Album album, Family knownFamily) {
        if (!DictConst.VIS_PUBLIC.equals(albumVisibility(album))
                || album.getShareToken() == null || album.getShareToken().isBlank()) return false;
        Family family = knownFamily != null ? knownFamily : familyMapper.selectById(album.getFamilyId());
        return family != null && Integer.valueOf(1).equals(family.getIsPublic());
    }

    /** 游客凭分享令牌查看公开相册:相册 public 且所属家庭已公开(is_public=1),否则 404 不泄露存在性 */
    public Map<String, Object> shared(String token) {
        Album a = albumMapper.selectOne(new LambdaQueryWrapper<Album>().eq(Album::getShareToken, token));
        if (a == null || !publicLinkAvailable(a, null)) throw new BizException(ResultCode.NOT_FOUND);

        LambdaQueryWrapper<Photo> qw = new LambdaQueryWrapper<>();
        qw.eq(Photo::getAlbumId, a.getId())
                .eq(Photo::getVisibility, DictConst.VIS_PUBLIC)
                .orderByDesc(Photo::getCreatedAt);
        List<Map<String, Object>> photos = new ArrayList<>();
        for (Photo p : photoMapper.selectList(qw)) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", p.getId());
            m.put("url", signedUrlService.resolve(p.getUrl()));
            m.put("liveVideoUrl", p.getLiveVideoUrl());
            m.put("description", p.getDescription());
            m.put("takenAt", p.getTakenAt());
            m.put("location", p.getLocation());
            photos.add(m);
        }

        Map<String, Object> album = new HashMap<>();
        album.put("id", a.getId());
        album.put("name", a.getName());
        album.put("type", a.getType());
        album.put("visibility", albumVisibility(a));
        album.put("shareToken", a.getShareToken());
        album.put("createdAt", a.getCreatedAt());

        Map<String, Object> data = new HashMap<>();
        data.put("album", album);
        data.put("photos", photos);
        return data;
    }

    /** 更新相册:仅创建者或家长 */
    @Transactional
    public Album update(Long id, SysUser user, boolean isOwner, AlbumDTO dto) {
        Album a = requireOwn(id, user, isOwner);
        boolean wasPrivate = DictConst.VIS_PRIVATE.equals(albumVisibility(a));
        a.setName(dto.getName());
        if (dto.getType() != null && !dto.getType().isBlank()) a.setType(dto.getType());
        if (dto.getVisibility() != null && !dto.getVisibility().isBlank()) {
            a.setVisibility(resolveAlbumVisibility(dto.getVisibility(), a.getType()));
            // type 同步成旧口径,老客户端与游客分享链接判定不受影响
            a.setType(DictConst.VIS_PRIVATE.equals(a.getVisibility()) ? "private" : "public");
        }
        albumMapper.updateById(a);
        if (wasPrivate || DictConst.VIS_PRIVATE.equals(albumVisibility(a))) {
            audienceService.revokeContent(ContentKind.ALBUM, id);
        }
        return a;
    }

    /** 设置/清除自定义封面:仅创建者或家长;url 传 null 清除(回退照片封面)。注意 updateById 忽略 null,须显式 SET */
    public void updateCover(Long id, SysUser user, boolean isOwner, String url) {
        Album a = requireOwn(id, user, isOwner);
        String old = a.getCoverUrl();
        albumMapper.update(null, new LambdaUpdateWrapper<Album>()
                .eq(Album::getId, id)
                .set(Album::getCoverUrl, url));
        if (old != null && !old.isBlank()) fileService.deleteByUrl(old); // 换封面/清除时删旧文件
    }

    /** 删除相册(连同子相册与照片):仅创建者或家长;改为逻辑删入回收站,磁盘文件保留至彻底删除 */
    @Transactional
    public void delete(Long id, SysUser user, boolean isOwner) {
        Album root = requireOwn(id, user, isOwner);
        // 含已删行以便遍历完整子树;softDeleteByIds 只置 deleted=0 的行,不会刷新已删行时间
        List<Album> all = albumMapper.selectAllByFamily(root.getFamilyId());
        List<Album> subtree = new ArrayList<>();
        collectSubtree(root, all, subtree);
        List<Long> ids = subtree.stream().map(Album::getId).toList();
        List<Long> photoIds = photoMapper.selectByAlbumIdsAny(ids).stream().map(Photo::getId).toList();
        albumMapper.softDeleteByIds(ids);
        photoMapper.softDeleteByAlbumIds(ids);
        // 删除即收回分享:接收方计数/卡片立刻消失,恢复相册后由用户重新分享(不自动恢复)
        audienceService.revokeContents(ContentKind.PHOTO, photoIds);
        audienceService.revokeContents(ContentKind.ALBUM, ids);
    }

    /** 添加照片:可见性随相册(公开→PUBLIC,亲友圈→CIRCLE,其余→FAMILY);首张自动成为相册封面 */
    @Transactional
    public Photo addPhoto(Long albumId, SysUser user, Long currentFamilyId, String url, String description, String liveVideoUrl) {
        Album a = albumMapper.selectById(albumId);
        if (a == null) throw new BizException(ResultCode.NOT_FOUND);
        if (!a.getFamilyId().equals(currentFamilyId)) throw new BizException(ResultCode.FORBIDDEN);

        Photo p = new Photo();
        p.setAlbumId(albumId);
        p.setUrl(url);
        p.setDescription(description);
        p.setLiveVideoUrl(liveVideoUrl);
        p.setAuthorId(user.getId());
        p.setFamilyId(a.getFamilyId());
        p.setVisibility(photoVisibilityFor(albumVisibility(a)));
        photoMapper.insert(p);

        if (a.getCoverPhotoUrl() == null || a.getCoverPhotoUrl().isBlank()) {
            a.setCoverPhotoUrl(url);
            albumMapper.updateById(a);
        }
        return p;
    }

    /**
     * 取或建「自动备份相册」:按 backupKey 找(含回收站),没有才用 name 建一个私有相册。
     * 只加列不改表:backup_key 同家庭唯一,两端同时调用由唯一键兜住,回读已存在那条。
     */
    @Transactional
    public Album backupAlbum(SysUser user, Long currentFamilyId, String backupKey, String name) {
        String key = backupKey == null ? "" : backupKey.trim();
        if (!BACKUP_KEY.matcher(key).matches()) throw new BizException(ResultCode.BAD_REQUEST);
        String albumName = name == null ? "" : name.trim();
        if (albumName.isEmpty() || albumName.length() > 100) throw new BizException(ResultCode.BAD_REQUEST);

        Album found = albumMapper.selectByBackupKeyAny(currentFamilyId, key);
        if (found != null) return restoreIfTrashed(found);

        Album a = new Album();
        a.setName(albumName);
        // 私有相册:照片可见性落 FAMILY;备份照片不该因为相册被建成 public 而变成 PUBLIC
        a.setType("private");
        a.setShareToken(java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        a.setFamilyId(currentFamilyId);
        a.setBackupKey(key);
        a.setCreatedBy(user.getId());
        try {
            albumMapper.insert(a);
            return a;
        } catch (DuplicateKeyException e) {
            Album existing = albumMapper.selectByBackupKeyAny(currentFamilyId, key);
            if (existing == null) throw e;
            return restoreIfTrashed(existing);
        }
    }

    /** 备份相册被用户删进回收站:恢复它,而不是再建一个(唯一键也不允许同键两只) */
    private Album restoreIfTrashed(Album a) {
        if (a.getDeleted() != null && a.getDeleted() == 1) {
            albumMapper.restoreByIds(List.of(a.getId()));
            a.setDeleted(0);
            a.setDeletedAt(null);
        }
        return a;
    }

    /**
     * 自动备份单张照片:先按 (家庭, 内容哈希) 查重,命中直接跳过(含回收站里的行,不复活用户主动删掉的照片);
     * 未命中才落盘入库,并发撞唯一键时删掉刚落盘的那份文件再回读跳过。
     * 不记积分:自动备份是无人值守的批量行为,不该按张数刷积分。
     */
    @Transactional
    public PhotoBackupResult addBackupPhoto(Long albumId, SysUser user, Long currentFamilyId,
                                            MultipartFile file, String checksum, Long takenAt) throws IOException {
        String sum = checksum == null ? "" : checksum.trim().toLowerCase();
        if (!CHECKSUM.matcher(sum).matches()) throw new BizException(ResultCode.BAD_REQUEST);
        Album a = albumMapper.selectById(albumId);
        if (a == null) throw new BizException(ResultCode.NOT_FOUND);
        if (!a.getFamilyId().equals(currentFamilyId)) throw new BizException(ResultCode.FORBIDDEN);

        Photo dup = photoMapper.selectByChecksumAny(currentFamilyId, sum);
        if (dup != null) return PhotoBackupResult.skipped(dup);

        String url = fileService.upload(file, file.getOriginalFilename(), file.getContentType(),
                albumId, a.getName());
        Photo p = new Photo();
        p.setAlbumId(albumId);
        p.setUrl(url);
        p.setAuthorId(user.getId());
        p.setFamilyId(currentFamilyId);
        p.setChecksum(sum);
        p.setVisibility(DictConst.VIS_FAMILY);
        if (takenAt != null && takenAt > 0) {
            // 拍摄时刻(毫秒)来自手机相册,异常值只忽略这一张,不打断整批备份
            try {
                p.setTakenAt(LocalDateTime.ofInstant(Instant.ofEpochMilli(takenAt), ZoneId.systemDefault()));
            } catch (RuntimeException ignore) {
                // 越界时间戳:按「没有拍摄时间」处理
            }
        }
        try {
            photoMapper.insert(p);
        } catch (DuplicateKeyException e) {
            fileService.deleteByUrl(url); // 另一路已经入库,这份是多余文件
            Photo existing = photoMapper.selectByChecksumAny(currentFamilyId, sum);
            if (existing == null) throw e;
            return PhotoBackupResult.skipped(existing);
        }
        if (a.getCoverPhotoUrl() == null || a.getCoverPhotoUrl().isBlank()) {
            a.setCoverPhotoUrl(url);
            albumMapper.updateById(a);
        }
        return PhotoBackupResult.created(p);
    }

    /** 修改照片备注:仅上传者或家长 */
    /** 更新照片标题/描述:只写传进来的字段(空串=清空),未传的保持原值 */
    public void updatePhoto(Long photoId, SysUser user, boolean isOwner, PhotoDTO dto) {
        requirePhoto(photoId, user, isOwner);
        LambdaUpdateWrapper<Photo> uw = new LambdaUpdateWrapper<Photo>().eq(Photo::getId, photoId);
        boolean touched = false;
        if (dto.getTitle() != null) {
            uw.set(Photo::getTitle, trimToNull(dto.getTitle()));
            touched = true;
        }
        if (dto.getDescription() != null) {
            uw.set(Photo::getDescription, trimToNull(dto.getDescription()));
            touched = true;
        }
        if (touched) photoMapper.update(null, uw);
    }

    /** 删除照片:仅上传者或家长;改为逻辑删入回收站,文件保留至彻底删除 */
    @Transactional
    public void deletePhoto(Long photoId, SysUser user, boolean isOwner) {
        requirePhoto(photoId, user, isOwner);
        photoMapper.softDeleteById(photoId);
        audienceService.revokeContent(ContentKind.PHOTO, photoId);
    }

    /**
     * 批量移动照片到另一本相册:每张仍按「上传者或家长」守门(与单张删除同口径),
     * 目标相册必须同家庭;已在目标相册的照片跳过。来源相册封面被移走时从剩余照片换一张。
     *
     * @return 实际移动的张数
     */
    @Transactional
    public int batchMovePhotos(List<Long> photoIds, Long albumId, SysUser user, boolean isOwner) {
        List<Long> ids = photoIds == null ? List.of()
                : photoIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return 0;
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        Album target = albumMapper.selectById(albumId);
        if (target == null || user.getFamilyId() == null || !target.getFamilyId().equals(user.getFamilyId())) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        int moved = 0;
        Set<Long> sourceAlbumIds = new HashSet<>();
        Set<String> movedUrls = new HashSet<>();
        for (Long id : ids) {
            Photo p = requirePhoto(id, user, isOwner);
            if (albumId.equals(p.getAlbumId())) continue;
            sourceAlbumIds.add(p.getAlbumId());
            if (p.getUrl() != null) movedUrls.add(p.getUrl());
            LambdaUpdateWrapper<Photo> uw = new LambdaUpdateWrapper<Photo>()
                    .eq(Photo::getId, p.getId())
                    .set(Photo::getAlbumId, albumId);
            photoMapper.update(null, uw);
            moved++;
        }
        if (moved > 0) refreshCoverIfMovedAway(sourceAlbumIds, movedUrls);
        return moved;
    }

    /** 来源相册封面指向被移走的照片时,从剩余照片里挑最新一张补封面(没有就清空) */
    private void refreshCoverIfMovedAway(Set<Long> sourceAlbumIds, Set<String> movedUrls) {
        if (sourceAlbumIds.isEmpty() || movedUrls.isEmpty()) return;
        for (Long srcId : sourceAlbumIds) {
            if (srcId == null) continue;
            Album src = albumMapper.selectById(srcId);
            if (src == null || src.getCoverPhotoUrl() == null || !movedUrls.contains(src.getCoverPhotoUrl())) continue;
            Photo next = photoMapper.selectOne(new LambdaQueryWrapper<Photo>()
                    .eq(Photo::getAlbumId, srcId)
                    .orderByDesc(Photo::getId)
                    .last("LIMIT 1"));
            src.setCoverPhotoUrl(next == null ? null : next.getUrl());
            albumMapper.updateById(src);
        }
    }

    /* ---------- 私有工具 ---------- */

    /** 子树照片总数(含自身),内存递归 + 备忘录(相册表数据量小) */
    private long subtreePhotoCount(Album a, Map<Long, List<Album>> byParent,
                                   Map<Long, Long> photoCounts, Map<Long, Long> memo) {
        Long cached = memo.get(a.getId());
        if (cached != null) return cached;
        long total = photoCounts.getOrDefault(a.getId(), 0L);
        for (Album c : byParent.getOrDefault(a.getId(), List.of())) {
            total += subtreePhotoCount(c, byParent, photoCounts, memo);
        }
        memo.put(a.getId(), total);
        return total;
    }

    /** 批量照片计数(GROUP BY,免 N+1) */
    private Map<Long, Long> batchPhotoCounts(List<Album> albums) {
        Map<Long, Long> counts = new HashMap<>();
        if (albums == null || albums.isEmpty()) return counts;
        List<Long> ids = albums.stream().map(Album::getId).toList();
        for (Map<String, Object> row : photoMapper.countByAlbumIds(ids)) {
            counts.put(Long.valueOf(row.get("albumId").toString()),
                    Long.valueOf(row.get("cnt").toString()));
        }
        return counts;
    }

    /** 批量来源设备名(免 N+1) */
    private Map<Long, String> batchDeviceNames(List<Album> albums) {
        Map<Long, String> names = new HashMap<>();
        if (albums == null || albums.isEmpty()) return names;
        Set<Long> ids = new HashSet<>();
        for (Album a : albums) {
            if (a.getSourceDeviceId() != null) ids.add(a.getSourceDeviceId());
        }
        if (ids.isEmpty()) return names;
        for (StorageDevice d : storageDeviceMapper.selectBatchIds(ids)) {
            names.put(d.getId(), d.getName());
        }
        return names;
    }

    /** 收集相册子树(含自身;先父后子顺序无所谓,逐个删除) */
    private void collectSubtree(Album root, List<Album> all, List<Album> out) {
        out.add(root);
        for (Album a : all) {
            if (root.getId().equals(a.getParentId())) collectSubtree(a, all, out);
        }
    }

    /** 相册封面:自定义封面 > 显式封面照片 > 最新一张照片(目录型相册无照片时为 null,前端显示默认图) */
    private String resolveCover(Album a) {
        if (a.getCoverUrl() != null && !a.getCoverUrl().isBlank()) {
            return a.getCoverUrl();
        }
        if (a.getCoverPhotoUrl() != null && !a.getCoverPhotoUrl().isBlank()) {
            return a.getCoverPhotoUrl();
        }
        LambdaQueryWrapper<Photo> qw = new LambdaQueryWrapper<>();
        qw.eq(Photo::getAlbumId, a.getId()).orderByDesc(Photo::getCreatedAt).last("LIMIT 1");
        Photo p = photoMapper.selectOne(qw);
        return p == null ? null : p.getUrl();
    }

    /** 家庭「AI 生图」相册里的最新一张(天气生图冷却命中时回退给客户端);没有相册或照片返回 null */
    public String latestWeatherImageUrl(Long familyId) {
        if (familyId == null) return null;
        LambdaQueryWrapper<Album> aq = new LambdaQueryWrapper<>();
        aq.eq(Album::getFamilyId, familyId).eq(Album::getName, AI_IMAGE_ALBUM)
                .orderByDesc(Album::getId).last("LIMIT 1");
        Album album = albumMapper.selectOne(aq);
        if (album == null) return null;
        LambdaQueryWrapper<Photo> pq = new LambdaQueryWrapper<>();
        pq.eq(Photo::getAlbumId, album.getId()).orderByDesc(Photo::getCreatedAt).last("LIMIT 1");
        Photo p = photoMapper.selectOne(pq);
        return p == null ? null : signedUrlService.resolve(p.getUrl());
    }

    /** 相册可见范围:新列优先,老数据按 type 推导(public→PUBLIC, private→PRIVATE) */
    private String albumVisibility(Album a) {
        if (a.getVisibility() != null && !a.getVisibility().isBlank()) return a.getVisibility();
        return "private".equals(a.getType()) ? DictConst.VIS_PRIVATE : DictConst.VIS_PUBLIC;
    }

    /** 提交值优先;没给就按 type 推导,保证老客户端行为不变 */
    private String resolveAlbumVisibility(String raw, String type) {
        if (raw != null && !raw.isBlank()) return DictConst.visibility(raw);
        return "private".equals(type) ? DictConst.VIS_PRIVATE : DictConst.VIS_PUBLIC;
    }

    /** 相册内新照片的可见范围:与相册同档(私密相册的照片也标私密,避免被家庭相册流看到) */
    private String photoVisibilityFor(String albumVisibility) {
        if (DictConst.VIS_PUBLIC.equals(albumVisibility)) return DictConst.VIS_PUBLIC;
        if (DictConst.VIS_CIRCLE.equals(albumVisibility)) return DictConst.VIS_CIRCLE;
        if (DictConst.VIS_PRIVATE.equals(albumVisibility)) return DictConst.VIS_PRIVATE;
        return DictConst.VIS_FAMILY;
    }

    /** 校验相册归属:存在、属于当前家庭,且是创建者(或家长),否则 404/403。
     *  家长身份只在自家家庭内有效,跨家庭一律 NOT_FOUND(别人家分享来的相册只读)。 */
    private Album requireOwn(Long id, SysUser user, boolean isOwner) {
        Album a = albumMapper.selectById(id);
        if (a == null) throw new BizException(ResultCode.NOT_FOUND);
        if (user == null) throw new BizException(ResultCode.FORBIDDEN);
        if (user.getFamilyId() == null || !a.getFamilyId().equals(user.getFamilyId())) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        boolean creator = a.getCreatedBy() != null && a.getCreatedBy().equals(user.getId());
        if (!isOwner && !creator) throw new BizException(ResultCode.FORBIDDEN);
        return a;
    }

    /** 校验照片归属:存在、属于当前家庭且是上传者(或家长);AI 看图等照片写操作共用这一守门 */
    public Photo requirePhoto(Long id, SysUser user, boolean isOwner) {
        Photo p = photoMapper.selectById(id);
        if (p == null) throw new BizException(ResultCode.NOT_FOUND);
        if (user == null) throw new BizException(ResultCode.FORBIDDEN);
        if (user.getFamilyId() == null || !p.getFamilyId().equals(user.getFamilyId())) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        boolean author = p.getAuthorId() != null && p.getAuthorId().equals(user.getId());
        if (!isOwner && !author) throw new BizException(ResultCode.FORBIDDEN);
        return p;
    }

    /** 去首尾空白,空串归 null(清空照片标题/描述用) */
    private static String trimToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
