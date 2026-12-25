package top.ihomy.app.nativeclient.platform.widget;

import android.content.Context;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import top.ihomy.app.nativeclient.R;

/** 锁屏宿主也可添加；只显示时间和数量，不带标题。 */
public class SummaryWidgetProvider extends TodayWidgetProvider {
    @Override
    protected RemoteViews renderWithData(Context context, List<WidgetRepository.Occurrence> items) {
        RemoteViews view = new RemoteViews(context.getPackageName(), layout());
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now().withSecond(0).withNano(0);
        int count = 0;
        String next = "—";
        long days = Long.MAX_VALUE;
        for (WidgetRepository.Occurrence item : onDate(items, today)) {
            if (item.done) continue;
            if ("TASK".equals(item.kind) || "REMINDER".equals(item.kind)) count++;
            if ("—".equals(next) && item.time != null) {
                try {
                    if (!LocalTime.parse(item.time).isBefore(now)) next = item.time;
                } catch (java.time.DateTimeException ignored) { }
            }
        }
        for (WidgetRepository.Occurrence item : items) {
            if (!"ANNIVERSARY".equals(item.kind) || item.date == null) continue;
            try {
                long diff = ChronoUnit.DAYS.between(today, LocalDate.parse(item.date));
                if (diff >= 0) days = Math.min(days, diff);
            } catch (java.time.DateTimeException ignored) { }
        }
        view.setTextViewText(R.id.w_title, context.getString(R.string.widget_glance));
        view.setTextViewText(R.id.w_row1, context.getString(R.string.widget_upcoming, next));
        view.setTextViewText(R.id.w_row2, context.getString(R.string.widget_pending, count));
        view.setTextViewText(R.id.w_row3, context.getString(R.string.widget_anniv,
                days == Long.MAX_VALUE ? "—" : String.valueOf(days)));
        view.setOnClickPendingIntent(R.id.w_root, deepLink(context, "plan?tab=today"));
        return view;
    }
}
