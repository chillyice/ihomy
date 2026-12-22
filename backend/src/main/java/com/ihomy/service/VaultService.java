package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.VaultItemDTO;
import com.ihomy.entity.SysUser;
import com.ihomy.entity.VaultItem;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.mapper.VaultItemMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 家庭保险箱业务:账密条目与保密文本条目的增删改查。
 *
 * 密码/保密文本以 AES-GCM 密文存储({@link ParameterService#encrypt},盐值 sys_parameter.aes-salt),
 * 列表与详情只回固定掩码,明文仅在 {@link #revealPassword}/{@link #revealSecret} 由后端解密返回。
 * 揭示前必须再次校验当前账号的登录密码(BCrypt),连续失败按账号/IP 限流;
 * 调用方接口带 @OperationLog,每次揭示(含失败)都落一条操作日志。
 * 可见范围:PRIVATE 仅创建人本人可见(严格仅自己,家庭家长也不可见)/ FAMILY 家庭可见。
 * 条目类型 kind=CREDENTIAL 账密 / SECRET 保密文本;编辑沿用原条目类型,不可互转。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VaultService {

    private final VaultItemMapper vaultItemMapper;
    private final SysUserMapper sysUserMapper;
    private final ParameterService parameterService;
    private final PasswordEncoder passwordEncoder;
    private final AuthGuardService authGuardService;

    /** 固定掩码:与真实长度无关,避免从列表泄露密码位数 */
    private static final String MASK = "••••••••";

    private static final Set<String> CATEGORIES =
            Set.of("SITE", "APP", "BANK", "SOCIAL", "DEVICE", "WIFI", "OTHER");

    /** 家庭保险箱列表:可见范围过滤(自己的 + 家庭共享的),创建人昵称批量回填(不做 N+1) */
    public List<Map<String, Object>> list(Long familyId, Long userId) {
        LambdaQueryWrapper<VaultItem> qw = new LambdaQueryWrapper<VaultItem>()
                .eq(VaultItem::getFamilyId, familyId)
                .and(w -> w.eq(VaultItem::getOwnerId, userId)
                        .or().eq(VaultItem::getVisibility, DictConst.VIS_FAMILY));
        qw.orderByDesc(VaultItem::getCreatedAt);
        List<VaultItem> items = vaultItemMapper.selectList(qw);
        if (items.isEmpty()) return List.of();

        Map<Long, String> names = sysUserMapper.selectBatchIds(
                        items.stream().map(VaultItem::getOwnerId).distinct().collect(Collectors.toList()))
                .stream().collect(Collectors.toMap(SysUser::getId,
                        u -> u.getNickname() != null ? u.getNickname() : u.getUsername(), (a, b) -> a));

        return items.stream().map(i -> {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", i.getId());
            map.put("kind", DictConst.vaultKind(i.getKind()));
            map.put("name", i.getName());
            map.put("category", i.getCategory());
            map.put("username", i.getUsername());
            map.put("passwordMasked", hasPassword(i) ? MASK : null);
            map.put("secretMasked", hasSecret(i) ? MASK : null);
            map.put("url", i.getUrl());
            map.put("tags", i.getTags());
            map.put("note", i.getNote());
            map.put("ownerId", i.getOwnerId());
            map.put("ownerName", names.getOrDefault(i.getOwnerId(), "未知成员"));
            map.put("visibility", i.getVisibility());
            map.put("createdAt", i.getCreatedAt());
            map.put("updatedAt", i.getUpdatedAt());
            return map;
        }).collect(Collectors.toList());
    }

    /** 新增条目:密码/保密文本立即加密入库,创建人默认可编辑 */
    public Long create(Long userId, Long familyId, VaultItemDTO dto) {
        String kind = DictConst.vaultKind(dto.getKind());
        VaultItem item = new VaultItem();
        item.setFamilyId(familyId);
        item.setOwnerId(userId);
        item.setKind(kind);
        item.setName(requireName(dto.getName()));
        item.setTags(blankToNull(dto.getTags()));
        item.setNote(blankToNull(dto.getNote()));
        item.setVisibility(normalizeVisibility(dto.getVisibility()));
        if (DictConst.VAULT_KIND_SECRET.equals(kind)) {
            // 保密文本只存加密内容,不占账密字段
            item.setCategory("OTHER");
            if (dto.getSecret() != null && !dto.getSecret().isEmpty()) {
                item.setSecretEnc(parameterService.encrypt(dto.getSecret()));
            }
        } else {
            item.setCategory(normalizeCategory(dto.getCategory()));
            item.setUsername(blankToNull(dto.getUsername()));
            item.setUrl(blankToNull(dto.getUrl()));
            if (dto.getPassword() != null && !dto.getPassword().isEmpty()) {
                item.setPasswordEnc(parameterService.encrypt(dto.getPassword()));
            }
        }
        vaultItemMapper.insert(item);
        return item.getId();
    }

    /** 编辑条目:password/secret 为空表示不改密文(只改其他字段);类型沿用原条目,不可互转 */
    public void update(Long id, Long familyId, Long userId, VaultItemDTO dto) {
        VaultItem item = require(id, familyId, userId);
        boolean secretKind = DictConst.VAULT_KIND_SECRET.equals(DictConst.vaultKind(item.getKind()));
        // 只 SET 本次提交的业务字段:updateById 会把实体里读出的旧 updated_at 一起写回,
        // 抑制列上 ON UPDATE CURRENT_TIMESTAMP,前端「更新于」永远停在创建时间
        LambdaUpdateWrapper<VaultItem> uw = new LambdaUpdateWrapper<VaultItem>()
                .eq(VaultItem::getId, id);
        boolean changed = false;
        if (dto.getName() != null) {
            uw.set(VaultItem::getName, requireName(dto.getName()));
            changed = true;
        }
        if (dto.getTags() != null) {
            uw.set(VaultItem::getTags, blankToNull(dto.getTags()));
            changed = true;
        }
        if (dto.getNote() != null) {
            uw.set(VaultItem::getNote, blankToNull(dto.getNote()));
            changed = true;
        }
        if (dto.getVisibility() != null) {
            uw.set(VaultItem::getVisibility, normalizeVisibility(dto.getVisibility()));
            changed = true;
        }
        if (secretKind) {
            if (dto.getSecret() != null && !dto.getSecret().isEmpty()) {
                uw.set(VaultItem::getSecretEnc, parameterService.encrypt(dto.getSecret()));
                changed = true;
            }
        } else {
            if (dto.getCategory() != null) {
                uw.set(VaultItem::getCategory, normalizeCategory(dto.getCategory()));
                changed = true;
            }
            if (dto.getUsername() != null) {
                uw.set(VaultItem::getUsername, blankToNull(dto.getUsername()));
                changed = true;
            }
            if (dto.getUrl() != null) {
                uw.set(VaultItem::getUrl, blankToNull(dto.getUrl()));
                changed = true;
            }
            if (dto.getPassword() != null && !dto.getPassword().isEmpty()) {
                uw.set(VaultItem::getPasswordEnc, parameterService.encrypt(dto.getPassword()));
                changed = true;
            }
        }
        if (!changed) return;
        vaultItemMapper.update(null, uw);
    }

    public void delete(Long id, Long familyId, Long userId) {
        vaultItemMapper.deleteById(require(id, familyId, userId).getId());
    }

    /**
     * 揭示密码明文:先校验当前账号的登录密码(二次校验),仅此路径解密返回。
     * 调用方接口必须带 @OperationLog 留痕(成功与失败都记录,且不保存入参)。
     * 未设置密码返回空串(前端按空处理)。
     */
    public String revealPassword(Long id, Long familyId, Long userId, String accountPassword, String ip) {
        verifyLoginPassword(userId, id, accountPassword, ip);
        VaultItem item = require(id, familyId, userId);
        if (!hasPassword(item)) return "";
        return parameterService.decrypt(item.getPasswordEnc());
    }

    /**
     * 揭示保密文本明文:二次校验口径与揭示密码一致,仅此路径解密返回。
     * 调用方接口必须带 @OperationLog 留痕(成功与失败都记录,且不保存入参)。
     * 未保存内容或非 SECRET 条目返回空串。
     */
    public String revealSecret(Long id, Long familyId, Long userId, String accountPassword, String ip) {
        verifyLoginPassword(userId, id, accountPassword, ip);
        VaultItem item = require(id, familyId, userId);
        if (!hasSecret(item)) return "";
        return parameterService.decrypt(item.getSecretEnc());
    }

    /** 保险箱二次校验:当前账号登录密码(BCrypt) + 连续失败按账号/IP 限流 */
    private void verifyLoginPassword(Long userId, Long itemId, String accountPassword, String ip) {
        authGuardService.checkVaultUnlockBlocked(userId, ip);
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || user.getPassword() == null || accountPassword == null
                || !passwordEncoder.matches(accountPassword, user.getPassword())) {
            authGuardService.recordVaultUnlockFail(userId, ip);
            // 只记录人/条目/来源,绝不记录密码本身
            log.warn("保险箱二次校验失败: userId={}, itemId={}, ip={}", userId, itemId, ip);
            throw new BizException(ResultCode.PASSWORD_ERROR, "登录密码错误,请重新输入");
        }
        authGuardService.clearVaultUnlockFail(userId, ip);
    }

    /** 取条目并校验家庭归属与可见范围(非本人 PRIVATE 一律按不存在处理,不泄露存在性) */
    private VaultItem require(Long id, Long familyId, Long userId) {
        VaultItem item = vaultItemMapper.selectById(id);
        if (item == null || !item.getFamilyId().equals(familyId)) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (!userId.equals(item.getOwnerId()) && !DictConst.VIS_FAMILY.equals(item.getVisibility())) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        return item;
    }

    private boolean hasPassword(VaultItem item) {
        return item.getPasswordEnc() != null && !item.getPasswordEnc().isBlank();
    }

    private boolean hasSecret(VaultItem item) {
        return item.getSecretEnc() != null && !item.getSecretEnc().isBlank();
    }

    private String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "请填写条目名称");
        }
        return name.trim();
    }

    /** 分类白名单归一:未知值落 OTHER,避免脏值进库(枚举一律大写英文单词) */
    private String normalizeCategory(String category) {
        if (category == null) return "OTHER";
        String upper = category.trim().toUpperCase();
        return CATEGORIES.contains(upper) ? upper : "OTHER";
    }

    /** 仅支持 PRIVATE/FAMILY 两档(保险箱无公开口径) */
    private String normalizeVisibility(String visibility) {
        return DictConst.VIS_PRIVATE.equals(visibility) ? DictConst.VIS_PRIVATE : DictConst.VIS_FAMILY;
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
