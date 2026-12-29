package com.ihomy.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 日程「记一笔」请求体。
 * 新建时必填 itemKey/itemName，不传 recordedAt 时取服务端当前时间。
 * 修改时间时只认 recordedAt。
 */
@Data
public class ScheduleRecordDTO {
    /** 预设事件稳定 key */
    private String itemKey;
    /** 预设事件名称(记录时快照) */
    private String itemName;
    /** 发生时间，补记和修改时传入，沿用日程的本地时间口径 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime recordedAt;
}
