package com.ihomy.controller;

import io.swagger.v3.oas.annotations.tags.Tag;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.*;
import com.ihomy.mapper.AiTurnMapper.Owner;
import com.ihomy.mapper.AiTurnMapper.Turn;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.AiWorkspaceService;
import com.ihomy.service.AiCsvReport;
import com.ihomy.service.AiOfficeSync;
import java.io.IOException;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@Tag(name = "AI 聊天与文件工作台")
@RestController
@RequestMapping("/ai/workspace")
@RequiredArgsConstructor
public class AiWorkspaceController {
    private final SecurityHelper security;
    private final AiWorkspaceService workspace;
    private final AiOfficeSync office;
    private static final String UUID = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}";
    public record Send(@NotNull @Pattern(regexp=UUID) String id, @Pattern(regexp=UUID) String threadId,
                       @NotBlank @Size(max=8000) String prompt, @Pattern(regexp=UUID) String retryOf,
                       @Pattern(regexp=UUID) String sourceImage, Boolean draw) {}
    public record Title(@NotBlank @Size(max=80) String title) {}

    private Owner owner() {
        var user = security.current();
        if (user == null || user.getFamilyId() == null ||
                !("OWNER".equals(user.getRole()) || "MEMBER".equals(user.getRole())))
            throw new BizException(ResultCode.FORBIDDEN);
        return new Owner(user.getUserId(),user.getFamilyId());
    }

    private Owner officeOwner(String scope) {
        Owner o=owner();
        if(!(o.uid()+"/"+o.fid()).equals(scope)) throw new BizException(ResultCode.FORBIDDEN);
        return o;
    }

    @GetMapping("/office")
    public Result<List<AiOfficeSync.Entry>> files(@RequestHeader("X-Office-Scope") String scope,
                                                HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control","private, no-store");
        return Result.success(office.list(officeOwner(scope)));
    }

    @PostMapping(value="/office/{id}",consumes="multipart/form-data")
    @OperationLog(module="AI",operationType="CREATE",description="同步文件和成果",saveArgs=false)
    public Result<AiOfficeSync.Entry> publish(@RequestHeader("X-Office-Scope") String scope,
            @PathVariable String id,@RequestParam(defaultValue="") String expected,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file) throws IOException {
        return Result.success(office.publish(officeOwner(scope),id,expected,file));
    }

    @GetMapping("/office/{id}")
    public void download(@RequestHeader("X-Office-Scope") String scope,@PathVariable String id,
            @RequestParam String revision,HttpServletResponse response) throws IOException {
        var pack=office.read(officeOwner(scope),id,revision);
        try(var stream=pack.stream()) {
            response.setHeader("Cache-Control","private, no-store");
            response.setHeader("Content-Disposition","attachment; filename=office.pack");
            response.setHeader("X-Content-Type-Options","nosniff");
            response.setContentType("application/octet-stream");
            response.setContentLengthLong(pack.length());
            stream.transferTo(response.getOutputStream());
        }
    }

    @DeleteMapping("/office/{id}")
    @OperationLog(module="AI",operationType="DELETE",description="移除已同步的文件和成果",saveArgs=false)
    public Result<Boolean> removeFile(@RequestHeader("X-Office-Scope") String scope,
            @PathVariable String id,@RequestParam String revision) throws IOException {
        return Result.success(office.delete(officeOwner(scope),id,revision));
    }

    @GetMapping("/threads")
    public Result<AiWorkspaceService.Inbox> inbox() { return Result.success(workspace.inbox(owner())); }

    @GetMapping("/threads/{thread}")
    public Result<List<Turn>> history(@PathVariable String thread) {
        return Result.success(workspace.history(owner(),thread));
    }

    @PostMapping("/threads/{thread}/title")
    @OperationLog(module="AI",operationType="UPDATE",description="重命名 AI 对话",saveArgs=false)
    public Result<Boolean> title(@PathVariable String thread,@RequestBody @Valid Title body) {
        return Result.success(workspace.change(owner(),thread,body.title().strip()));
    }

    @DeleteMapping("/threads/{thread}")
    @OperationLog(module="AI",operationType="DELETE",description="删除 AI 对话",saveArgs=false)
    public Result<Boolean> delete(@PathVariable String thread) {
        return Result.success(workspace.change(owner(),thread,null));
    }

    @PostMapping(value="/csv",consumes="multipart/form-data")
    @OperationLog(module="AI",operationType="CREATE",description="分析月度 CSV",saveArgs=false)
    public Result<AiCsvReport> csv(@RequestParam("file") org.springframework.web.multipart.MultipartFile file,
                                    @RequestParam boolean refunds, @RequestParam boolean line) {
        owner();
        return Result.success(AiCsvReport.read(file,refunds,line));
    }

    @PostMapping("/runs")
    @OperationLog(module="AI",operationType="CREATE",description="发送 AI 消息",saveArgs=false)
    public Result<Turn> send(@RequestBody @Valid Send body) {
        return Result.success(workspace.send(owner(),body.id(),body.threadId(),body.prompt().strip(),body.retryOf(),null,
                body.sourceImage(),Boolean.TRUE.equals(body.draw())));
    }

    @PostMapping(value="/runs/picture",consumes="multipart/form-data")
    @OperationLog(module="AI",operationType="CREATE",description="发送 AI 图片消息",saveArgs=false)
    public Result<Turn> picture(@RequestParam String id, @RequestParam(required=false) String threadId,
            @RequestParam String prompt, @RequestParam(defaultValue="false") boolean draw,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        if (!id.matches(UUID) || (threadId!=null && !threadId.matches(UUID)) || prompt.isBlank() || prompt.length()>8000)
            throw new BizException(ResultCode.BAD_REQUEST);
        return Result.success(workspace.send(owner(),id,threadId,prompt.strip(),null,file,null,draw));
    }

    @GetMapping("/threads/{thread}/pictures/{picture}")
    public Result<java.util.Map<String,String>> picture(@PathVariable String thread, @PathVariable String picture,
            @RequestParam(defaultValue="true") boolean preview, HttpServletResponse response) {
        response.setHeader("Cache-Control","private, no-store");
        return Result.success(workspace.picture(owner(),thread,picture,preview));
    }

    @GetMapping("/runs/{id}")
    public Result<Turn> get(@PathVariable String id) { return Result.success(workspace.get(owner(),id)); }

    @PostMapping("/runs/{id}/stop")
    @OperationLog(module="AI",operationType="UPDATE",description="停止 AI 回复",saveArgs=false)
    public Result<Turn> stop(@PathVariable String id) { return Result.success(workspace.stop(owner(),id)); }

    @GetMapping(value="/runs/{id}/events",produces="text/event-stream")
    public SseEmitter events(@PathVariable String id, jakarta.servlet.http.HttpServletRequest request,
                             HttpServletResponse response) {
        Owner o = owner();
        Turn first = workspace.get(o,id);
        // SSE 完成时容器会再次分派同一请求。仅在该请求内保留认证，不创建会话。
        new org.springframework.security.web.context.RequestAttributeSecurityContextRepository()
                .saveContext(org.springframework.security.core.context.SecurityContextHolder.getContext(),request,response);
        response.setHeader("X-Accel-Buffering","no");
        response.setHeader("Cache-Control","private, no-store");
        var emitter = new SseEmitter(170000L);
        var closed = new AtomicBoolean();
        emitter.onCompletion(() -> closed.set(true));
        emitter.onTimeout(() -> closed.set(true));
        emitter.onError(e -> closed.set(true));
        Thread.startVirtualThread(() -> {
            try {
                Turn last = null;
                long sent = 0;
                for (int i=0; i<1600 && !closed.get(); i++) {
                    Turn t = i == 0 ? first : workspace.live(o,id);
                    if (!t.equals(last) || System.currentTimeMillis()-sent>=15000) {
                        emitter.send(SseEmitter.event().data(t,org.springframework.http.MediaType.APPLICATION_JSON));
                        last = t;
                        sent = System.currentTimeMillis();
                    }
                    if (!"RUNNING".equals(t.status())) break;
                    Thread.sleep(100);
                }
                emitter.complete();
            } catch (Exception cancelled) {
                emitter.complete();
            }
        });
        return emitter;
    }
}
