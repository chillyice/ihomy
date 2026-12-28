package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.Ips;
import com.ihomy.common.Result;
import com.ihomy.dto.RegisterDTO;
import com.ihomy.service.AuthGuardService;
import com.ihomy.service.StoreAccountService;
import com.ihomy.service.StoreReviewService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Tag(name = "运营信息与注销回执")
@RestController
@RequestMapping("/public/store")
@RequiredArgsConstructor
public class StorePublicController {
    private final StoreAccountService accounts;
    private final StoreReviewService review;
    private final AuthGuardService guard;
    @Value("${ihomy.store.app-icp:}")
    private String appIcp = "";
    @Value("${ihomy.store.app-police:}")
    private String appPolice = "";

    public record Receipt(@NotBlank @Size(max=64) String receipt) {}
    public record Registration(@Valid @NotNull RegisterDTO account,@NotBlank @Size(max=24) String version) {}

    @GetMapping("/policy")
    public Result<Map<String,Object>> policy() {
        return Result.success(publicDetails(accounts.details(), appIcp, appPolice));
    }

    // Display metadata stays outside the agreement digest.
    static Map<String,Object> publicDetails(Map<String,Object> details, String icp, String police) {
        var result = new java.util.LinkedHashMap<>(details);
        if (icp.strip().matches("\\p{IsHan}ICP备[0-9]{6,12}号-[0-9]+A")) {
            result.put("appIcp", icp.strip());
        }
        if (police.strip().matches("\\p{IsHan}公网安备\\s?[0-9]{14}号")) {
            result.put("appPolice", police.strip());
        }
        return result;
    }

    @PostMapping("/receipt")
    public Result<String> receipt(@Valid @RequestBody Receipt body,HttpServletRequest request) {
        guard.checkRate("store-status",Ips.realIp(request),20,60);
        return Result.success(accounts.status(body.receipt()));
    }

    @OperationLog(module="STORE",operationType="CREATE",description="凭家庭邀请创建家庭账号",saveArgs=false)
    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody Registration body,HttpServletRequest request) {
        accounts.requireDedicated();
        guard.checkRate("store-register",Ips.realIp(request),10,3600);
        review.register(body.account(),body.version());
        return Result.success();
    }
}
