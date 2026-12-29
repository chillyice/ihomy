package com.ihomy.service;

import com.ihomy.common.*;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

/** Only monthly aggregates and a chart leave the importer. Never retain original records. */
public record AiCsvReport(String summary, String png) {
    private static final Semaphore SLOT = new Semaphore(1);
    private static final Pattern MONEY = Pattern.compile("[+-]?(?:[0-9]{1,12}|[0-9]{1,3}(?:,[0-9]{3}){1,3})(?:\\.[0-9]{1,2})?");
    private static final Pattern DATE = Pattern.compile("([0-9]{4})[-/]([0-9]{1,2})(?:[-/]([0-9]{1,2}))?");

    private static BizException invalid(String message) {
        return new BizException(ResultCode.BAD_REQUEST, message);
    }

    public static AiCsvReport read(MultipartFile file, boolean refunds, boolean line) {
        if (file.isEmpty() || file.getSize() > 2L * 1024 * 1024) throw invalid("请上传不超过 2 MB 的 CSV");
        if (!SLOT.tryAcquire()) throw invalid("正在处理其他表格，请稍后重试");
        try (var reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8.newDecoder()))) {
            reader.mark(1);
            if (reader.read() != 0xfeff) reader.reset();
            try (var csv = new CsvReader(reader)) {
                return calculate(csv, refunds, line);
            }
        } catch (IOException e) {
            throw invalid("读取失败，请检查 UTF-8 编码、CSV 行长度和文件格式");
        } finally {
            SLOT.release();
        }
    }

    private static int column(List<String> labels, String... names) {
        int found = -1;
        for (int i = 0; i < labels.size(); i++) {
            if (!List.of(names).contains(labels.get(i).strip().toLowerCase(Locale.ROOT))) continue;
            if (found >= 0) throw invalid("存在多个" + names[0] + "列，请只保留一列");
            found = i;
        }
        if (found < 0) throw invalid("缺少" + names[0] + "列，请使用日期、金额作为表头");
        return found;
    }

    private static YearMonth month(String value, int row) {
        var m = DATE.matcher(value.strip());
        if (m.matches()) {
            try {
                int year = Integer.parseInt(m.group(1)), month = Integer.parseInt(m.group(2));
                int day = m.group(3) == null ? 1 : Integer.parseInt(m.group(3));
                return YearMonth.from(LocalDate.of(year, month, day));
            } catch (DateTimeException ignored) {
                // Report the row, never echo a cell.
            }
        }
        throw invalid("第 " + row + " 行日期无效，请用 YYYY-MM-DD 或 YYYY-MM");
    }

    private static AiCsvReport calculate(CsvReader csv, boolean refunds, boolean line) throws IOException {
        var header = csv.next();
        if (header == null) throw invalid("表格为空");
        var labels = header.cells();
        int date = column(labels, "日期", "月份", "date", "month");
        int amount = column(labels, "金额", "amount");
        var sums = new TreeMap<YearMonth,BigDecimal>();
        int rows = 0, missing = 0, excluded = 0;
        for (var row = csv.next(); row != null; row = csv.next()) {
            if (++rows > 50000) throw invalid("最多分析 5 万条记录");
            if (row.cells().size() != labels.size()) throw invalid("第 " + row.startLine() + " 行列数不符");
            String raw = row.cells().get(amount).strip();
            if (raw.isEmpty()) { missing++; continue; }
            if (!MONEY.matcher(raw).matches()) throw invalid("第 " + row.startLine() + " 行金额格式无效，仅支持两位以内小数");
            var value = new BigDecimal(raw.replace(",", ""));
            if (!refunds && value.signum() < 0) { excluded++; continue; }
            sums.merge(month(row.cells().get(date), row.startLine()), value, BigDecimal::add);
            if (sums.size() > 12) throw invalid("单张图最多显示 12 个月，请缩小日期范围");
        }
        if (sums.isEmpty()) throw invalid("没有可统计的金额");
        var text = new StringBuilder("请根据以下月度汇总解读趋势，说明异常，不推测原始明细。\n\n");
        text.append(line ? "折线图" : "柱形图").append(refunds ? " · 计入退款" : " · 排除退款")
            .append(" · 共 ").append(rows).append(" 条，排除空金额 ").append(missing)
            .append(" 条，排除退款 ").append(excluded).append(" 条。按单一币种汇总，未去重。\n");
        sums.forEach((key, total) -> {
            var prev = sums.get(key.minusMonths(1));
            String change = prev == null || prev.signum() == 0 ? "不可计算"
                : total.subtract(prev).movePointRight(2).divide(prev, 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
            text.append("\n").append(key).append("　").append(total.setScale(2).toPlainString()).append("　环比 ").append(change);
        });
        return new AiCsvReport(text.toString(), chart(sums, line));
    }

    private static String chart(TreeMap<YearMonth,BigDecimal> sums, boolean line) throws IOException {
        int height = sums.size() * 64 + 64;
        var image = new BufferedImage(960, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 960, height);
            double min = Collections.min(sums.values()).min(BigDecimal.ZERO).doubleValue();
            double max = Collections.max(sums.values()).max(BigDecimal.ZERO).doubleValue();
            double scale = max == min ? 0 : 490 / (max - min);
            int zero = 160 + (int)Math.round(-min * scale);
            g.setColor(new Color(0xd0dae7));
            g.drawLine(zero, 20, zero, height - 20);
            int y = 64, last = 0;
            YearMonth previous = null;
            for (var e : sums.entrySet()) {
                int x = 160 + (int)Math.round((e.getValue().doubleValue() - min) * scale);
                g.setColor(new Color(0x193452));
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
                g.drawString(e.getKey().toString(), 20, y+9);
                String label = e.getValue().setScale(2).toPlainString();
                if (g.getFontMetrics().stringWidth(label) > 270) g.setFont(g.getFont().deriveFont(18f));
                g.drawString(label, 936 - g.getFontMetrics().stringWidth(label), y+9);
                g.setColor(new Color(e.getValue().signum() < 0 ? 0xc45142 : 0x126eae));
                if (line) {
                    if (e.getKey().minusMonths(1).equals(previous)) {
                        g.setStroke(new BasicStroke(5));
                        g.drawLine(last, y-64, x, y);
                    }
                    g.fillOval(x-8, y-8, 16, 16);
                } else {
                    g.fillRoundRect(Math.min(x,zero), y-15, Math.max(2,Math.abs(x-zero)), 30, 8, 8);
                }
                previous = e.getKey();
                last = x;
                y += 64;
            }
        } finally {
            g.dispose();
        }
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
}
