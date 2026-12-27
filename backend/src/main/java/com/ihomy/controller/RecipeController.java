package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.BizException;
import com.ihomy.common.Result;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.RecipeDTO;
import com.ihomy.entity.Family;
import com.ihomy.entity.Recipe;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.FamilyMapper;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.FileService;
import com.ihomy.service.RecipeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 厨房菜谱接口:菜单页(按类别分组 + 今日推荐)/ 菜谱详情 / CRUD。
 * 菜谱列表与详情对游客开放:未登录时按演示家庭取数(与相册一致,见 AlbumController)。
 */
@Tag(name = "厨房")
@RestController
@RequestMapping("/kitchen")
@RequiredArgsConstructor
public class RecipeController {

    private final RecipeService recipeService;
    private final FileService fileService;
    private final SecurityHelper securityHelper;
    private final FamilyMapper familyMapper;

    /** 当前家庭;未登录(游客)落到默认演示家庭 */
    private Long resolveFamilyId(SysUser user) {
        if (user != null) return user.getFamilyId();
        Family f = familyMapper.selectDefault();
        return f == null ? null : f.getId();
    }

    @Operation(summary = "菜单页(按类别分组 + 今日推荐)")
    @GetMapping("/menu")
    public Result<Map<String, Object>> menu() {
        return Result.success(recipeService.menu(resolveFamilyId(securityHelper.currentUser())));
    }

    @Operation(summary = "菜谱详情")
    @GetMapping("/recipe/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        SysUser user = securityHelper.currentUser();
        return Result.success(recipeService.detail(id, resolveFamilyId(user), user == null));
    }

    @Operation(summary = "上传家庭菜谱步骤的照片、视频或语音")
    @OperationLog(module = "RECIPE", operationType = "CREATE", description = "上传菜谱步骤媒体", saveArgs = false)
    @PostMapping("/media")
    public Result<Map<String, String>> media(@RequestParam("file") MultipartFile file) {
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        return Result.success(Map.of("url", fileService.uploadRecipeMedia(file, user.getFamilyId())));
    }

    @Operation(summary = "新增菜谱")
    @OperationLog(module = "RECIPE", operationType = "CREATE", description = "新增菜谱", saveArgs = false)
    @PostMapping("/recipe")
    public Result<Recipe> create(@Valid @RequestBody RecipeDTO dto) {
        SysUser user = securityHelper.currentUser();
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        return Result.success(recipeService.create(user.getId(), user.getFamilyId(), dto));
    }

    @Operation(summary = "更新菜谱")
    @OperationLog(module = "RECIPE", operationType = "UPDATE", description = "更新菜谱", saveArgs = false)
    @PutMapping("/recipe/{id}")
    public Result<Recipe> update(@PathVariable Long id, @Valid @RequestBody RecipeDTO dto) {
        SysUser user = securityHelper.currentUser();
        return Result.success(recipeService.update(id, user.getFamilyId(), user.getId(), securityHelper.isOwner(), dto));
    }

    @Operation(summary = "删除菜谱")
    @OperationLog(module = "RECIPE", operationType = "DELETE", description = "删除菜谱")
    @DeleteMapping("/recipe/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        SysUser user = securityHelper.currentUser();
        recipeService.delete(id, user.getFamilyId(), user.getId(), securityHelper.isOwner());
        return Result.success();
    }
}
