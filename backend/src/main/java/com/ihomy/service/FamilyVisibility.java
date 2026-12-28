package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.Album;
import com.ihomy.entity.Photo;
import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.security.SecurityHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Personal display preferences apply after the usual permission checks, never to shared caches. */
@Service
@RequiredArgsConstructor
public class FamilyVisibility {
    private final SecurityHelper security;
    private final StorePrivacyMapper privacy;
    private final StoreCaseMapper cases;

    private Set<Long> hidden() {
        var user=security.current();
        if (user==null || user.getFamilyId()==null) return Collections.emptySet();
        return new HashSet<>(privacy.hidden(user.getUserId(),user.getFamilyId()));
    }

    public List<Map<String,Object>> tasks(List<Map<String,Object>> rows) {
        var ids=hidden();
        if (ids.isEmpty()) return rows;
        return rows.stream().filter(r -> !ids.contains(r.get("createdBy")) && !ids.contains(r.get("assigneeId"))).toList();
    }

    public List<Map<String,Object>> albums(List<Map<String,Object>> rows) {
        var ids=hidden();
        if (ids.isEmpty()) return rows;
        return rows.stream().filter(r -> !ids.contains(r.get("createdBy"))).map(r -> {
            // Automatic covers can belong to a different contributor.
            Map<String,Object> card=new HashMap<>(r);
            card.remove("cover");
            card.remove("coverPhotoUrl");
            return card;
        }).toList();
    }

    @SuppressWarnings("unchecked")
    public Map<String,Object> album(Map<String,Object> detail) {
        var ids=hidden();
        if (ids.isEmpty()) return detail;
        var album=(Album)detail.get("album");
        if (ids.contains(album.getCreatedBy())) throw new BizException(ResultCode.NOT_FOUND);
        // The unfiltered object can be reused by another viewer.
        var card = new Album();
        org.springframework.beans.BeanUtils.copyProperties(album, card, "coverPhotoUrl", "coverUrl");
        var out=new HashMap<>(detail);
        out.put("album", card);
        var photos=(List<Photo>)detail.get("photos");
        out.put("photos",photos.stream().filter(p -> !ids.contains(p.getAuthorId())).toList());
        var children=(List<Map<String,Object>>)detail.get("children");
        out.put("children",children.stream().filter(c -> !ids.contains(c.get("createdBy"))).map(c -> {
            var copy=new HashMap<>(c);
            copy.remove("cover");
            copy.remove("coverPhotoUrl");
            return copy;
        }).toList());
        return out;
    }

    public List<Map<String,Object>> plans(List<Map<String,Object>> rows) {
        var ids=hidden();
        if (ids.isEmpty()) return rows;
        return rows.stream().filter(r -> !ids.contains(r.get("createdBy"))).toList();
    }

    private Set<String> hiddenSources() {
        var ids=hidden();
        if (ids.isEmpty()) return Set.of();
        return cases.sources(security.current().getFamilyId()).stream().filter(r -> ids.contains(r.get("author")))
                .map(r -> r.get("kind")+":"+r.get("id")).collect(Collectors.toSet());
    }

    private static Predicate<Map<String,Object>> visible(Set<String> excluded, String fallbackKind) {
        if (excluded.isEmpty()) return row -> true;
        return row -> {
            String kind=String.valueOf(row.getOrDefault("kind",fallbackKind));
            if ("PLAN_TASK".equals(kind)) return !excluded.contains("PLAN:"+row.get("planId"));
            if ("TASK".equals(kind)) kind="REMINDER";
            if ("REMINDER".equals(kind) && row.get("planId") != null
                    && excluded.contains("PLAN:"+row.get("planId"))) return false;
            return !excluded.contains(kind+":"+row.get("id"));
        };
    }

    /** 今日卡的计划、提醒和纪念日没有 kind，按各自来源匹配，避免不同表的同号记录互相遮蔽。 */
    @SuppressWarnings("unchecked")
    public Map<String,Object> today(Map<String,Object> data) {
        var excluded=hiddenSources();
        if (excluded.isEmpty()) return data;
        var out=new LinkedHashMap<>(data);
        Map.of("plans","PLAN", "reminders","REMINDER", "events","ANNIVERSARY", "undated","PLAN")
                .forEach((key,kind) -> {
                    if (data.get(key) instanceof List<?> rows) {
                        out.put(key,((List<Map<String,Object>>)rows).stream().filter(visible(excluded,kind)).toList());
                    }
                });
        return out;
    }

    public List<Map<String,Object>> upcoming(List<Map<String,Object>> rows) {
        return rows.stream().filter(visible(hiddenSources(),"PLAN")).toList();
    }

    @SuppressWarnings("unchecked")
    public Map<String,Object> calendar(Map<String,Object> data) {
        var filter=visible(hiddenSources(),"PLAN");
        var out=new LinkedHashMap<>(data);
        for (String key : List.of("items","undated")) {
            if (data.get(key) instanceof List<?> rows)
                out.put(key,((List<Map<String,Object>>)rows).stream().filter(filter).toList());
        }
        if (data.get("days") instanceof Map<?,?> days) {
            var result=new LinkedHashMap<String,List<Map<String,Object>>>();
            days.forEach((date,rows) -> result.put(date.toString(),((List<Map<String,Object>>)rows).stream().filter(filter).toList()));
            out.put("days",result);
        }
        return out;
    }
}
