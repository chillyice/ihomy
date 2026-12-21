package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.Result;
import com.ihomy.mapper.StoreCaseMapper.Entry;
import com.ihomy.service.StoreService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "iOS 商店版")
@RestController
@RequestMapping("/store")
@ConditionalOnProperty(name = "ihomy.store.enabled", havingValue = "true")
@RequiredArgsConstructor
public class StoreController {
    private final StoreService store;

    @GetMapping("/profile")
    public Result<Map<String, Object>> profile() {
        return Result.success(store.profile());
    }

    @GetMapping("/home")
    public Result<Map<String, Object>> home() {
        return Result.success(store.home());
    }

    @GetMapping("/albums/{id}")
    public Result<List<Map<String, Object>>> photos(@PathVariable long id) {
        return Result.success(store.photos(id));
    }

    @OperationLog(module = "STORE", operationType = "UPDATE", description = "处理本人隐私及家庭安全申请", saveArgs = false)
    @PostMapping("/actions")
    public Result<Void> action(@RequestBody @Valid StoreService.Command cmd) {
        store.act(cmd);
        return Result.success();
    }

    @GetMapping("/review/{kind}")
    public Result<List<Entry>> queue(@PathVariable String kind) {
        return Result.success(store.queue(kind));
    }

    @OperationLog(module = "STORE", operationType = "UPDATE", description = "复核商店版举报或监护申请", saveArgs = false)
    @PostMapping("/review/{id}/{decision}")
    public Result<Void> review(@PathVariable long id, @PathVariable String decision) {
        store.review(id,decision);
        return Result.success();
    }
}
