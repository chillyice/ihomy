package com.ihomy.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Setter;

import java.time.LocalDate;

/**
 * 个人资料表单:昵称/头像/生日/性别,可部分更新。
 */
@Data
public class ProfileDTO {
    @Size(max = 50)
    private String nickname;
    @Size(max = 255)
    private String avatar;
    private LocalDate birthday;
    @Min(0) @Max(2)
    private Integer gender;

    /** 部分更新时不传 birthday 要保留，显式传 null 才清空。标志只由反序列化 setter 设置。 */
    @JsonIgnore
    @Setter(AccessLevel.NONE)
    private boolean birthdaySubmitted;

    @JsonSetter(value = "birthday", nulls = Nulls.SET)
    public void setBirthday(LocalDate birthday) {
        this.birthdaySubmitted = true;
        this.birthday = birthday;
    }
}
