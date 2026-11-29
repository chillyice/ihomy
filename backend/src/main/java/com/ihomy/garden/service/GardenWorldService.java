package com.ihomy.garden.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.common.UserNames;
import com.ihomy.entity.SysUser;
import com.ihomy.entity.SysUserRole;
import com.ihomy.garden.GardenConst;
import com.ihomy.garden.core.Ulid;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.content.VenueDef;
import com.ihomy.garden.entity.GardenMember;
import com.ihomy.garden.entity.GardenWorld;
import com.ihomy.garden.mapper.GardenMemberMapper;
import com.ihomy.garden.mapper.GardenPlotMapper;
import com.ihomy.garden.mapper.GardenWalletMapper;
import com.ihomy.garden.mapper.GardenWorldMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 世界引导(架构分册 §25.4/§30.3):首次触达花园时幂等建号——
 * 世界(id=family_id 恒等映射)→ 成员档案(player_uid ↔ sys_user_id 单向绑定)→
 * 已解锁场域的地块行(个人 3 盆/人 + 共享按阶段)→ 零元钱包。
 *
 * <p><b>读路径不写(第一批,死锁根治)</b>:引导原来是「每次请求都在写」——
 * 全景/便签这些纯读接口也会 {@code INSERT IGNORE} 全家成员与地块,两名成员同时动作时
 * 两个事务按各自查询顺序给同一批行加间隙锁,收完果实再读全景就可能成环。
 * 现在:
 * <ol>
 *   <li>快路径:一次聚合计数({@link GardenWorldMapper#bootstrapState})判断「成员/钱包/地块行齐不齐」,
 *       齐全就<b>纯读返回</b>,加零把锁;</li>
 *   <li>慢路径(缺行 / 新成员 / 新阶段):先 {@code SELECT ... FOR UPDATE} 锁世界行,
 *       全家引导串行化,再按<b>固定顺序</b>(roles 按 user_id、场域按 code、槽位按 slot_no)补行——
 *       所有引导事务拿锁顺序一致,不成环。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenWorldService {

    private final GardenWorldMapper worldMapper;
    private final GardenMemberMapper memberMapper;
    private final GardenPlotMapper plotMapper;
    private final GardenWalletMapper walletMapper;
    private final GardenContent content;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysUserMapper sysUserMapper;
    private final GardenGrowthService growth;

    /** 幂等引导:返回最新世界行(行齐时纯读,不产生任何写锁) */
    @Transactional
    public GardenWorld ensureWorld(Long familyId) {
        GardenWorld world = worldMapper.selectById(familyId);
        if (world == null) {
            return bootstrap(familyId);
        }
        List<SysUserRole> roles = rolesOf(familyId);
        if (roles.isEmpty()) {
            return world;
        }
        int stage = stageOf(world);
        if (upToDate(familyId, roles.size(), stage)) {
            return world;
        }
        return bootstrap(familyId);
    }

    /** 成员/地块/钱包是否已齐:一次聚合计数搞定(缺行才进写路径) */
    private boolean upToDate(Long familyId, int roleCount, int stage) {
        Map<String, Object> st = worldMapper.bootstrapState(familyId);
        long members = num(st.get("memberCnt"));
        long wallets = num(st.get("walletCnt"));
        long sharedPlots = num(st.get("sharedPlotCnt"));
        long personalPlots = num(st.get("personalPlotCnt"));
        return members >= roleCount
                && wallets >= members
                && sharedPlots >= sharedSlotCount(stage)
                && personalPlots >= members * personalSlotCount(stage);
    }

    /**
     * 慢路径:建世界(排他锁当互斥)→ 补成员/地块/钱包。
     *
     * <p>顺序与写法都有讲究:
     * <ul>
     *   <li>不能先 {@code SELECT ... FOR UPDATE} 再 INSERT——行还不存在,FOR UPDATE 只拿间隙锁,
     *       多个事务各持同一间隙的间隙锁再求插入意向锁即成环;</li>
     *   <li>也不能「INSERT + catch DuplicateKey + FOR UPDATE」——撞唯一键的失败插入会让事务对
     *       该行持 S 锁到提交,随后 FOR UPDATE 要 S→X 升级,两个并发引导者互相等升级即成环
     *       (本轮 8 并发首次入场实测复现);</li>
     *   <li>所以用 {@link GardenWorldMapper#insertOrTouch}:撞主键就 no-op 更新,一开始就是 X 锁,
     *       后来者阻塞到赢家提交即可,随后 {@code lockById} 当前读不需要升级。</li>
     * </ul>
     * 世界行落库后,DML 补行全部排在这把记录锁后面,同一家庭的引导天然串行。
     */
    private GardenWorld bootstrap(Long familyId) {
        GardenWorld world = worldMapper.selectById(familyId);
        if (world == null) {
            GardenWorld created = new GardenWorld();
            created.setId(familyId);
            created.setWorldId(Ulid.next());
            created.setKind("FAMILY");
            created.setOrigin("IHOMY");
            created.setAuthority("SERVER");
            created.setExternalRef("ihomy:family:" + familyId);
            created.setHostEpoch(0);
            created.setContentVersion(content.contentVersion());
            created.setSettings("{\"cycle_start_at\":\"" + LocalDate.now() + "\"}");
            if (worldMapper.insertOrTouch(created) > 0) {
                log.info("[garden] world touched familyId={} worldId={}", familyId, created.getWorldId());
            }
        }
        // 当前读:本事务已持 X 锁(或世界行早已提交),这里不需要 S→X 升级
        world = worldMapper.lockById(familyId);
        if (world == null) {
            throw new BizException(ResultCode.CONFLICT, "花园正在开垦,稍后再试");
        }
        ensureMembersAndPlots(familyId, stageOf(world));
        return world;
    }

    /** 成员 / 地块 / 钱包补齐:任一成员缺行都补(新成员加入即获得该阶段个人地块) */
    private void ensureMembersAndPlots(Long familyId, int stage) {
        List<SysUserRole> roles = rolesOf(familyId);
        if (roles.isEmpty()) {
            return;
        }
        List<GardenMember> existing = memberMapper.selectList(new LambdaQueryWrapper<GardenMember>()
                .eq(GardenMember::getFamilyId, familyId));
        Map<Long, String> bound = new HashMap<>();
        for (GardenMember m : existing) {
            if (m.getSysUserId() != null) {
                bound.put(m.getSysUserId(), m.getPlayerUid());
            }
        }
        for (SysUserRole role : roles) {
            GardenMember member = ensureMember(familyId, role.getUserId(), bound.get(role.getUserId()));
            ensurePersonalPlots(familyId, member.getPlayerUid(), stage);
            walletMapper.insertIgnore(familyId, member.getPlayerUid());
        }
        ensureSharedPlots(familyId, stage);
    }

    /** 家庭成员(按 user_id 升序:所有引导事务拿锁顺序一致,不成环) */
    private List<SysUserRole> rolesOf(Long familyId) {
        List<SysUserRole> roles = sysUserRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getFamilyId, familyId));
        roles.sort(Comparator.comparing(SysUserRole::getUserId));
        return roles;
    }

    /**
     * 成员档案(慢路径,全程当前读)。
     *
     * <p>读法必须是 {@code FOR UPDATE} 当前读:事务在拿世界行锁之前已读过表,快照定了;
     * 并发引导的赢家提交的成员行不在快照里,普通读看不见,于是每个败者都会再建一份档案
     * (超阶段后 personal plots × 成员数 也随之翻倍)。
     */
    private GardenMember ensureMember(Long familyId, Long sysUserId, String knownUid) {
        GardenMember member = memberMapper.lockBySysUser(familyId, sysUserId);
        if (member != null) {
            return member;
        }
        if (knownUid != null) {
            GardenMember byUid = memberMapper.lockByPlayerUid(familyId, knownUid);
            if (byUid != null) {
                return byUid;
            }
        }
        memberMapper.insertIgnore(familyId, Ulid.next(), sysUserId);
        GardenMember created = memberMapper.lockBySysUser(familyId, sysUserId);
        if (created == null) {
            throw new BizException(ResultCode.CONFLICT, "成员档案正在建档,稍后再试");
        }
        return created;
    }

    /** 个人地块:每个成员各一套已解锁个人场域的格子(最小闭环阶段 = 窗台 0-2 号盆) */
    private void ensurePersonalPlots(Long familyId, String playerUid, int stage) {
        for (VenueDef venue : content.venues()) {
            if (!GardenConst.isPersonalVenue(venue.code())) {
                continue;
            }
            venue.slots().stream()
                    .filter(s -> s.unlockStage() <= stage)
                    .forEach(s -> plotMapper.insertIgnore(familyId, playerUid, venue.code(), s.slotNo(),
                            venue.soilType(), playerUid));
        }
    }

    /** 共享地块:全家庭一份(owner_uid='') */
    private void ensureSharedPlots(Long familyId, int stage) {
        for (VenueDef venue : content.venues()) {
            if (!GardenConst.isSharedVenue(venue.code())) {
                continue;
            }
            venue.slots().stream()
                    .filter(s -> s.unlockStage() <= stage)
                    .forEach(s -> plotMapper.insertIgnore(familyId, GardenConst.OWNER_SHARED, venue.code(),
                            s.slotNo(), venue.soilType(), GardenConst.OWNER_SHARED));
        }
    }

    /** 每人已解锁的个人地块数(按阶段) */
    private int personalSlotCount(int stage) {
        int n = 0;
        for (VenueDef venue : content.venues()) {
            if (GardenConst.isPersonalVenue(venue.code())) {
                n += (int) venue.slots().stream().filter(s -> s.unlockStage() <= stage).count();
            }
        }
        return n;
    }

    /** 全家共享的已解锁地块数(按阶段) */
    private int sharedSlotCount(int stage) {
        int n = 0;
        for (VenueDef venue : content.venues()) {
            if (GardenConst.isSharedVenue(venue.code())) {
                n += (int) venue.slots().stream().filter(s -> s.unlockStage() <= stage).count();
            }
        }
        return n;
    }

    /**
     * 世界阶段:settings JSON 的 stage 夹具优先(隔离测试夹具,正式世界不写),
     * 否则 = 1 + STAGE_ADVANCE 次数、受节气日历上限约束(推导在 GardenGrowthService,详细设计 §2.1)。
     */
    public int stageOf(GardenWorld world) {
        return growth.stageOf(world == null ? null : world.getId(), world == null ? null : world.getSettings());
    }

    /** 解析当前登录成员在世界内的身份(player_uid);未加入家庭一律 403 */
    public GardenMember requireMember(Long familyId, Long userId) {
        GardenMember member = memberMapper.selectOne(new LambdaQueryWrapper<GardenMember>()
                .eq(GardenMember::getFamilyId, familyId)
                .eq(GardenMember::getSysUserId, userId));
        if (member == null) {
            // 可能是刚加入家庭的成员:补一次引导再取
            ensureWorld(familyId);
            member = memberMapper.selectOne(new LambdaQueryWrapper<GardenMember>()
                    .eq(GardenMember::getFamilyId, familyId)
                    .eq(GardenMember::getSysUserId, userId));
        }
        if (member == null) {
            throw new BizException(ResultCode.FORBIDDEN, "先加入家庭,才能走进花园");
        }
        return member;
    }

    /** playerUid → 成员昵称(写接口 403 文案「这是 {昵称} 的房间」用) */
    public Map<String, String> nicknames(Long familyId) {
        List<GardenMember> members = memberMapper.selectList(new LambdaQueryWrapper<GardenMember>()
                .eq(GardenMember::getFamilyId, familyId));
        Map<String, String> out = new HashMap<>();
        List<Long> sysUserIds = members.stream().map(GardenMember::getSysUserId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, SysUser> users = sysUserIds.isEmpty() ? Map.of()
                : sysUserMapper.selectBatchIds(sysUserIds).stream()
                .collect(java.util.stream.Collectors.toMap(SysUser::getId, u -> u));
        for (GardenMember m : members) {
            SysUser u = m.getSysUserId() == null ? null : users.get(m.getSysUserId());
            out.put(m.getPlayerUid(), UserNames.of(u));
        }
        return out;
    }

    private static long num(Object v) {
        return v instanceof Number n ? n.longValue() : 0L;
    }
}
