package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.ProfileDTO;
import com.ihomy.entity.SysUser;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.SecurityHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProfileService {
    private final SysUserMapper users;
    private final SecurityHelper security;

    public SysUser update(ProfileDTO form) {
        SysUser current = security.currentUser();
        if (current == null) throw new BizException(ResultCode.UNAUTHORIZED);
        String nickname = form.getNickname() == null ? null : form.getNickname().strip();
        if (nickname != null && nickname.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "请输入昵称");
        }
        if (nickname == null && form.getAvatar() == null && !form.isBirthdaySubmitted() && form.getGender() == null) {
            return current;
        }

        // currentUser.familyId 是当前会话家庭，不能用整行更新把它写成主家庭。
        // 仅提交表单实际携带的列，避免并发修改的在线状态、密码等被缓存值覆盖。
        users.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, current.getId())
                .set(nickname != null, SysUser::getNickname, nickname)
                .set(form.getAvatar() != null, SysUser::getAvatar, form.getAvatar())
                .set(form.isBirthdaySubmitted(), SysUser::getBirthday, form.getBirthday())
                .set(form.getGender() != null, SysUser::getGender, form.getGender()));
        security.invalidateUser(current.getId());
        SysUser updated = security.currentUser();
        if (updated == null) throw new BizException(ResultCode.USER_NOT_FOUND);
        return updated;
    }
}
