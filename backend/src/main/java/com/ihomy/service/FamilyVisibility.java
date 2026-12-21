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
        album.setCoverPhotoUrl(null);
        album.setCoverUrl(null);
        var out=new HashMap<>(detail);
        var photos=(List<Photo>)detail.get("photos");
        out.put("photos",photos.stream().filter(p -> !ids.contains(p.getAuthorId())).toList());
        var children=(List<Map<String,Object>>)detail.get("children");
        out.put("children",children.stream().filter(c -> !ids.contains(c.get("createdBy"))).map(c -> {
            var copy=new HashMap<>(c);
            copy.remove("cover");
            return copy;
        }).toList());
        return out;
    }

    private Predicate<Map<String,Object>> visible() {
        var ids=hidden();
        if (ids.isEmpty()) return row -> true;
        var excluded=cases.sources(security.current().getFamilyId()).stream().filter(r -> ids.contains(r.get("author")))
                .map(r -> r.get("kind")+":"+r.get("id")).collect(Collectors.toSet());
        return row -> {
            String kind=String.valueOf(row.getOrDefault("kind","PLAN"));
            if ("PLAN_TASK".equals(kind)) return !excluded.contains("PLAN:"+row.get("planId"));
            if ("TASK".equals(kind)) kind="REMINDER";
            return !excluded.contains(kind+":"+row.get("id"));
        };
    }

    public List<Map<String,Object>> upcoming(List<Map<String,Object>> rows) {
        return rows.stream().filter(visible()).toList();
    }

    @SuppressWarnings("unchecked")
    public Map<String,Object> calendar(Map<String,Object> data) {
        var filter=visible();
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
