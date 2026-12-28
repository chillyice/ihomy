package com.ihomy.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** 一个家庭日期和餐次组成稳定标识。快照、投票和扣减流水只由服务端回填。 */
public class MealDTO {
    @NotNull public LocalDate day;
    @NotNull @Pattern(regexp="BREAKFAST|LUNCH|DINNER|SNACK") public String slot;
    @PositiveOrZero public long revision;
    @NotNull @Pattern(regexp="PLAN|COOKING|PAUSED|DONE") public String status = "PLAN";
    @NotNull @Pattern(regexp="(?:[01][0-9]|2[0-3]):[0-5][0-9]") public String serving = "18:30";
    @Min(1) @Max(50) public int people = 4;
    @Min(1) @Max(8) public int cooks = 1;
    @Min(1) @Max(8) public int burners = 2;
    @Size(max=200) public String devices = "";
    @Size(max=500) public String note = "";
    @Positive public Long activeDish;
    public Long primaryAccount;
    @NotNull @Size(max=100) public String primaryDevice = "";
    @PositiveOrZero public long started;
    @PositiveOrZero public long finished;
    @NotNull @Size(max=12) public List<@NotNull @Valid Dish> dishes = new ArrayList<>();
    @NotNull @Size(max=500) public List<@NotBlank @Size(max=160) String> checked = new ArrayList<>();
    @NotNull @Size(max=300) public List<@NotNull @Valid Purchase> shopping = new ArrayList<>();
    @NotNull @Size(max=40) public List<@NotNull @Valid Alarm> alarms = new ArrayList<>();
    public Map<String,Long> votes = new LinkedHashMap<>();
    public List<Stock> used = new ArrayList<>();

    public static class Dish {
        @Positive public long id;
        @Min(1) @Max(50) public int portions = 4;
        @PositiveOrZero @Max(9999) public int step;
        public boolean done;
        public Long assignee;
        @Size(max=300) public String note = "";
        @NotNull @Size(max=200) public Map<@Pattern(regexp="[0-9]{1,4}") String,@Valid @NotNull Timing> timing = new HashMap<>();
        @NotNull @Size(max=200) public List<@NotNull @Min(0) @Max(9999) Integer> prepared = new ArrayList<>();
        public Snapshot recipe;
    }
    public record Advance(@Positive long familyId, @NotNull LocalDate day, @NotNull String slot,
                          @Positive long dishId, @Min(0) @Max(9999) int expectedStep,
                          @Min(-1) @Max(9999) int step, @Min(-1) @Max(9999) int owner,
                          @PositiveOrZero long end, @Min(0) @Max(86400) int left,
                          @NotBlank @Size(max=100) String device, @Positive long revision,
                          @Size(max=200) List<@NotNull @Min(0) @Max(9999) Integer> prepared) {}
    public record Timing(@Min(1) @Max(86400) int seconds, boolean passive, @NotNull @Size(max=40) String device) {}
    public record Snapshot(String name, String ingredients, String equipment, String steps, String coverImage) {}
    public record Purchase(@NotBlank @Size(max=160) String text, boolean bought, Long assignee) {}
    public record Alarm(@NotBlank @Size(max=80) String id, @Positive long dishId, @Min(0) @Max(9999) int step,
                        @NotBlank @Size(max=120) String label, @PositiveOrZero long end,
                        @Min(0) @Max(86400) int left, @Min(0) @Max(86400) int interval, @Min(0) @Max(20) int repeats) {}
    public record Stock(@Positive long id, @NotNull @DecimalMin("0.01") @Digits(integer=8,fraction=2) BigDecimal amount) {}
    public record Command(@Positive long familyId, @NotNull @Valid MealDTO meal,
                          @NotNull @Pattern(regexp="SAVE|VOTE|USE|UNDO") String action, Long vote,
                          @Size(max=200) List<@Valid @NotNull Stock> stock, @Size(max=100) String source, boolean takeover) {
        public Command(long familyId, MealDTO meal, String action, Long vote, List<Stock> stock) {
            this(familyId,meal,action,vote,stock,null,false);
        }
    }
}
