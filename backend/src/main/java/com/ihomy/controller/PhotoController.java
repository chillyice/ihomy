package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.annotation.RequirePermission;
import com.ihomy.common.LivePhotoUtil;
import com.ihomy.common.RemoteImage;
import com.ihomy.common.Result;
import com.ihomy.dto.PhotoDTO;
import com.ihomy.dto.PhotoBackupResult;
import com.ihomy.dto.PhotoFromUrlDTO;
import com.ihomy.entity.Album;
import com.ihomy.entity.Photo;
import com.ihomy.entity.SysUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.AlbumService;
import com.ihomy.service.FileService;
import com.ihomy.service.PhotoAiRunner;
import com.ihomy.service.PhotoAiService;
import com.ihomy.service.PointsService;
import com.ihomy.controller.PublicController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 照片接口:批量上传(走 FileService 落盘)/改备注/删除。
 */
@Tag(name = "照片")
@RestController
@RequestMapping
@RequiredArgsConstructor
public class PhotoController {

    private final AlbumService albumService;
    private final StringRedisTemplate redis;
    private final FileService fileService;
    private final PointsService pointsService;
    private final PhotoAiService photoAiService;
    private final PhotoAiRunner photoAiRunner;
    private final SecurityHelper securityHelper;
    private final PublicController publicController;

    @Operation(summary = "上传照片到相册（支持多张）")
    @OperationLog(module = "PHOTO", operationType = "CREATE", description = "上传照片", saveArgs = false)
    @PostMapping("/album/{albumId}/photos")
    public Result<List<Photo>> upload(@PathVariable Long albumId,
                                       @RequestParam(value = "files") MultipartFile[] files,
                                       @RequestParam(required = false, name = "shareId") String shareId) throws IOException {
        SysUser user = securityHelper.currentUser();
        Album album = albumService.getById(albumId);
        if (album == null) throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.NOT_FOUND);
        Long fid = securityHelper.current().getFamilyId();
        if (!album.getFamilyId().equals(fid)) throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.FORBIDDEN);
        // 分享收件一张一请求。响应丢失后，同一用户、家庭、相册和批次序号只接受一次。
        if (shareId == null) return savePhotos(albumId, files, user, album, fid, null);
        if (!shareId.matches("[a-f0-9]{32}-[0-9]") || files.length != 1
                || LivePhotoUtil.isVideo(files[0].getOriginalFilename(), files[0].getContentType())) {
            throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.BAD_REQUEST);
        }
        String key = "ihomy:photo:share:" + fid + ":" + user.getId() + ":" + albumId + ":" + shareId;
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, "pending", Duration.ofMinutes(5)))) {
            if ("saved".equals(redis.opsForValue().get(key))) return Result.success(List.of());
            throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.BAD_REQUEST, "照片正在保存，请稍后重试");
        }
        try {
            return savePhotos(albumId, files, user, album, fid, key);
        } catch (IOException | RuntimeException e) {
            if ("pending".equals(redis.opsForValue().get(key))) redis.delete(key);
            throw e;
        }
    }

    private Result<List<Photo>> savePhotos(Long albumId, MultipartFile[] files, SysUser user, Album album,
                                            Long fid, String receipt) throws IOException {
        List<Photo> photos = new ArrayList<>();
        // 实况照片:同一次上传内,同名的静态图 + 短片(苹果 Live Photo)配对后关联
        Map<String, MultipartFile> liveVideos = new HashMap<>();
        List<MultipartFile> images = new ArrayList<>();
        for (MultipartFile f : files) {
            if (LivePhotoUtil.isVideo(f.getOriginalFilename(), f.getContentType())) {
                liveVideos.put(LivePhotoUtil.baseKey(f.getOriginalFilename()), f);
            } else {
                images.add(f);
            }
        }
        for (MultipartFile f : images) {
            String url = fileService.upload(f, f.getOriginalFilename(), f.getContentType(),
                    albumId, album == null ? null : album.getName());
            MultipartFile mov = liveVideos.get(LivePhotoUtil.baseKey(f.getOriginalFilename()));
            String liveVideoUrl = mov == null ? null
                    : fileService.uploadVideo(mov, mov.getOriginalFilename(), mov.getContentType());
            photos.add(albumService.addPhoto(albumId, user, fid, url, null, liveVideoUrl));
        }
        if (!photos.isEmpty()) {
            if (receipt != null) redis.opsForValue().set(receipt, "saved", Duration.ofHours(24));
            pointsService.rewardPhotoUpload(user.getId(), fid, photos.size());
            publicController.invalidateHomeCache(fid);
            // 家庭开启了「照片 AI 标题描述」时异步补内容:不阻塞上传,失败不影响结果
            photoAiRunner.autoCaption(fid, photos.stream().map(Photo::getId).toList());
        }
        return Result.success(photos);
    }

    /**
     * 自动备份上传:一张一请求,按内容哈希去重。
     * 同一家庭里同一张图只存一份,重复上传返回 skipped=true 与已有照片(不重复占盘,也不刷积分)。
     */
    @Operation(summary = "备份上传单张照片（按内容去重）")
    @OperationLog(module = "PHOTO", operationType = "CREATE", description = "自动备份照片", saveArgs = false)
    @PostMapping("/album/{albumId}/photos/backup")
    public Result<PhotoBackupResult> uploadBackup(@PathVariable Long albumId,
                                                  @RequestParam("file") MultipartFile file,
                                                  @RequestParam("checksum") String checksum,
                                                  @RequestParam(value = "takenAt", required = false) Long takenAt)
            throws IOException {
        Long fid = securityHelper.current().getFamilyId();
        PhotoBackupResult result = albumService.addBackupPhoto(albumId, securityHelper.currentUser(),
                fid, file, checksum, takenAt);
        if (!result.isSkipped()) publicController.invalidateHomeCache(fid);
        return Result.success(result);
    }

    @Operation(summary = "更新照片标题与备注")
    @OperationLog(module = "PHOTO", operationType = "UPDATE", description = "编辑照片标题备注")
    @PutMapping("/photo/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody PhotoDTO dto) {
        albumService.updatePhoto(id, securityHelper.currentUser(), securityHelper.isOwner(), dto);
        return Result.success();
    }

    @Operation(summary = "删除照片")
    @OperationLog(module = "PHOTO", operationType = "DELETE", description = "删除照片")
    @DeleteMapping("/photo/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        Long fid = securityHelper.current().getFamilyId();
        albumService.deletePhoto(id, securityHelper.currentUser(), securityHelper.isOwner());
        publicController.invalidateHomeCache(fid);
        return Result.success();
    }

    /** 批量移动照片到另一本相册(多选操作条用);每张按上传者或家长守门 */
    @Operation(summary = "批量移动照片到相册")
    @OperationLog(module = "PHOTO", operationType = "UPDATE", description = "批量移动照片")
    @PutMapping("/photo/batch/move")
    public Result<Integer> batchMove(@RequestBody Map<String, Object> body) {
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.UNAUTHORIZED);
        @SuppressWarnings("unchecked")
        List<Number> idNums = (List<Number>) body.get("photoIds");
        Number albumNum = (Number) body.get("albumId");
        if (idNums == null || idNums.isEmpty() || albumNum == null) {
            throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.BAD_REQUEST);
        }
        if (idNums.size() > 200) {
            throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.BAD_REQUEST);
        }
        List<Long> photoIds = idNums.stream().map(Number::longValue).toList();
        int moved = albumService.batchMovePhotos(photoIds, albumNum.longValue(), user, securityHelper.isOwner());
        return Result.success(moved);
    }

    // ========== AI 看图:生成标题与描述 ==========

    public record AiCaptionSetting(@NotNull Boolean enabled) {}

    /** 家庭开关与模型绑定状态:available=false 时前端不显示 AI 入口 */
    @Operation(summary = "照片 AI 标题描述配置状态")
    @GetMapping("/photo/ai-caption")
    public Result<Map<String, Object>> aiCaptionStatus() {
        return Result.success(photoAiService.status(securityHelper.current().getFamilyId()));
    }

    /** 整体开启/关闭(家长):开启后新上传照片自动生成;手动单张/批量不受开关限制 */
    @Operation(summary = "设置照片 AI 标题描述总开关")
    @PutMapping("/photo/ai-caption/settings")
    @RequirePermission("family:manage")
    @OperationLog(module = "PHOTO", operationType = "UPDATE", description = "设置照片 AI 标题描述开关")
    public Result<Void> setAiCaption(@Valid @RequestBody AiCaptionSetting body) {
        photoAiService.setEnabled(securityHelper.current().getFamilyId(), body.enabled());
        return Result.success();
    }

    /** 手动生成单张照片标题描述:preview=true 只返回结果不落库(编辑弹窗先预览) */
    @Operation(summary = "AI 生成单张照片标题描述")
    @PostMapping("/photo/{id}/ai-caption")
    @OperationLog(module = "PHOTO", operationType = "UPDATE", description = "AI 生成照片标题描述", saveArgs = false)
    public Result<?> aiCaption(@PathVariable Long id,
                               @RequestParam(value = "preview", required = false, defaultValue = "false") boolean preview) {
        SysUser user = securityHelper.currentUser();
        boolean isOwner = securityHelper.isOwner();
        if (preview) return Result.success(photoAiService.preview(id, user, isOwner));
        Photo photo = photoAiService.caption(id, user, isOwner);
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", photo.getId());
        m.put("title", photo.getTitle());
        m.put("description", photo.getDescription());
        return Result.success(m);
    }

    /** 批量生成(多选用):逐张守门,无权限或生成失败的只计入 failed,不回滚已成功的 */
    @Operation(summary = "AI 批量生成照片标题描述")
    @PostMapping("/photo/batch/ai-caption")
    @OperationLog(module = "PHOTO", operationType = "UPDATE", description = "AI 批量生成照片标题描述", saveArgs = false)
    public Result<Map<String, Object>> aiCaptionBatch(@RequestBody Map<String, Object> body) {
        SysUser user = securityHelper.currentUser();
        @SuppressWarnings("unchecked")
        List<Number> idNums = (List<Number>) body.get("photoIds");
        if (idNums == null || idNums.isEmpty()) {
            throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.BAD_REQUEST);
        }
        // 逐张调用模型,单次上限 20 张,避免一次请求占用太久
        if (idNums.size() > 20) {
            throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.BAD_REQUEST, "一次最多生成 20 张");
        }
        List<Long> photoIds = idNums.stream().map(Number::longValue).distinct().toList();
        boolean isOwner = securityHelper.isOwner();
        int ok = 0;
        int failed = 0;
        for (Long photoId : photoIds) {
            try {
                photoAiService.caption(photoId, user, isOwner);
                ok++;
            } catch (RuntimeException e) {
                failed++;
            }
        }
        return Result.success(Map.of("updated", ok, "failed", failed));
    }

    @Operation(summary = "保存网络/Base64 图片到相册(AI 生图落库)")
    @OperationLog(module = "PHOTO", operationType = "CREATE", description = "保存 AI 生图到相册", saveArgs = false)
    @PostMapping("/album/{albumId}/photos/from-url")
    public Result<List<Photo>> saveFromUrl(@PathVariable Long albumId, @RequestBody PhotoFromUrlDTO dto) throws IOException {
        String url = dto.getUrl();
        if (url == null || url.isBlank()) throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.BAD_REQUEST, "url 不能为空");
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.UNAUTHORIZED);
        Album album = albumService.getById(albumId);
        if (album == null) throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.NOT_FOUND);
        Long fid = securityHelper.current().getFamilyId();
        if (!album.getFamilyId().equals(fid)) throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.FORBIDDEN);
        String ext = RemoteImage.extOf(url);
        String baseName = (dto.getName() == null || dto.getName().isBlank()) ? "ai" : dto.getName();
        String contentType = RemoteImage.contentTypeOf(ext);
        String savedUrl;
        if (url.startsWith("data:")) {
            savedUrl = fileService.upload(RemoteImage.decodeDataUrl(url), baseName + "." + ext, contentType,
                    albumId, album.getName());
        } else {
            // http(s) 走临时文件流式落盘:抓取全程不整包入堆
            Path tmp = RemoteImage.fetchToTemp(url);
            try {
                savedUrl = fileService.upload(tmp, baseName + "." + ext, contentType, albumId, album.getName());
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
        String desc = (dto.getDescription() == null || dto.getDescription().isBlank()) ? "AI 生图" : dto.getDescription();
        Photo photo = albumService.addPhoto(albumId, user, fid, savedUrl, desc, null);
        publicController.invalidateHomeCache(fid);
        return Result.success(List.of(photo));
    }

}