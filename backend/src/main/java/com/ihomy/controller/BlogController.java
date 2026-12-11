package com.ihomy.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.ihomy.annotation.OperationLog;
import com.ihomy.annotation.RequirePermission;
import com.ihomy.common.BizException;
import com.ihomy.common.Result;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.BlogDTO;
import com.ihomy.entity.Blog;
import com.ihomy.entity.SysUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.BlogAiCoverService;
import com.ihomy.service.BlogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 博客接口:列表(按可见范围)/详情/发布/修改/删除。
 */
@Tag(name = "博客")
@RestController
@RequestMapping("/blog")
@RequiredArgsConstructor
public class BlogController {

    private final BlogService blogService;
    private final BlogAiCoverService blogAiCoverService;
    private final SecurityHelper securityHelper;
    private final com.ihomy.service.access.ViewerScopeResolver viewerScopeResolver;

    @Operation(summary = "博客分页列表")
    @GetMapping("/list")
    public Result<IPage<Blog>> list(@RequestParam(defaultValue = "1") int current,
                                    @RequestParam(defaultValue = "20") int size,
                                    @RequestParam(required = false) String keyword,
                                    @RequestParam(required = false) String category) {
        return Result.success(blogService.page(current, size, viewerScopeResolver.resolve(), keyword, category));
    }

    @Operation(summary = "博客分类列表（家庭级树形）")
    @GetMapping("/categories")
    public Result<List<Map<String, Object>>> categories() {
        return Result.success(blogService.categories(viewerScopeResolver.resolve().familyId()));
    }

    @Operation(summary = "博客分类计数（按可见权限全量统计）")
    @GetMapping("/categories/counts")
    public Result<List<Map<String, Object>>> categoryCounts() {
        return Result.success(blogService.categoryCounts(viewerScopeResolver.resolve()));
    }

    @Operation(summary = "新增分类")
    @OperationLog(module = "BLOG", operationType = "CREATE", description = "新建博客分类")
    @PostMapping("/categories")
    public Result<Void> addCategory(@RequestBody Map<String, Object> body) {
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        String name = (String) body.get("name");
        Long parentId = body.get("parentId") != null ? Long.valueOf(body.get("parentId").toString()) : null;
        blogService.addCategory(user.getFamilyId(), name, parentId);
        return Result.success();
    }

    @Operation(summary = "更新分类")
    @OperationLog(module = "BLOG", operationType = "UPDATE", description = "重命名博客分类")
    @PutMapping("/categories")
    public Result<Void> renameCategory(@RequestBody Map<String, Object> body) {
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        Long categoryId = Long.valueOf(body.get("id").toString());
        String newName = (String) body.get("name");
        Long parentId = body.get("parentId") != null ? Long.valueOf(body.get("parentId").toString()) : null;
        blogService.renameCategory(user.getFamilyId(), categoryId, newName, parentId);
        return Result.success();
    }

    @Operation(summary = "删除分类")
    @OperationLog(module = "BLOG", operationType = "DELETE", description = "删除博客分类")
    @DeleteMapping("/categories")
    public Result<Void> deleteCategory(@RequestParam Long id, @RequestParam(defaultValue = "move") String mode) {
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        blogService.deleteCategory(user.getFamilyId(), id, mode);
        return Result.success();
    }

    @Operation(summary = "博客详情")
    @GetMapping("/{id}")
    public Result<Blog> detail(@PathVariable Long id) {
        return Result.success(blogService.getDetail(id, viewerScopeResolver.resolve()));
    }

    @Operation(summary = "新建博客")
    @OperationLog(module = "BLOG", operationType = "CREATE", description = "发布博客")
    @PostMapping
    public Result<Blog> create(@Valid @RequestBody BlogDTO dto) {
        SysUser user = securityHelper.currentUser();
        return Result.success(blogService.create(user.getId(), user.getFamilyId(), dto));
    }

    @Operation(summary = "更新博客")
    @OperationLog(module = "BLOG", operationType = "UPDATE", description = "修改博客")
    @PutMapping("/{id}")
    public Result<Blog> update(@PathVariable Long id, @Valid @RequestBody BlogDTO dto) {
        return Result.success(blogService.update(id, securityHelper.currentUserId(),
                securityHelper.currentUser().getFamilyId(), dto));
    }

    @Operation(summary = "删除博客")
    @OperationLog(module = "BLOG", operationType = "DELETE", description = "删除博客")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        blogService.delete(id, securityHelper.currentUserId(), securityHelper.currentUser().getFamilyId(),
                securityHelper.isOwner());
        return Result.success();
    }

    // ========== AI 封面:按标题与正文出图,落盘后回填封面地址 ==========

    public record AiCoverSetting(@jakarta.validation.constraints.NotNull Boolean enabled) {}

    /** 家庭开关与图片模型可用状态:available=false 时编辑页不显示 AI 入口 */
    @Operation(summary = "博客 AI 封面配置状态")
    @GetMapping("/ai-cover")
    public Result<Map<String, Object>> aiCoverStatus() {
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        return Result.success(blogAiCoverService.status(user.getFamilyId()));
    }

    /** 总开关(家长):开启后编辑页封面上传框右侧出现 AI 生图入口 */
    @Operation(summary = "设置博客 AI 封面总开关")
    @OperationLog(module = "BLOG", operationType = "UPDATE", description = "设置博客 AI 封面开关")
    @RequirePermission("family:manage")
    @PutMapping("/ai-cover/settings")
    public Result<Void> setAiCover(@Valid @RequestBody AiCoverSetting body) {
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        blogAiCoverService.setEnabled(user.getFamilyId(), body.enabled());
        return Result.success();
    }

    /** 生成封面:按标题+正文出图并落盘,返回 { url } */
    @Operation(summary = "AI 生成博客封面")
    @OperationLog(module = "BLOG", operationType = "CREATE", description = "AI 生成博客封面", saveArgs = false)
    @PostMapping("/ai-cover")
    public Result<Map<String, Object>> aiCover(@RequestBody Map<String, Object> body) {
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        String title = body.get("title") == null ? null : String.valueOf(body.get("title"));
        String content = body.get("content") == null ? null : String.valueOf(body.get("content"));
        return Result.success(blogAiCoverService.generate(user.getFamilyId(), title, content));
    }
}
