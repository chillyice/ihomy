package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.TouchDTO.*;
import com.ihomy.entity.TouchTag;
import com.ihomy.mapper.TouchTagMapper;
import com.ihomy.security.LoginUser;
import com.ihomy.service.access.ViewerScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.security.SecureRandom;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TouchService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final TouchTagMapper tags;
    private final TouchCatalog catalog;
    private final ObjectMapper json;

    static String randomCode() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static ViewerScope viewer(LoginUser user, boolean manage) {
        if (user == null || user.getUserId() == null) throw new BizException(ResultCode.UNAUTHORIZED);
        boolean owner = "OWNER".equals(user.getRole());
        if (user.getFamilyId() == null || !(owner || "MEMBER".equals(user.getRole())
                || !manage && "CHILD".equals(user.getRole()))) throw new BizException(ResultCode.FORBIDDEN);
        return ViewerScope.of(user.getUserId(), user.getFamilyId(), owner);
    }

    static void sameFamily(ViewerScope v, long family) {
        if (!Objects.equals(v.familyId(), family)) throw new BizException(ResultCode.NOT_FOUND);
    }

    private static void changed(boolean success) {
        if (!success) throw new BizException(ResultCode.CONFLICT, "标签已更新，请刷新后再试");
    }

    public Page<Summary> mine(LoginUser user, String query, Long before) {
        ViewerScope v = viewer(user, true);
        if (before != null && before < 1 || query.length() > 64) throw new BizException(ResultCode.BAD_REQUEST);
        List<TouchTag> rows = tags.mine(v.familyId(), v.userId(), before, query.strip());
        return new Page<>(rows.stream().limit(32).map(t -> new Summary(t.getCode(), t.getRevision(), t.getTitle(),
                t.getTheme(), t.getGlyph(), t.isEnabled(), t.getTargetCount(), t.getOpens(),
                json.readValue(t.getRecent(), long[].class))).toList(), rows.size() > 32 ? rows.get(31).getId() : null);
    }

    public Page<Choice> choices(LoginUser user, Kind kind, String query, Long before) {
        return catalog.search(viewer(user, true), kind, query, before);
    }

    public Choice choice(LoginUser user, Kind kind, String id) {
        if (!kind.resource || id == null) throw new BizException(ResultCode.BAD_REQUEST);
        return catalog.entries(viewer(user, true), List.of(new Ref(kind, id, "OPEN")), false).getFirst().content();
    }

    private TouchTag find(ViewerScope v, String code, boolean own) {
        TouchTag row = tags.find(v.familyId(), code);
        if (row == null || !Objects.equals(v.familyId(), row.getFamilyId()) ||
                (own ? !Objects.equals(v.userId(), row.getCreatedBy()) : !row.isEnabled()))
            throw new BizException(ResultCode.NOT_FOUND);
        return row;
    }

    private List<Ref> refs(TouchTag tag) {
        return Arrays.asList(json.readValue(tag.getPayload(), Ref[].class));
    }

    private Card card(TouchTag tag, List<Entry> targets) {
        return new Card(tag.getCode(), tag.getRevision(), tag.getTitle(), tag.getNote(), tag.getTheme(),
                tag.getGlyph(), tag.getCoverIndex(), tag.isEnabled(), targets);
    }

    public Card manage(LoginUser user, String code) {
        ViewerScope v = viewer(user, true);
        TouchTag row = find(v, code, true);
        return card(row, catalog.entries(v, refs(row), true));
    }

    public Card open(LoginUser user, Scan scan, boolean visit) {
        ViewerScope v = viewer(user, false);
        TouchTag row = find(v, scan.code(), false);
        if (scan.revision() != null) changed(row.getRevision() == scan.revision());
        List<Ref> refs = refs(row);
        if (refs.isEmpty()) throw new BizException(ResultCode.NOT_FOUND);
        Card card = card(row, catalog.entries(v, refs, false));
        // 动作执行前复核版本，旧标签不能计入新绑定。
        if (visit) changed(tags.visit(v.familyId(), row.getCode(), row.getRevision()) == 1);
        return card;
    }

    @Transactional
    public Card save(LoginUser user, Draft draft) {
        ViewerScope v = viewer(user, true);
        sameFamily(v, draft.familyId());
        boolean create = draft.code() == null;
        if (create != (draft.revision() == 0) || draft.coverIndex() >= draft.targets().size() ||
                draft.note().isBlank() && draft.targets().stream().anyMatch(x -> x.kind() == Kind.MESSAGE))
            throw new BizException(ResultCode.BAD_REQUEST);
        TouchTag row = create ? new TouchTag() : find(v, draft.code(), true);
        changed(row.getRevision() == draft.revision());
        List<Entry> targets = catalog.entries(v, draft.targets(), false);
        row.setTitle(draft.title().strip());
        row.setNote(draft.note().strip());
        row.setTheme(draft.theme());
        row.setGlyph(draft.glyph().strip());
        row.setCoverIndex(draft.coverIndex());
        row.setPayload(json.writeValueAsString(draft.targets()));
        row.setEnabled(draft.enabled());
        if (create) {
            row.setCode(randomCode());
            row.setCreatedBy(v.userId());
            row.setFamilyId(v.familyId());
            changed(tags.create(row) == 1);
        } else {
            changed(tags.replace(row) == 1);
        }
        row.setRevision(draft.revision() + 1);
        return card(row, targets);
    }

    @Transactional
    public void change(LoginUser user, Command cmd) {
        ViewerScope v = viewer(user, true);
        sameFamily(v, cmd.familyId());
        TouchTag row = find(v, cmd.code(), true);
        changed(row.getRevision() == cmd.revision());
        row.setEnabled(cmd.change() == Change.ENABLE);
        switch (cmd.change()) {
            case ENABLE -> {
                List<Ref> refs = refs(row);
                if (refs.isEmpty()) throw new BizException(ResultCode.BAD_REQUEST);
                catalog.entries(v, refs, false);
            }
            case UNBIND, DELETE -> {
                row.setNote("");
                row.setPayload("[]");
                row.setCoverIndex(-1);
                if (cmd.change() == Change.DELETE) row.setDeleted(1);
            }
            case DISABLE -> { }
        }
        changed(tags.replace(row) == 1);
    }
}
