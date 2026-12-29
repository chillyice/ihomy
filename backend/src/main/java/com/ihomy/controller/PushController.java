package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.Result;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.PushRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@Tag(name="设备通知")
@RestController
@RequestMapping("/notification")
@RequiredArgsConstructor
@Profile("!apple-review")
@ConditionalOnProperty(name="ihomy.apns.enabled", havingValue="true")
public class PushController {
    private final SecurityHelper security;
    private final PushRegistry registry;

    @Operation(summary="更新当前家庭的本机通知订阅")
    @OperationLog(module="NOTIFICATION", operationType="UPDATE", description="更新本机通知订阅", saveArgs=false)
    @PutMapping("/device")
    public Result<Boolean> update(@Valid @RequestBody PushRegistry.Device device) {
        return Result.success(registry.update(security.current(),device));
    }
}
