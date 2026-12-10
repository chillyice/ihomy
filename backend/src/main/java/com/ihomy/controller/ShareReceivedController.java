package com.ihomy.controller;

import com.ihomy.common.Result;
import com.ihomy.entity.SysUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.ShareReceivedService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 「分享给我的」只读聚合入口:接收家庭按类型浏览别人分享来的内容。
 * 游客/无家庭上下文返回空列表;类型与内容都受 content_audience 行约束,
 * 不提供目录、搜索与对方成员名单。
 */
@Tag(name = "分享给我的")
@RestController
@RequestMapping("/share/received")
@RequiredArgsConstructor
public class ShareReceivedController {

    private final ShareReceivedService shareReceivedService;
    private final SecurityHelper securityHelper;

    @Operation(summary = "分享给我的类型计数")
    @GetMapping("/summary")
    public Result<List<Map<String, Object>>> summary() {
        SysUser user = securityHelper.currentUser();
        if (user == null || user.getFamilyId() == null) return Result.success(List.of());
        return Result.success(shareReceivedService.summary(user.getFamilyId()));
    }

    @Operation(summary = "分享给我的内容列表(按类型分页)")
    @GetMapping
    public Result<Map<String, Object>> list(@RequestParam(required = false) String type,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        SysUser user = securityHelper.currentUser();
        if (user == null || user.getFamilyId() == null) {
            Map<String, Object> empty = new java.util.LinkedHashMap<>();
            empty.put("type", type);
            empty.put("page", 1);
            empty.put("size", 20);
            empty.put("total", 0);
            empty.put("items", List.of());
            return Result.success(empty);
        }
        return Result.success(shareReceivedService.received(user.getFamilyId(), type, page, size));
    }
}
