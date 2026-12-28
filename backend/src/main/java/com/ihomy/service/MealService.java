package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.MealDTO;
import com.ihomy.dto.MealDTO.*;
import com.ihomy.entity.Item;
import com.ihomy.entity.Recipe;
import com.ihomy.security.LoginUser;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.mapper.*;
import com.ihomy.service.access.ViewerScopeResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MealService {
    private final MealMapper mapper;
    private final RecipeMapper recipes;
    private final SysUserMapper users;
    private final ItemMapper items;
    private final ItemService inventory;
    private final ViewerScopeResolver viewer;
    private final ObjectMapper json;
    private final org.springframework.context.ApplicationEventPublisher events;
    public record Saved(long family, MealDTO meal) {}

    private static long family(LoginUser user) {
        if (user == null) throw new BizException(ResultCode.UNAUTHORIZED);
        if (user.getFamilyId() == null || !("OWNER".equals(user.getRole()) || "MEMBER".equals(user.getRole())
                || "CHILD".equals(user.getRole()))) throw new BizException(ResultCode.FORBIDDEN);
        return user.getFamilyId();
    }

    private static void check(boolean ok) {
        if (!ok) throw new BizException(ResultCode.BAD_REQUEST, "请检查日期、菜品、分工及计时设置");
    }

    private static BizException conflict() {
        return new BizException(ResultCode.CONFLICT, "这餐已经有新进度，请刷新后再试");
    }

    public record Choice(Long id, String name, String category, String flavor, String ingredients,
                         String equipment, String steps, String coverImage) {}

    public List<Choice> catalog(LoginUser user) {
        return recipes.selectList(new LambdaQueryWrapper<Recipe>().eq(Recipe::getFamilyId, family(user))
                .orderByDesc(Recipe::getCreatedAt)).stream().map(r -> new Choice(r.getId(), r.getName(),
                r.getCategory(), r.getFlavor(), r.getIngredients(), r.getEquipment(), r.getSteps(), r.getCoverImage())).toList();
    }

    public MealDTO read(LoginUser user, LocalDate day, String slot) {
        long familyId = family(user);
        check(day.getYear() >= 2000 && day.getYear() <= 2100 &&
                Set.of("BREAKFAST", "LUNCH", "DINNER", "SNACK").contains(slot));
        String raw = mapper.find(familyId, day, slot);
        if (raw != null) return json.readValue(raw, MealDTO.class);
        MealDTO fresh = new MealDTO();
        fresh.slot = slot;
        fresh.day = day;
        fresh.serving = switch (slot) {
            case "BREAKFAST" -> "07:30";
            case "LUNCH" -> "12:00";
            case "SNACK" -> "15:30";
            default -> "18:30";
        };
        return fresh;
    }

    public List<MealDTO> range(LoginUser user, LocalDate start, LocalDate end) {
        check(!end.isBefore(start) && ChronoUnit.DAYS.between(start, end) <= 30);
        return mapper.range(family(user), start, end).stream().map(raw -> {
            MealDTO meal = json.readValue(raw, MealDTO.class);
            // 周视图只用菜名、人数、分工与复盘，不传所有步骤。
            for (Dish dish : meal.dishes) {
                dish.recipe = new Snapshot(dish.recipe.name(), null, null, null, null);
                dish.timing.clear();
            }
            return meal;
        }).toList();
    }

    @Transactional
    public MealDTO advance(LoginUser user, Advance a) {
        if (family(user) != a.familyId()) throw new BizException(ResultCode.NOT_FOUND);
        MealDTO m = read(user, a.day(), a.slot());
        Dish d = m.dishes.stream().filter(row -> row.id == a.dishId()).findFirst()
                .orElseThrow(() -> new BizException(ResultCode.NOT_FOUND));
        if (m.revision != a.revision() || d.done || "DONE".equals(m.status) || d.step != a.expectedStep()) throw conflict();
        if (a.prepared() != null) d.prepared = new ArrayList<>(new LinkedHashSet<>(a.prepared()));
        m.activeDish = d.id;
        m.status = "COOKING";
        d.done = a.step() == -1;
        if (!d.done) d.step = a.step();
        // 原生一次只能编辑一个步骤计时。其他步骤和自定义提醒继续保留。
        String selectedTimer = "step-" + d.id + "-" + a.owner();
        Alarm existing = m.alarms.stream().filter(t -> t.dishId() == d.id && t.id().startsWith("step-"))
                .findFirst().orElse(null);
        if (d.done) m.alarms.removeIf(t -> t.dishId() == d.id);
        else if (existing != null && a.owner() < 0) m.alarms.remove(existing);
        if (!d.done && a.owner() >= 0) {
            check(d.recipe.steps() != null && a.owner() < json.readTree(d.recipe.steps()).size());
            if (m.primaryDevice.isBlank()) m.primaryDevice = a.device();
            Alarm next = new Alarm(selectedTimer,d.id,a.owner(),"第" + (a.owner()+1) + "步",a.end(),a.left(),0,0);
            int index = -1;
            for (int i=0; i<m.alarms.size(); i++) if (selectedTimer.equals(m.alarms.get(i).id())) index = i;
            if (index >= 0) m.alarms.set(index,next);
            else { check(m.alarms.size() < 40); m.alarms.add(0,next); }
        }
        return change(user, new Command(a.familyId(), m, "SAVE", null, null, a.device(), false));
    }

    @Transactional
    public MealDTO change(LoginUser user, Command cmd) {
        long familyId = family(user);
        if (familyId != cmd.familyId()) throw new BizException(ResultCode.NOT_FOUND);
        if ("CHILD".equals(user.getRole()) && !"VOTE".equals(cmd.action())) throw new BizException(ResultCode.FORBIDDEN);
        MealDTO input = cmd.meal();
        MealDTO old = read(user, input.day, input.slot);
        if (input.revision != old.revision) throw conflict();
        if ("DONE".equals(old.status) && "VOTE".equals(cmd.action())) throw conflict();
        MealDTO result = old;
        switch (cmd.action()) {
            case "SAVE" -> {
                check(!"DONE".equals(old.status) || "DONE".equals(input.status));
                boolean switched = !Objects.equals(old.primaryDevice, input.primaryDevice);
                if (switched && !input.primaryDevice.isBlank() && !input.primaryDevice.equals(cmd.source())) throw conflict();
                boolean running = old.alarms.stream().anyMatch(a -> a.end() > System.currentTimeMillis() ||
                        a.end() > 0 && a.end() + a.interval() * 1000L * a.repeats() > System.currentTimeMillis());
                if (running && switched && !old.primaryDevice.isBlank() && !old.primaryDevice.equals(cmd.source())
                        && !cmd.takeover()) throw conflict();
                input.primaryAccount = input.primaryDevice.isBlank() ? null :
                        (switched || old.primaryAccount == null ? user.getUserId() : old.primaryAccount);
                input.votes = old.votes;
                input.used = old.used;
                snapshot(input, old, familyId);
                long now = System.currentTimeMillis();
                input.started = old.started > 0 ? old.started : ("PLAN".equals(input.status) ? 0 : now);
                input.finished = old.finished > 0 ? old.finished : ("DONE".equals(input.status) ? now : 0);
                if ("DONE".equals(input.status)) {
                    input.alarms.clear();
                    input.dishes.forEach(d -> d.done = true);
                }
                if (input.activeDish == null || input.dishes.stream().noneMatch(d -> !d.done && input.activeDish.equals(d.id)))
                    input.activeDish = input.dishes.stream().filter(d -> !d.done).map(d -> d.id).findFirst().orElse(null);
                result = input;
            }
            case "VOTE" -> {
                String voter = user.getUserId().toString();
                if (cmd.vote() == null) old.votes.remove(voter);
                else {
                    Recipe r = recipes.selectById(cmd.vote());
                    if (r == null || !Objects.equals(r.getFamilyId(), familyId)) throw new BizException(ResultCode.NOT_FOUND);
                    old.votes.put(voter, cmd.vote());
                }
            }
            case "USE" -> {
                check("DONE".equals(old.status) && old.used.isEmpty() && cmd.stock() != null && !cmd.stock().isEmpty());
                old.used = cmd.stock().stream().sorted(Comparator.comparingLong(Stock::id)).toList();
                check(old.used.stream().map(Stock::id).distinct().count() == old.used.size());
            }
            case "UNDO" -> check(!old.used.isEmpty());
            default -> throw new BizException(ResultCode.BAD_REQUEST);
        }
        List<Stock> undo = old.used;
        if ("UNDO".equals(cmd.action())) result.used = List.of();
        long revision = old.revision;
        result.revision = revision + 1;
        String raw = json.writeValueAsString(result);
        check(raw.getBytes(StandardCharsets.UTF_8).length <= 512 * 1024);
        try {
            int rows = revision == 0 ? mapper.insert(familyId, result.day, result.slot, result.status, raw, user.getUserId())
                    : mapper.replace(familyId, result.day, result.slot, revision, result.status, raw, user.getUserId());
            if (rows != 1) throw conflict();
        } catch (DuplicateKeyException e) {
            throw conflict();
        }
        // 先获得整餐版本，再按固定顺序改库存。任一行失败，整次更新一起回滚。
        if ("USE".equals(cmd.action())) {
            var scope = viewer.resolve();
            for (Stock s : result.used) {
                Item item = items.selectById(s.id());
                if (item == null || !Objects.equals(item.getFamilyId(), familyId) ||
                        !"INGREDIENT".equals(item.getType()) || !"FAMILY".equals(item.getVisibility()))
                    throw new BizException(ResultCode.NOT_FOUND);
                inventory.takeItem(s.id(), s.amount(), scope);
            }
        } else if ("UNDO".equals(cmd.action())) {
            for (Stock s : undo) if (mapper.restore(familyId, s.id(), s.amount()) != 1) throw conflict();
        }
        events.publishEvent(new Saved(familyId,result));
        return result;
    }

    private void snapshot(MealDTO plan, MealDTO old, long familyId) {
        check("PLAN".equals(plan.status) || !plan.dishes.isEmpty());
        Map<Long, Snapshot> frozen = new HashMap<>();
        for (Dish dish : old.dishes) frozen.put(dish.id, dish.recipe);
        Set<Long> selected = new LinkedHashSet<>();
        for (Dish dish : plan.dishes) check(selected.add(dish.id));
        List<Long> missing = selected.stream().filter(id -> !frozen.containsKey(id)).toList();
        if (!missing.isEmpty()) for (Recipe r : recipes.selectBatchIds(missing)) {
            if (Objects.equals(r.getFamilyId(), familyId))
                frozen.put(r.getId(), new Snapshot(r.getName(), r.getIngredients(), r.getEquipment(), r.getSteps(), r.getCoverImage()));
        }
        Set<Long> adults = new HashSet<>();
        if (plan.dishes.stream().anyMatch(d -> d.assignee != null) || plan.shopping.stream().anyMatch(p -> p.assignee() != null)) {
            for (var member : users.selectMembersByFamily(familyId)) {
                if ("MEMBER".equals(member.get("roleCode")) || "OWNER".equals(member.get("roleCode")))
                    adults.add(((Number) member.get("id")).longValue());
            }
        }
        for (Dish dish : plan.dishes) {
            dish.recipe = frozen.get(dish.id);
            if (dish.recipe == null) throw new BizException(ResultCode.NOT_FOUND);
            check(dish.assignee == null || adults.contains(dish.assignee));
            String steps = dish.recipe.steps();
            int size = steps == null || steps.isBlank() ? 0 : json.readTree(steps).size();
            check(dish.step < Math.max(1, size));
        }
        for (Purchase p : plan.shopping) check(p.assignee() == null || adults.contains(p.assignee()));
        Set<String> unique = new HashSet<>();
        for (Alarm alarm : plan.alarms) {
            check(selected.contains(alarm.dishId()) && unique.add(alarm.id()) &&
                    alarm.end() <= System.currentTimeMillis() + 86700000L &&
                    (alarm.end() == 0 || alarm.left() == 0) && (alarm.repeats() == 0 || alarm.interval() > 0));
        }
    }
}
