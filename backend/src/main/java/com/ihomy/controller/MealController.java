package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.Result;
import com.ihomy.dto.MealDTO;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.MealService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@Tag(name = "厨房整餐")
@RestController
@RequestMapping("/kitchen/meals")
@RequiredArgsConstructor
public class MealController {
    private final SecurityHelper security;
    private final MealService meals;
    private final com.ihomy.service.MealPush push;

    public record Subscription(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=100) String device,
                               @jakarta.validation.constraints.Size(max=2048) String token) {}

    @GetMapping("/push")
    public Result<String> pushKey() {
        return Result.success(push.key());
    }

    @OperationLog(module = "RECIPE", operationType = "UPDATE", description = "调整厨房后台提醒", saveArgs = false)
    @PostMapping("/push")
    public Result<Boolean> subscribe(@Valid @RequestBody Subscription request) {
        return Result.success(push.subscribe(security.current(),request.device(),request.token()));
    }

    @Operation(summary = "整餐选菜，按家庭批量读取食谱")
    @GetMapping("/catalog")
    public Result<List<MealService.Choice>> catalog() {
        return Result.success(meals.catalog(security.current()));
    }

    @Operation(summary = "读取当前家庭的整餐计划、步骤快照及计时")
    @GetMapping
    public Result<MealDTO> meal(@RequestParam LocalDate day, @RequestParam String slot) {
        return Result.success(meals.read(security.current(), day, slot));
    }

    @Operation(summary = "按日期查看家庭菜单和做饭记录，最多31天")
    @GetMapping("/range")
    public Result<List<MealDTO>> range(@RequestParam LocalDate start, @RequestParam LocalDate end) {
        return Result.success(meals.range(security.current(), start, end));
    }

    @Operation(summary = "接续整餐的一道菜，保留其他菜的进度")
    @OperationLog(module = "RECIPE", operationType = "UPDATE", description = "更新整餐跟做步骤", saveArgs = false)
    @PostMapping("/step")
    public Result<MealDTO> step(@Valid @RequestBody MealDTO.Advance advance) {
        return Result.success(meals.advance(security.current(), advance));
    }

    @Operation(summary = "按版本保存整餐、点菜、确认扣减或撤销扣减")
    @OperationLog(module = "RECIPE", operationType = "UPDATE", description = "更新家庭用餐计划", saveArgs = false)
    @PostMapping
    public Result<MealDTO> save(@Valid @RequestBody MealDTO.Command command) {
        return Result.success(meals.change(security.current(), command));
    }
}
