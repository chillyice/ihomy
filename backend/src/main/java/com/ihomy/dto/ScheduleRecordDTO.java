package com.ihomy.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 日程「记一笔」请求体。
 * 新建时只认 itemKey/itemName(recordedAt 由服务端取当前时间);
 * 修改时间时只认 recordedAt。
 */
@Data
public class ScheduleRecordDTO {
    /** 预设事件稳定 key */
    private String itemKey;
    /** 预设事件名称(记录时快照) */
    private String itemName;
    /** 记录时间(仅改时间接口使用) */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime recordedAt;
}
