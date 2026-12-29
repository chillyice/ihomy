package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.Result;
import com.ihomy.dto.AlbumDTO;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.*;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.*;
import java.io.IOException;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "账号隐私与家庭安全")
@RestController
@RequestMapping("/store")
@RequiredArgsConstructor
public class StoreController {
    private final StoreService store;
    private final AiConsentService aiConsent;

    @GetMapping("/ai-consent")
    public Result<AiConsentService.Page> aiConsent() {
        return Result.success(aiConsent.list());
    }

    @OperationLog(module="STORE", operationType="UPDATE", description="更新本人 AI 数据授权", saveArgs=false)
    @PostMapping("/ai-consent")
    public Result<Void> changeAiConsent(@RequestBody @Valid AiConsentService.Change change) {
        aiConsent.change(change);
        return Result.success();
    }

    @OperationLog(module="STORE", operationType="UPDATE", description="同意清单中的全部 AI 数据授权", saveArgs=false)
    @PostMapping("/ai-consent/all")
    public Result<Void> allowAllAiConsent(@RequestBody @Valid AiConsentService.AllowAll command) {
        aiConsent.allowAll(command);
        return Result.success();
    }

    @OperationLog(module="STORE", operationType="UPDATE", description="撤回本人在当前家庭的全部 AI 数据授权", saveArgs=false)
    @PostMapping("/ai-consent/revoke-all")
    public Result<Void> revokeAllAiConsent(@RequestBody @Valid AiConsentService.RevokeAll command) {
        aiConsent.revokeAll(command);
        return Result.success();
    }

    public record Agreement(@AssertTrue boolean accepted, @NotBlank @Size(max=64) String version) {}

    @GetMapping("/agreement")
    public Result<Map<String,Object>> agreement() {
        return Result.success(accounts.agreement());
    }

    @OperationLog(module="STORE", operationType="UPDATE", description="同意当前隐私协议", saveArgs=false)
    @PostMapping("/agreement")
    public Result<Void> acceptAgreement(@RequestBody @Valid Agreement body) {
        accounts.acceptAgreement(body.accepted(), body.version());
        return Result.success();
    }

    @GetMapping("/profile")
    public Result<Map<String, Object>> profile() {
        return Result.success(store.profile());
    }

    @GetMapping("/home")
    public Result<Map<String, Object>> home() {
        accounts.requireDedicated();
        return Result.success(store.home());
    }

    @GetMapping("/albums/{id}")
    public Result<List<Map<String, Object>>> photos(@PathVariable long id) {
        accounts.requireDedicated();
        return Result.success(store.photos(id));
    }

    @OperationLog(module = "STORE", operationType = "UPDATE", description = "处理本人隐私及家庭安全申请", saveArgs = false)
    @PostMapping("/actions")
    public Result<Void> action(@RequestBody @Valid StoreService.Command cmd) {
        guard.checkRate("store-action",String.valueOf(security.currentUserId()),40,60);
        store.act(cmd);
        return Result.success();
    }

    private final StoreReviewService review;
    private final StoreAccountService accounts;
    private final AuthGuardService guard;
    private final SecurityHelper security;
    private final AlbumService albums;

    public record Deletion(@NotBlank @Size(max=100) String password,@NotBlank @Size(max=64) String version,
                           @NotBlank @Size(max=64) String receipt) {}
    public record Secret(@NotBlank @Size(max=100) String password) {}
    public record Appeal(@Positive long report,@NotBlank @Size(max=180) String reason) {}
    public record AlbumName(@NotBlank @Size(max=60) String name,@NotBlank @Pattern(regexp="PRIVATE|FAMILY") String visibility) {}

    @GetMapping("/preview")
    public Result<Map<String,Object>> preview() {
        return Result.success(accounts.preview());
    }

    @OperationLog(module="STORE",operationType="UPDATE",description="申请注销账号",saveArgs=false)
    @PostMapping("/deletion")
    public Result<Void> delete(@Valid @RequestBody Deletion body) {
        accounts.request(body.password(),body.version(),body.receipt());
        return Result.success();
    }

    @OperationLog(module="STORE",operationType="EXPORT",description="导出本人数据",saveArgs=false)
    @PostMapping("/export")
    public void export(@Valid @RequestBody Secret body,HttpServletResponse response) throws IOException {
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition","attachment; filename=ihomy.zip");
        response.setHeader("Cache-Control","private, no-store");
        accounts.export(body.password(),response.getOutputStream());
    }

    @OperationLog(module="STORE",operationType="CREATE",description="创建家庭相册或私人相册",saveArgs=false)
    @PostMapping("/albums")
    public Result<Map<String,Long>> album(@Valid @RequestBody AlbumName body) {
        accounts.requireDedicated();
        store.requireOpen();
        AlbumDTO dto=new AlbumDTO();
        dto.setName(body.name().trim());
        dto.setVisibility(body.visibility());
        return Result.success(Map.of("id",albums.create(security.currentUser(),security.current().getFamilyId(),dto).getId()));
    }

    @OperationLog(module="STORE",operationType="CREATE",description="生成一次性家庭邀请",saveArgs=false)
    @PostMapping("/invite/{role}")
    public Result<String> invite(@PathVariable String role) {
        return Result.success(review.invite(role));
    }

    @OperationLog(module="STORE",operationType="CREATE",description="生成当面配对码",saveArgs=false)
    @PostMapping("/code")
    public Result<String> code() {
        return Result.success(review.code());
    }

    @OperationLog(module="STORE",operationType="UPDATE",description="确认监护关系和单独同意",saveArgs=false)
    @PostMapping("/pair")
    public Result<Void> pair(@Valid @RequestBody StoreReviewService.Pair body) {
        review.pair(body);
        return Result.success();
    }

    @OperationLog(module="STORE",operationType="CREATE",description="提交账号访问申诉",saveArgs=false)
    @PostMapping("/appeal")
    public Result<Void> appeal(@Valid @RequestBody Appeal body) {
        review.appeal(body.report(),body.reason());
        return Result.success();
    }

    @GetMapping("/inbox")
    public Result<List<Map<String,Object>>> inbox(@RequestParam(defaultValue="0") long cursor) {
        return Result.success(review.inbox(cursor));
    }

    @OperationLog(module="STORE",operationType="UPDATE",description="复核家庭与账号事项",saveArgs=false)
    @PostMapping("/review/{id}")
    public Result<Void> review(@PathVariable long id,@Valid @RequestBody StoreReviewService.Decision body) {
        review.review(id,body);
        return Result.success();
    }

    @OperationLog(module="STORE",operationType="UPDATE",description="重试注销文件清理",saveArgs=false)
    @PostMapping("/retry/{id}")
    public Result<Void> retry(@PathVariable long id) throws IOException {
        review.retry(id);
        return Result.success();
    }
}
