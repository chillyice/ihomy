package com.ihomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 「取或建」自动备份相册的表单。
 * key 是设备端的稳定标识(android、ios 或 mac 前缀，旧设备保持原键),name 是当前界面语言下的相册名(由客户端传,服务端不认这个名字)。
 */
@Data
public class AlbumBackupDTO {

    public static final String KEY_PATTERN = "(?:android|ios|mac):[A-Za-z0-9_-]{1,56}";

    @NotBlank(message = "备份标识不能为空")
    @Pattern(regexp = KEY_PATTERN, message = "备份标识格式不正确")
    private String key;

    @NotBlank(message = "相册名不能为空")
    @Size(max = 100, message = "相册名最长 100 个字符")
    private String name;
}
