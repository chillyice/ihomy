package top.ihomy.app.nativeclient.platform.widget;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import top.ihomy.app.nativeclient.platform.net.SimpleHttp;

/**
 * 卡片数据仓库:凭 WIDGET 令牌 GET /schedule/occurrences,把三张卡片需要的字段解析成快照缓存。
 * 网络栈用 HttpURLConnection(零依赖);日期算法零实现,服务端 occurrences 是唯一事实(计划 §6.4.1)。
 * 服务端地址取构建期注入的 API 基址(capacitor config 的 server.url 不适用原生侧,直接读 BuildConfig 外的常量类 ApiBase)。
 */
public final class WidgetRepository {

    private static final String TAG = "IhomyWidget";
    /** 拉取窗口:今天 → +29 天(与前端注册闹钟窗口一致) */
    private static final int WINDOW_DAYS = 30;

    private WidgetRepository() {
    }

    /** API 基址(如 https://ihomy.top/api);由 ApiBaseGenerator 在构建期生成,包名隔离避免与 Web 产物冲突 */
    public static String apiBase() {
        return top.ihomy.app.nativeclient.platform.net.NativeApi.base();
    }

    public static class Occurrence {
        public String key;
        public String kind;
        public String title;
        public String date;
        public String time;
        public long days = Long.MIN_VALUE;
        /** 已完成/已取消的条目不再提醒 */
        public boolean done = false;
    }

    /** 后台未读:通知数与聊天数(计划 §5.2) */
    public static class Unread {
        public long notification;
        public long chat;

        public long total() {
            return notification + chat;
        }
    }

    /** 今日卡副标题:农历与天气全部由服务端算(/public/calendar + /public/weather),客户端零历法实现 */
    public static class TodayInfo {
        /** 数据归属的公历日(yyyy-MM-dd),渲染时与设备今天比对,过期即隐藏 */
        public String date;
        /** 农历月+日,如「十月廿二」(lunarMonthText 已含「月」) */
        public String lunar = "";
        /** 节气或传统节日(节气优先,无则空) */
        public String mark = "";
        /** 如「12° 晴」;天气源未配或失败为空 */
        public String weather = "";
    }

    /** 记账本月卡:GET /book/summary 的只读快照(数据已经是「元」,不再做分→元换算) */
    public static class BookSummary {
        /** yyyy-MM */
        public String month = "";
        public double income;
        public double expense;
        public double balance;
        public int count;
        /** 本地缓存是否存在(不参与序列化,渲染三态用) */
        public boolean hasCache;
    }

    /**
     * 本月收支摘要:一次只读 GET。
     * 无账本读权限 / 游客时服务端返回全零摘要(与「本月没记」同形),卡片按「本月还没有记录」展示。
     */
    public static BookSummary fetchBookSummary(Context context) throws Exception {
        String token = WidgetPrefs.token(context);
        if (token == null || token.isEmpty()) throw new IllegalStateException("no widget token");
        JSONObject root = new JSONObject(SimpleHttp.get(apiBase() + "/book/summary", token));
        if (root.optInt("code", -1) != 0) throw new IllegalStateException("bad code " + root.optInt("code"));
        BookSummary s = new BookSummary();
        JSONObject data = root.optJSONObject("data");
        if (data == null) return s;
        s.month = data.optString("month", "");
        s.income = data.optDouble("income", 0d);
        s.expense = data.optDouble("expense", 0d);
        s.balance = data.optDouble("balance", 0d);
        s.count = data.optInt("count", 0);
        return s;
    }

    /** 摘要缓存:全局单份 {"month","income","expense","balance","count"} */
    public static void cacheBookSummary(Context context, BookSummary s) {
        try {
            JSONObject o = new JSONObject();
            o.put("month", s.month);
            o.put("income", s.income);
            o.put("expense", s.expense);
            o.put("balance", s.balance);
            o.put("count", s.count);
            WidgetPrefs.putCache(context, "book", o.toString());
        } catch (Exception e) {
            Log.w(TAG, "book summary cache write failed", e);
        }
    }

    public static BookSummary readBookSummary(Context context) {
        BookSummary out = new BookSummary();
        try {
            String raw = WidgetPrefs.cache(context, "book");
            if (raw == null || raw.isEmpty()) return out;
            JSONObject o = new JSONObject(raw);
            out.month = o.optString("month", "");
            out.income = o.optDouble("income", 0d);
            out.expense = o.optDouble("expense", 0d);
            out.balance = o.optDouble("balance", 0d);
            out.count = o.optInt("count", 0);
            out.hasCache = true;
        } catch (Exception e) {
            Log.w(TAG, "book summary cache read failed", e);
        }
        return out;
    }

    /** 拉取并解析;抛异常时调用方保持旧缓存不动 */
    public static List<Occurrence> fetchOccurrences(Context context) throws Exception {
        String token = WidgetPrefs.token(context);
        if (token == null || token.isEmpty()) throw new IllegalStateException("no widget token");
        LocalDate from = LocalDate.now();
        LocalDate to = from.plusDays(WINDOW_DAYS - 1L);
        String url = apiBase() + "/schedule/occurrences?from=" + from + "&to=" + to;
        String body = SimpleHttp.get(url, token);
        JSONObject root = new JSONObject(body);
        if (root.optInt("code", -1) != 0) throw new IllegalStateException("bad code " + root.optInt("code"));
        JSONArray items = root.getJSONObject("data").getJSONArray("items");
        List<Occurrence> out = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            if (it.optBoolean("readOnly") || it.optBoolean("shared")) continue;
            Occurrence o = new Occurrence();
            o.key = it.optString("key", "");
            o.kind = it.optString("kind", "");
            o.title = it.optString("title", "");
            o.date = it.optString("date", "");
            o.time = it.isNull("time") ? null : it.optString("time", null);
            o.days = it.isNull("days") ? Long.MIN_VALUE : it.optLong("days", Long.MIN_VALUE);
            o.done = it.optBoolean("done", false);
            out.add(o);
        }
        return out;
    }

    /**
     * 后台未读:两次只读 GET(计划 §5.2)。
     * WIDGET 令牌只放行计数接口,读不到通知正文(后端白名单精确到路径)。
     */
    public static Unread fetchUnread(Context context) throws Exception {
        String token = WidgetPrefs.token(context);
        if (token == null || token.isEmpty()) throw new IllegalStateException("no widget token");
        Unread unread = new Unread();
        JSONObject notice = new JSONObject(SimpleHttp.get(apiBase() + "/notification/unread-count", token));
        if (notice.optInt("code", -1) != 0) throw new IllegalStateException("bad notice code " + notice.optInt("code"));
        unread.notification = notice.optLong("data", 0L);
        JSONObject chat = new JSONObject(SimpleHttp.get(apiBase() + "/chat/unread", token));
        if (chat.optInt("code", -1) != 0) throw new IllegalStateException("bad chat code " + chat.optInt("code"));
        unread.chat = chat.optJSONObject("data") == null ? 0L : chat.optJSONObject("data").optLong("unread", 0L);
        return unread;
    }

    /**
     * 今日卡副标题数据:两次只读 GET,农历与天气各自独立失败(互不拖垮,也不影响日程拉取)。
     * 天气走服务端家庭偏好位置(WIDGET 令牌可解析),无需设备定位权限。
     */
    public static TodayInfo fetchTodayInfo(Context context) throws Exception {
        String token = WidgetPrefs.token(context);
        if (token == null || token.isEmpty()) throw new IllegalStateException("no widget token");
        LocalDate today = LocalDate.now();
        TodayInfo info = new TodayInfo();
        info.date = today.toString();
        // 农历:整月数据里取今天这一天
        try {
            JSONObject cal = new JSONObject(SimpleHttp.get(apiBase() + "/public/calendar?month=" + today.getYear()
                    + String.format(java.util.Locale.US, "-%02d", today.getMonthValue()), token));
            JSONArray days = cal.getJSONObject("data").getJSONArray("days");
            for (int i = 0; i < days.length(); i++) {
                JSONObject d = days.getJSONObject(i);
                if (!today.toString().equals(d.optString("date"))) continue;
                String term = d.optString("term", "");
                JSONArray festivals = d.optJSONArray("festivals");
                info.lunar = d.optString("lunarMonthText", "") + d.optString("lunarText", "");
                info.mark = !term.isEmpty() ? term
                        : (festivals != null && festivals.length() > 0 ? festivals.optString(0) : "");
                break;
            }
        } catch (Exception e) {
            Log.w(TAG, "lunar fetch skipped", e);
        }
        // 天气:Key 未配时服务端返回 data=null,留空即不展示
        try {
            JSONObject w = new JSONObject(SimpleHttp.get(apiBase() + "/public/weather", token));
            if (w.optInt("code", -1) == 0 && !w.isNull("data")) {
                JSONObject data = w.getJSONObject("data");
                Object temp = data.opt("temp");
                String text = data.optString("text", "");
                if (temp != null) info.weather = temp + "° " + text;
            }
        } catch (Exception e) {
            Log.w(TAG, "weather fetch skipped", e);
        }
        return info;
    }

    /** 今日卡副标题缓存:全局单份 {"date","lunar","mark","weather"} */
    public static void cacheTodayInfo(Context context, TodayInfo info) {
        try {
            JSONObject o = new JSONObject();
            o.put("date", info.date);
            o.put("lunar", info.lunar);
            o.put("mark", info.mark);
            o.put("weather", info.weather);
            WidgetPrefs.putTodayInfo(context, o.toString());
        } catch (Exception e) {
            Log.w(TAG, "today info cache write failed", e);
        }
    }

    public static TodayInfo readTodayInfo(Context context) {
        TodayInfo out = new TodayInfo();
        try {
            String raw = WidgetPrefs.todayInfo(context);
            if (raw.isEmpty()) return out;
            JSONObject o = new JSONObject(raw);
            out.date = o.optString("date", "");
            out.lunar = o.optString("lunar", "");
            out.mark = o.optString("mark", "");
            out.weather = o.optString("weather", "");
        } catch (Exception e) {
            Log.w(TAG, "today info cache read failed", e);
        }
        return out;
    }

    /**
     * 卡片勾选:POST /reminder/{id}/toggle-done?date=——WIDGET 令牌的唯一写例外,
     * 服务端强制只准今天并做家庭隔离,这里不复算任何状态。
     */
    public static void toggleDone(String token, long reminderId, String date) throws Exception {
        if (token == null || token.isEmpty()) throw new IllegalStateException("no widget token");
        SimpleHttp.post(apiBase() + "/reminder/" + reminderId + "/toggle-done?date=" + date + "&done=true", token);
    }

    /** 缓存结构:{"items":[...]}——原样存解析后的最小字段,渲染时不再依赖网络 */
    public static void cacheItems(Context context, String widgetId, List<Occurrence> items) {
        try {
            JSONArray arr = new JSONArray();
            for (Occurrence o : items) {
                JSONObject it = new JSONObject();
                it.put("key", o.key);
                it.put("kind", o.kind);
                it.put("title", o.title);
                it.put("date", o.date);
                it.put("time", o.time == null ? JSONObject.NULL : o.time);
                if (o.days != Long.MIN_VALUE) it.put("days", o.days);
                it.put("done", o.done);
                arr.put(it);
            }
            JSONObject wrap = new JSONObject();
            wrap.put("items", arr);
            WidgetPrefs.putCache(context, widgetId, wrap.toString());
        } catch (Exception e) {
            Log.w(TAG, "cache write failed", e);
        }
    }

    public static List<Occurrence> readCache(Context context, String widgetId) {
        List<Occurrence> out = new ArrayList<>();
        try {
            String raw = WidgetPrefs.cache(context, widgetId);
            if (raw == null || raw.isEmpty()) return out;
            JSONArray arr = new JSONObject(raw).getJSONArray("items");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject it = arr.getJSONObject(i);
                Occurrence o = new Occurrence();
                o.key = it.optString("key", "");
                o.kind = it.optString("kind", "");
                o.title = it.optString("title", "");
                o.date = it.optString("date", "");
                o.time = it.isNull("time") ? null : it.optString("time", null);
                o.days = it.isNull("days") ? Long.MIN_VALUE : it.optLong("days", Long.MIN_VALUE);
                o.done = it.optBoolean("done", false);
                out.add(o);
            }
        } catch (Exception e) {
            Log.w(TAG, "cache read failed", e);
        }
        return out;
    }
}
