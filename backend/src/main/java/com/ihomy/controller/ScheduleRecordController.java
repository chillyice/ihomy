package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.BizException;
import com.ihomy.common.Result;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.ScheduleRecordDTO;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.ScheduleRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 日程「记一笔」接口:全部需登录,记录只归当前登录人本人可见可改可删(个人私有)。
 * 新增走 Idempotency-Key 幂等，实时记录另有 2 秒防抖，补记只合并同一事件的相同时间。
 */
@Tag(name = "日程记一笔")
@RestController
@RequestMapping("/schedule/record")
@RequiredArgsConstructor
public class ScheduleRecordController {

    private final ScheduleRecordService scheduleRecordService;
    private final SecurityHelper securityHelper;

    private LoginUser current() {
        return securityHelper.current();
    }

    @Operation(summary = "记一笔或补记", description = "不传 recordedAt 时按当前时间记录，同事件 2 秒防抖。"
            + "补记传 yyyy-MM-dd HH:mm:ss，不能晚于当前时间。均支持 Idempotency-Key，created=false 表示返回已有记录。")
    @OperationLog(module = "SCHEDULE", operationType = "CREATE", description = "新增记一笔记录")
    @PostMapping
    public Result<Map<String, Object>> create(@RequestBody ScheduleRecordDTO dto,
                                              @RequestHeader(name = "Idempotency-Key", required = false) String clientKey) {
        LoginUser user = current();
        return Result.success(scheduleRecordService.create(user.getUserId(), user.getFamilyId(), dto, clientKey));
    }

    @Operation(summary = "修改记一笔记录时间")
    @OperationLog(module = "SCHEDULE", operationType = "UPDATE", description = "修改记一笔时间")
    @PutMapping("/{id}")
    public Result<Map<String, Object>> update(@PathVariable Long id, @RequestBody ScheduleRecordDTO dto) {
        LoginUser user = current();
        return Result.success(scheduleRecordService.updateTime(user.getUserId(), id,
                dto == null ? null : dto.getRecordedAt()));
    }

    @Operation(summary = "删除记一笔记录(撤回)")
    @OperationLog(module = "SCHEDULE", operationType = "DELETE", description = "删除记一笔记录")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        scheduleRecordService.delete(current().getUserId(), id);
        return Result.success();
    }

    @Operation(summary = "记一笔记录明细(默认最近 7 天,最多 366 天)")
    @GetMapping("/list")
    public Result<List<Map<String, Object>>> list(@RequestParam(name = "from", required = false) String from,
                                                  @RequestParam(name = "to", required = false) String to,
                                                  @RequestParam(name = "itemKey", required = false) String itemKey) {
        return Result.success(scheduleRecordService.list(current().getUserId(),
                parseDate(from, "开始日期"), parseDate(to, "结束日期"), itemKey));
    }

    @Operation(summary = "记一笔报表(次数/活跃天数/每日趋势/事件汇总/明细)")
    @GetMapping("/report")
    public Result<Map<String, Object>> report(@RequestParam(name = "from", required = false) String from,
                                              @RequestParam(name = "to", required = false) String to,
                                              @RequestParam(name = "itemKey", required = false) String itemKey) {
        return Result.success(scheduleRecordService.report(current().getUserId(),
                parseDate(from, "开始日期"), parseDate(to, "结束日期"), itemKey));
    }

    /** 可选的日期参数:空=交给服务层默认区间;格式不对按参数错误 */
    private LocalDate parseDate(String raw, String label) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception e) {
            throw new BizException(ResultCode.BAD_REQUEST, label + "格式不正确，请使用 YYYY-MM-DD");
        }
    }
}
