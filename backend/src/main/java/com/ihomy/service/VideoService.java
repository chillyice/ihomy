package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.common.PointsRuleConst;
import com.ihomy.common.UserNames;
import com.ihomy.dto.VideoDTO;
import com.ihomy.entity.StorageDevice;
import com.ihomy.entity.SysUser;
import com.ihomy.entity.Video;
import com.ihomy.entity.VideoWish;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.mapper.VideoMapper;
import com.ihomy.mapper.VideoWishMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ContentKind;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 放映厅业务:家庭视频库(豆瓣式元数据,软删)与"想看"清单,
 * 改删视频校验上传者或家长，列表和播放地址共用内容可见性规则。
 * 设备映射的影子视频(video_url=storage:// 逻辑地址)出接口时换签名中转 URL。
 */
@Service
@RequiredArgsConstructor
public class VideoService {

    private final VideoMapper videoMapper;
    private final VideoWishMapper videoWishMapper;
    private final SysUserMapper sysUserMapper;
    private final com.ihomy.mapper.StorageDeviceMapper storageDeviceMapper;
    private final SignedUrlService signedUrlService;
    private final PointsService pointsService;
    private final FileService fileService;
    private final ContentAccessService contentAccess;
    private final AudienceService audienceService;

    /** 视频列表:按家庭/可见范围过滤(补上此前漏掉的可见性判定),支持关键字/类型搜索,附带上传者昵称与来源设备信息 */
    public List<Map<String, Object>> list(ViewerScope viewer, String keyword, String mediaType) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (viewer.familyId() == null) return result;
        LambdaQueryWrapper<Video> qw = new LambdaQueryWrapper<>();
        contentAccess.applyVisible(qw, ContentKind.VIDEO, viewer,
                Video::getFamilyId, Video::getUploaderId, Video::getVisibility, Video::getId);
        qw.eq(Video::getDeleted, 0)
          .eq(mediaType != null && !mediaType.isBlank(), Video::getMediaType, mediaType)
          .like(keyword != null && !keyword.isBlank(), Video::getTitle, keyword)
          .orderByDesc(Video::getCreatedAt);
        List<Video> videos = videoMapper.selectList(qw);
        Map<Long, SysUser> userMap = batchUsers(videos.stream().map(Video::getUploaderId));
        Map<Long, StorageDevice> deviceMap = batchDevices(videos);
        Map<Long, Map<String, Object>> shared = audienceService.sharedSources(
                com.ihomy.service.access.ContentKind.VIDEO,
                videos.stream().map(Video::getId).toList(), viewer.familyId());
        for (Video v : videos) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", v.getId());
            m.put("title", v.getTitle());
            m.put("originalTitle", v.getOriginalTitle());
            m.put("mediaType", v.getMediaType());
            m.put("genres", v.getGenres());
            m.put("region", v.getRegion());
            m.put("year", v.getYear());
            m.put("language", v.getLanguage());
            m.put("duration", v.getDuration());
            m.put("episodes", v.getEpisodes());
            m.put("director", v.getDirector());
            m.put("actors", v.getActors());
            m.put("rating", v.getRating());
            m.put("intro", v.getIntro());
            m.put("poster", signedUrlService.resolve(v.getPoster()));
            m.put("videoUrl", signedUrlService.resolve(v.getVideoUrl()));
            m.put("uploaderId", v.getUploaderId());
            SysUser u = v.getUploaderId() == null ? null : userMap.get(v.getUploaderId());
            m.put("uploaderName", UserNames.of(u));
            m.put("sourceDeviceId", v.getSourceDeviceId());
            m.put("sourceDir", v.getSourceDir());
            m.put("syncStatus", v.getSyncStatus());
            StorageDevice d = v.getSourceDeviceId() == null ? null : deviceMap.get(v.getSourceDeviceId());
            m.put("sourceDeviceName", d == null ? null : d.getName());
            m.put("createdAt", v.getCreatedAt());
            m.put("familyId", v.getFamilyId());
            m.put("visibility", v.getVisibility());
            if (shared.containsKey(v.getId())) {
                m.put("readOnly", true);
                m.put("sharedFrom", shared.get(v.getId()));
            }
            result.add(m);
        }
        return result;
    }

    /** 入库视频:默认 movie 类型、家庭可见、未删除 */
    public Video create(Long userId, Long familyId, VideoDTO dto) {
        Video v = new Video();
        apply(v, dto);
        v.setUploaderId(userId);
        v.setFamilyId(familyId);
        v.setVisibility(DictConst.visibility(dto.getVisibility()));
        v.setDeleted(0);
        videoMapper.insert(v);
        pointsService.addRecordIfEnabled(userId, familyId, PointsRuleConst.VIDEO, "REWARD", "发布视频");
        return v;
    }

    /** 更新视频:仅上传者或家长,且须同家庭;设备映射视频的 video_url 由映射管理,不允许被编辑覆盖 */
    public Video update(Long id, Long familyId, Long currentUserId, boolean isOwner, VideoDTO dto) {
        Video v = requireOwn(id, familyId, currentUserId, isOwner);
        String mappedUrl = v.getSourcePath() == null ? null : v.getVideoUrl();
        apply(v, dto);
        if (mappedUrl != null) v.setVideoUrl(mappedUrl);
        videoMapper.updateById(v);
        return v;
    }

    /** 播放地址:storage:// 逻辑地址现签(列表返回的签名 URL 10 分钟过期,点击播放时取新的) */
    public Map<String, String> playUrl(Long id, ViewerScope viewer) {
        Video v = videoMapper.selectById(id);
        if (v == null || (v.getDeleted() != null && v.getDeleted() == 1)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        // 与视频列表使用同一家庭范围。登录成员仅在命中受众时读取别家的作品，
        // 同家庭仍要检查 PRIVATE，游客只读演示家庭的公开内容。
        Long familyId = viewer.familyId();
        if (familyId == null) throw new BizException(ResultCode.NOT_FOUND);
        boolean sameFamily = familyId.equals(v.getFamilyId());
        boolean shared = !sameFamily && !viewer.guest() && audienceService.sharedTo(ContentKind.VIDEO, id, familyId);
        if (!sameFamily && !shared) throw new BizException(ResultCode.NOT_FOUND);
        contentAccess.assertViewable(ContentKind.VIDEO, v.getFamilyId(), v.getUploaderId(), v.getVisibility(),
                viewer, shared);
        return Map.of("url", signedUrlService.resolve(v.getVideoUrl()));
    }

    /** 删除视频:改为逻辑删入回收站,视频文件与海报保留至彻底删除 */
    public void delete(Long id, Long familyId, Long currentUserId, boolean isOwner) {
        requireOwn(id, familyId, currentUserId, isOwner);
        videoMapper.softDeleteById(id);
        audienceService.revokeContent(ContentKind.VIDEO, id);
    }

    /** DTO 字段落库,mediaType 缺省补 movie */
    private void apply(Video v, VideoDTO dto) {
        v.setTitle(dto.getTitle());
        v.setOriginalTitle(dto.getOriginalTitle());
        v.setMediaType(dto.getMediaType() == null ? "movie" : dto.getMediaType());
        v.setGenres(dto.getGenres());
        v.setRegion(dto.getRegion());
        v.setYear(dto.getYear());
        v.setLanguage(dto.getLanguage());
        v.setDuration(dto.getDuration());
        v.setEpisodes(dto.getEpisodes());
        v.setDirector(dto.getDirector());
        v.setActors(dto.getActors());
        v.setRating(dto.getRating());
        v.setIntro(dto.getIntro());
        v.setPoster(dto.getPoster());
        v.setVideoUrl(dto.getVideoUrl());
        if (dto.getVisibility() != null && !dto.getVisibility().isBlank()) {
            v.setVisibility(DictConst.visibility(dto.getVisibility()));
        }
    }

    /** 校验视频存在、未删除、同家庭,且操作者为上传者或家长 */
    private Video requireOwn(Long id, Long familyId, Long currentUserId, boolean isOwner) {
        Video v = videoMapper.selectById(id);
        if (v == null || (v.getDeleted() != null && v.getDeleted() == 1)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (familyId != null && !familyId.equals(v.getFamilyId())) {
            throw new BizException(ResultCode.NOT_FOUND); // 跨家庭一律当不存在,不泄露分享来的内容
        }
        if (!isOwner && !v.getUploaderId().equals(currentUserId)) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        return v;
    }

    /** 提交想看:状态 0=待入库 */
    public VideoWish addWish(Long userId, Long familyId, VideoWish wish) {
        wish.setRequesterId(userId);
        wish.setFamilyId(familyId);
        wish.setStatus(DictConst.VWISH_PENDING);
        wish.setDeleted(0);
        videoWishMapper.insert(wish);
        return wish;
    }

    /** 想看列表,附带请求者昵称 */
    public List<Map<String, Object>> listWishes(Long familyId) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (familyId == null) return result;
        LambdaQueryWrapper<VideoWish> qw = new LambdaQueryWrapper<>();
        qw.eq(VideoWish::getFamilyId, familyId)
          .eq(VideoWish::getDeleted, 0)
          .orderByDesc(VideoWish::getCreatedAt);
        List<VideoWish> wishes = videoWishMapper.selectList(qw);
        Map<Long, SysUser> userMap = batchUsers(wishes.stream().map(VideoWish::getRequesterId));
        for (VideoWish w : wishes) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", w.getId());
            m.put("title", w.getTitle());
            m.put("genres", w.getGenres());
            m.put("reason", w.getReason());
            m.put("status", w.getStatus());
            m.put("requesterId", w.getRequesterId());
            SysUser u = w.getRequesterId() == null ? null : userMap.get(w.getRequesterId());
            m.put("requesterName", UserNames.of(u));
            m.put("createdAt", w.getCreatedAt());
            result.add(m);
        }
        return result;
    }

    /** 批量取用户,返回 id→SysUser 映射(空集返空 Map) */
    private Map<Long, SysUser> batchUsers(java.util.stream.Stream<Long> ids) {
        java.util.Set<Long> set = ids.filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        if (set.isEmpty()) return Map.of();
        List<SysUser> users = sysUserMapper.selectBatchIds(set);
        Map<Long, SysUser> map = new HashMap<>(users.size() * 2);
        for (SysUser u : users) {
            map.put(u.getId(), u);
        }
        return map;
    }

    /** 批量取来源设备,返回 id→StorageDevice 映射(无映射视频返空 Map) */
    private Map<Long, StorageDevice> batchDevices(List<Video> videos) {
        java.util.Set<Long> set = new java.util.HashSet<>();
        for (Video v : videos) {
            if (v.getSourceDeviceId() != null) set.add(v.getSourceDeviceId());
        }
        if (set.isEmpty()) return Map.of();
        List<StorageDevice> devices = storageDeviceMapper.selectBatchIds(set);
        Map<Long, StorageDevice> map = new HashMap<>(devices.size() * 2);
        for (StorageDevice d : devices) {
            map.put(d.getId(), d);
        }
        return map;
    }

    /** 标记想看已入库(status=1),须同家庭 */
    public void markWishDone(Long id, Long familyId) {
        VideoWish w = videoWishMapper.selectById(id);
        if (w == null || (w.getDeleted() != null && w.getDeleted() == 1)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (familyId != null && !familyId.equals(w.getFamilyId())) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        w.setStatus(DictConst.VWISH_IMPORTED);
        videoWishMapper.updateById(w);
    }

    /** 删除想看(软删),须同家庭 */
    public void deleteWish(Long id, Long familyId) {
        VideoWish w = videoWishMapper.selectById(id);
        if (w == null || (w.getDeleted() != null && w.getDeleted() == 1)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (familyId != null && !familyId.equals(w.getFamilyId())) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        w.setDeleted(1);
        videoWishMapper.updateById(w);
    }
}
