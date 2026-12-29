package com.ihomy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;
import java.util.Set;

/** 只接受业务引用。标签、二维码和投送不承载任意 URL 或脚本。 */
public final class TouchDTO {
    private TouchDTO() {}
    public static final String CODE = "[A-Za-z0-9_-]{22}";

    public enum Kind {
        RECIPE(true, "COOK", "LESSON", "ADD"),
        VIDEO(true, "PLAY"), MEDIA(true, "PLAY"), ALBUM(true), BOOK(true, "READ"),
        ITEM(true), BOX(true), ANNIVERSARY(true), DIARY(true),
        MESSAGE(false), TODAY_MEALS(false), TODAY_TASKS(false), CINEMA(false), KITCHEN(false);

        public final boolean resource;
        private final Set<String> actions;
        Kind(boolean resource, String... extra) {
            this.resource = resource;
            this.actions = Set.of(extra);
        }
        public boolean allows(String action) {
            return "OPEN".equals(action) || action != null && actions.contains(action);
        }
    }

    public record Ref(@NotNull Kind kind, @Size(max=32) String id, @NotBlank @Size(max=12) String action) {}
    public record Draft(@Positive long familyId, @Pattern(regexp=CODE) String code, @PositiveOrZero long revision,
                        @NotBlank @Size(max=64) String title, @NotNull @Size(max=480) String note,
                        @Min(0) @Max(5) int theme, @NotNull @Size(max=16) String glyph,
                        @Min(-1) @Max(11) int coverIndex, boolean enabled,
                        @NotEmpty @Size(max=12) List<@NotNull @Valid Ref> targets) {}
    public enum Change { ENABLE, DISABLE, UNBIND, DELETE }
    public record Command(@Positive long familyId, @NotNull @Pattern(regexp=CODE) String code,
                          @Positive long revision, @NotNull Change change) {}
    public record Scan(@NotNull @Pattern(regexp=CODE) String code, @Positive Long revision) {}
    public record Key(@NotNull @Pattern(regexp=CODE) String code) {}
    public record Choice(Kind kind, String id, String title, String cover, Long authorId, String detail) {
        public Choice(Kind kind, long id, String title, String cover, Long authorId, String detail) {
            this(kind, Long.toString(id), title, cover, authorId, detail);
        }
    }
    public record Entry(Ref ref, Choice content) {}
    public record Card(String code, long revision, String title, String note, int theme, String glyph,
                       int coverIndex, boolean enabled, List<Entry> targets) {}
    public record Summary(String code, long revision, String title, int theme, String glyph,
                          boolean enabled, int count, long opens, long[] recent) {}
    public record Page<T>(List<T> rows, Long before) {}

    public record Start(@Positive long familyId, @NotBlank @Size(max=32) String name) {}
    public record Station(String id, String name) {}
    public record Channel(String id, String secret) {}
    public record Poll(@Positive long familyId, @NotNull @Pattern(regexp=CODE) String id,
                       @NotNull @Pattern(regexp=CODE) String secret) {}
    public record Send(@Positive long familyId, @NotNull @Pattern(regexp=CODE) String code,
                       @Positive long revision, @NotNull @Pattern(regexp=CODE) String id) {}
}
