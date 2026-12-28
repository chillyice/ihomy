package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Only the locator and a fixed reason are stored. No message text, attachments or call payload. */
record MessageReport(String reason, String channel, long message, long actor, long family) {
    static final Set<String> REASONS = Set.of("ABUSE", "SPAM", "PRIVACY", "HARM");

    static MessageReport parse(String input) {
        String[] parts = input == null ? new String[0] : input.split(":", -1);
        if (parts.length == 5 && REASONS.contains(parts[0]) && Set.of("DM", "ROOM").contains(parts[1])) {
            try {
                long id = Long.parseLong(parts[2]);
                long user = Long.parseLong(parts[3]);
                long family = Long.parseLong(parts[4]);
                if (id > 0 && user > 0 && family > 0)
                    return new MessageReport(parts[0], parts[1], id, user, family);
            } catch (NumberFormatException ignored) {
                // Invalid or out of range. Never echo user input.
            }
        }
        throw new BizException(ResultCode.BAD_REQUEST);
    }

    String locator() {
        return reason + ":" + channel + ":" + message;
    }

    static Map<String,Object> reviewRow(Map<String,Object> row, long operator) {
        if (!"REPORT".equals(row.get("kind")) || !(row.get("note") instanceof String note)) return row;
        String[] parts = note.split(":", -1);
        if (parts.length != 3 || !REASONS.contains(parts[0]) || !(Set.of("DM","ROOM").contains(parts[1]) || ContentReportService.TYPES.contains(parts[1]))
                || !parts[2].matches("[1-9][0-9]{0,18}")) return row;
        Map<String,Object> result = new LinkedHashMap<>(row);
        result.put("note", parts[0]);
        if (operator > 0 && row.get("actor") instanceof Number actor && row.get("subject") instanceof Number subject
                && operator != actor.longValue() && operator != subject.longValue()) {
            if (ContentReportService.TYPES.contains(parts[1])) {
                result.put("contentType", parts[1]);
                result.put("contentRef", parts[2]);
            } else {
                result.put("messageChannel", parts[1]);
                result.put("messageRef", parts[2]);
            }
        } else if (!(row.get("actor") instanceof Number author) || operator != author.longValue()) {
            // Preserve the queue cursor without identifying the reporter to the reported operator.
            result.remove("actor");
            result.remove("applicant");
            result.remove("household");
            result.remove("family");
        }
        return result;
    }
}
