package top.ihomy.app.nativeclient.platform.weather;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;

import androidx.core.content.res.ResourcesCompat;

import java.util.HashMap;
import java.util.Map;

import top.ihomy.app.nativeclient.R;

/**
 * 通知大图标:沿用站内和风图标(QWeather Icons)字形,按天气分档配彩色圆底,渲染成 Bitmap。
 *
 * <p>图标字体与前端 {@code qweather-icons} 同源(字体文件 {@code res/font/qweather_icons.ttf},
 * 和风图标 CC BY 4.0),保证通知里的天气图形和天气页、首页是同一套。
 * 通知的大图标只吃 Bitmap(不吃 drawable 资源),所以这里做一次光栅化并按字形缓存——
 * 一天最多几张,不需要更复杂的缓存策略。
 */
public final class WeatherIcons {

    /** 大图标边长(px,xxhdpi 下约 64dp),通知栏会再缩放显示 */
    private static final int SIZE = 192;

    /**
     * 和风标准天气现象码(100~999),顺序对应字体里连续的码点。
     * qweather-icons 1.8.0 中这些码点从 U+F101 起依次排列;换字体版本时需对照
     * 前端 {@code qweather-icons.css} 的 {@code .qi-<code>::before} 重新核对。
     */
    private static final int[] ICON_CODES = {
            100, 101, 102, 103, 104,
            150, 151, 152, 153,
            300, 301, 302, 303, 304, 305, 306, 307, 308, 309, 310, 311, 312, 313, 314, 315, 316, 317, 318,
            350, 351, 399,
            400, 401, 402, 403, 404, 405, 406, 407, 408, 409, 410, 456, 457, 499,
            500, 501, 502, 503, 504, 507, 508, 509, 510, 511, 512, 513, 514, 515,
            800, 801, 802, 803, 804, 805, 806, 807,
            900, 901, 999
    };
    private static final int BASE_CODE_POINT = 0xF101;

    private static final Map<Integer, Bitmap> CACHE = new HashMap<>();
    private static volatile Typeface FONT;

    private WeatherIcons() {
    }

    /** 图标码 → 大图标 Bitmap;未知码按天气分档回落,保证通知总有图不会空一块 */
    public static Bitmap largeIcon(Context context, String iconCode) {
        int codePoint = glyphCodePoint(iconCode);
        WeatherKind kind = WeatherKind.of(iconCode);
        synchronized (CACHE) {
            Bitmap cached = CACHE.get(codePoint);
            if (cached != null) return cached;
            Bitmap bitmap = raster(context, codePoint, kind);
            CACHE.put(codePoint, bitmap);
            return bitmap;
        }
    }

    /** 图标码 → 和风字体码点;不认识的码回落到同天气分档的代表图标(仍是和风这一套) */
    static int glyphCodePoint(String iconCode) {
        int code = parse(iconCode);
        int index = indexOf(code);
        if (index >= 0) return BASE_CODE_POINT + index;
        switch (WeatherKind.of(iconCode)) {
            case SUN:
                return BASE_CODE_POINT + indexOf(100);
            case PARTLY:
                return BASE_CODE_POINT + indexOf(101);
            case RAIN:
                return BASE_CODE_POINT + indexOf(305);
            case THUNDER:
                return BASE_CODE_POINT + indexOf(302);
            case SNOW:
                return BASE_CODE_POINT + indexOf(400);
            case FOG:
                return BASE_CODE_POINT + indexOf(501);
            case CLOUD:
            default:
                return BASE_CODE_POINT + indexOf(104);
        }
    }

    private static int parse(String iconCode) {
        if (iconCode == null || iconCode.isEmpty()) return -1;
        try {
            return Integer.parseInt(iconCode.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int indexOf(int code) {
        for (int i = 0; i < ICON_CODES.length; i++) {
            if (ICON_CODES[i] == code) return i;
        }
        return -1;
    }

    private static Bitmap raster(Context context, int codePoint, WeatherKind kind) {
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float center = SIZE / 2f;

        Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
        circle.setColor(colorOf(kind));
        canvas.drawCircle(center, center, center, circle);

        Typeface font = font(context);
        if (font == null) return bitmap;
        Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        glyph.setColor(Color.WHITE);
        glyph.setTypeface(font);
        glyph.setTextSize(SIZE * 2f / 3f);
        String text = new String(Character.toChars(codePoint));
        Rect bounds = new Rect();
        glyph.getTextBounds(text, 0, text.length(), bounds);
        canvas.drawText(text, center - bounds.exactCenterX(), center - bounds.exactCenterY(), glyph);
        return bitmap;
    }

    private static int colorOf(WeatherKind kind) {
        switch (kind) {
            case SUN:
                return Color.parseColor("#F2A03D");
            case PARTLY:
                return Color.parseColor("#6C8EBF");
            case RAIN:
                return Color.parseColor("#4A90D9");
            case THUNDER:
                return Color.parseColor("#6D5BD0");
            case SNOW:
                return Color.parseColor("#78B7D0");
            case FOG:
                return Color.parseColor("#8C9099");
            case CLOUD:
            default:
                return Color.parseColor("#7A8699");
        }
    }

    private static Typeface font(Context context) {
        Typeface font = FONT;
        if (font != null) return font;
        synchronized (WeatherIcons.class) {
            font = FONT;
            if (font == null) {
                font = ResourcesCompat.getFont(context.getApplicationContext(), R.font.qweather_icons);
                FONT = font;
            }
        }
        return font;
    }
}
