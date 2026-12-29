package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.Result;
import com.ihomy.dto.TouchDTO.*;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.TouchHandoff;
import com.ihomy.service.TouchService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "一碰即达")
@RestController
@RequestMapping("/touch")
@RequiredArgsConstructor
public class TouchController {
    private final SecurityHelper security;
    private final TouchService tags;
    private final TouchHandoff handoff;

    @GetMapping("/mine")
    public Result<Page<Summary>> mine(@RequestParam(defaultValue="") String query, @RequestParam(required=false) Long before) {
        return Result.success(tags.mine(security.current(), query, before));
    }

    @GetMapping("/choices")
    public Result<Page<Choice>> choices(@RequestParam Kind kind, @RequestParam(defaultValue="") String query,
                                       @RequestParam(required=false) Long before) {
        return Result.success(tags.choices(security.current(), kind, query, before));
    }

    @GetMapping("/choice")
    public Result<Choice> choice(@RequestParam Kind kind, @RequestParam String id) {
        return Result.success(tags.choice(security.current(), kind, id));
    }

    @PostMapping("/manage")
    public Result<Card> manage(@Valid @RequestBody Key key) {
        return Result.success(tags.manage(security.current(), key.code()));
    }

    @PostMapping("/open")
    public Result<Card> open(@Valid @RequestBody Scan scan) {
        return Result.success(tags.open(security.current(), scan, true));
    }

    @OperationLog(module="TOUCH", operationType="UPDATE", description="保存一碰即达标签", saveArgs=false)
    @PostMapping("/save")
    public Result<Card> save(@Valid @RequestBody Draft draft) {
        return Result.success(tags.save(security.current(), draft));
    }

    @OperationLog(module="TOUCH", operationType="UPDATE", description="调整一碰即达标签状态", saveArgs=false)
    @PostMapping("/change")
    public Result<Void> change(@Valid @RequestBody Command cmd) {
        tags.change(security.current(), cmd);
        return Result.success();
    }

    @GetMapping("/stations")
    public Result<List<Station>> stations(@RequestParam long familyId) {
        return Result.success(handoff.available(security.current(), familyId));
    }

    @OperationLog(module="TOUCH", operationType="CREATE", description="开启本机接收", saveArgs=false)
    @PostMapping("/start")
    public Result<Channel> start(@Valid @RequestBody Start start) {
        return Result.success(handoff.start(security.current(), start));
    }

    @OperationLog(module="TOUCH", operationType="CREATE", description="投送一碰即达标签", saveArgs=false)
    @PostMapping("/send")
    public Result<Void> send(@Valid @RequestBody Send send) {
        handoff.send(security.current(), send);
        return Result.success();
    }

    @PostMapping("/poll")
    public Result<Scan> poll(@Valid @RequestBody Poll poll) {
        return Result.success(handoff.poll(security.current(), poll, false));
    }

    @OperationLog(module="TOUCH", operationType="DELETE", description="关闭本机接收", saveArgs=false)
    @PostMapping("/stop")
    public Result<Void> stop(@Valid @RequestBody Poll poll) {
        handoff.poll(security.current(), poll, true);
        return Result.success();
    }
}
