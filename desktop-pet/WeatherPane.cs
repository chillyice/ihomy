using System;
using System.Globalization;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Media;
using System.Windows.Shapes;

namespace Ihomy.DesktopPet
{
    internal static class WeatherPane
    {
        private static readonly string[] WarningOrder = { "白色", "蓝色", "黄色", "橙色", "红色" };

        internal static async Task<FrameworkElement> LoadAsync(IDesktopApi api, CancellationToken cancel)
        {
            var detail = await api.GetAsync("/public/weather/detail", cancel);
            cancel.ThrowIfCancellationRequested();
            var panel = new StackPanel();
            var now = Data.Get(detail, "now");
            var full = Data.Get(detail, "nowFull") ?? Data.Get(now, "nowFull");
            panel.Children.Add(Observation(now, full));

            // 与站内天气页一致，预警级别高的优先显示。实况缺失时仍保留预警和预报。
            foreach (var alert in Data.List(Data.Get(detail, "warning")).Where(a => a != null)
                .OrderByDescending(a => Array.IndexOf(WarningOrder, Data.Text(a, "level"))))
                panel.Children.Add(Warning(alert));

            var days = Data.List(Data.Get(detail, "daily")).Where(d => d != null).Take(5).ToList();
            if (days.Count > 0)
            {
                var heading = Ui.Pair(Ui.Text(Ui.T("近期预报", "Forecast"), 14, "Ink", true),
                    Ui.Text(Ui.T("最低 / 最高", "Low / High"), 12, "Dim"));
                heading.Margin = new Thickness(3, 14, 3, 5);
                panel.Children.Add(heading);
                foreach (var day in days) panel.Children.Add(Forecast(day));
            }
            return panel;
        }

        // /public/weather 的 data 与 /public/weather/detail 的 now 共用这一组字段。
        internal static string Summary(object now)
        {
            string temp = Data.Text(now, "temp");
            string text = Data.Text(now, "text");
            if (temp == "" && text == "") return Ui.T("暂无天气数据", "Weather unavailable");
            return string.Join("  ", new[] { Data.Text(now, "city"), temp == "" ? "" : temp + "°C", text }
                .Where(s => !string.IsNullOrWhiteSpace(s)));
        }

        private static TextBlock Wrap(string value, double size, string color, bool bold = false)
        {
            var label = Ui.Text(value, size, color, bold);
            label.TextWrapping = TextWrapping.Wrap;
            return label;
        }

        private static FrameworkElement Observation(object now, object full)
        {
            string temp = Data.Text(now, "temp");
            string city = Data.Text(now, "city");
            string text = Data.Text(now, "text");
            var current = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            if (city != "") current.Children.Add(Wrap(city, 15, "Ink", true));
            if (temp != "") current.Children.Add(Wrap(temp + "°C", 34, "Ink", true));
            if (text != "") current.Children.Add(Wrap(text, 14, "Accent", true));
            if (temp == "" && text == "") current.Children.Add(Wrap(Summary(now), 14, "Dim"));

            var surface = new StackPanel();
            var scene = Landscape(now);
            surface.Children.Add(scene == null ? (UIElement)current : Ui.Pair(current, scene));
            var metrics = new UniformGrid { Rows = 1, Margin = new Thickness(0, 10, 0, 0) };
            Metric(metrics, Ui.T("体感", "Feels like"), Data.Text(full, "feelsLike"), "°C");
            Metric(metrics, Ui.T("湿度", "Humidity"), Data.Text(full, "humidity"), "%");
            Metric(metrics, Ui.T("风速", "Wind speed"), Data.Text(full, "windSpeed"), " km/h");
            if (metrics.Children.Count > 0) surface.Children.Add(metrics);
            return new Border {
                Child = surface, Background = Ui.ColorOf("Pad"),
                Padding = new Thickness(14, 12, 14, 12), CornerRadius = new CornerRadius(14)
            };
        }

        private static void Metric(Panel panel, string label, string value, string unit)
        {
            if (value == "") return;
            var metric = new StackPanel();
            metric.Children.Add(Wrap(label, 12, "Dim"));
            metric.Children.Add(Wrap(value + unit, 14, "Ink", true));
            panel.Children.Add(metric);
        }

        private static FrameworkElement Warning(object alert)
        {
            string title = Data.Text(alert, "title");
            string level = Data.Text(alert, "level");
            if (title == "")
                title = (Data.Text(alert, "typeName") + " " + level + Ui.T("预警", " alert")).Trim();
            else if (level != "" && !title.Contains(level)) title += " · " + level;
            var section = new StackPanel();
            var body = new StackPanel { Visibility = Visibility.Collapsed, Margin = new Thickness(10, 2, 8, 8) };
            string start = AlertTime(Data.Text(alert, "startTime"));
            string end = AlertTime(Data.Text(alert, "endTime"));
            if (start != "" || end != "")
            {
                string period = start == "" ? Ui.T("截至 ", "Until ") + end
                    : end == "" ? Ui.T("自 ", "From ") + start : start + " – " + end;
                body.Children.Add(Wrap(period, 12, "Dim"));
            }
            foreach (string key in new[] { "text", "instruction", "senderName" })
            {
                string value = Data.Text(alert, key);
                if (value == "" || value == title || value == Data.Text(alert, "title")) continue;
                var paragraph = Wrap(value, 13, key == "senderName" ? "Dim" : "Ink");
                paragraph.Margin = new Thickness(0, 3, 0, 0);
                body.Children.Add(paragraph);
            }
            var label = Wrap(title, 13, "Alert", true);
            if (body.Children.Count == 0) section.Children.Add(label);
            else
            {
                var arrow = Ui.Icon("back", 15, "Alert");
                arrow.RenderTransformOrigin = new Point(.5, .5);
                arrow.RenderTransform = new RotateTransform(-90);
                var button = Ui.Action(title, Ui.Pair(label, arrow), delegate {
                    bool expand = body.Visibility == Visibility.Collapsed;
                    body.Visibility = expand ? Visibility.Visible : Visibility.Collapsed;
                    arrow.RenderTransform = new RotateTransform(expand ? 90 : -90);
                });
                section.Children.Add(button);
                section.Children.Add(body);
            }
            return new Border {
                Child = section, BorderBrush = Ui.ColorOf("Alert"), BorderThickness = new Thickness(3, 0, 0, 0),
                Margin = new Thickness(0, 10, 0, 0), Padding = new Thickness(6, 0, 0, 0)
            };
        }

        private static string AlertTime(string value)
        {
            // 预警使用预报城市的当地时间，不转换为桌面所在时区。
            DateTimeOffset time;
            return DateTimeOffset.TryParse(value, CultureInfo.InvariantCulture, DateTimeStyles.None, out time)
                ? time.ToString("MM-dd HH:mm", CultureInfo.InvariantCulture) : value;
        }

        private static FrameworkElement Forecast(object day)
        {
            string date = Data.Text(day, "fxDate");
            DateTime parsed;
            if (DateTime.TryParseExact(date, "yyyy-MM-dd", CultureInfo.InvariantCulture, DateTimeStyles.None, out parsed))
                date = parsed.ToString(Ui.T("M月d日", "MMM d"), CultureInfo.CurrentUICulture);
            string low = Data.Text(day, "tempMin");
            string high = Data.Text(day, "tempMax");
            var temperatures = Ui.Row();
            temperatures.Children.Add(Ui.Text(low == "" ? "—" : low + "°", 14, "Dim"));
            temperatures.Children.Add(Ui.Text("  /  ", 12, "Dim"));
            temperatures.Children.Add(Ui.Text(high == "" ? "—" : high + "°", 14, "Focus", true));
            var daytime = Data.Text(day, "textDay");
            var night = Data.Text(day, "textNight");
            string condition = daytime == "" ? night : night == "" || night == daytime
                ? daytime : daytime + Ui.T("转", " → ") + night;
            var dayLabel = Wrap(date, 13, "Dim");
            dayLabel.Width = 76;
            var outlook = Wrap(condition, 14, "Ink");
            outlook.Margin = new Thickness(0, 0, 8, 0);
            var row = Ui.Pair(outlook, temperatures);
            DockPanel.SetDock(dayLabel, Dock.Left);
            row.Children.Insert(0, dayLabel);
            return new Border {
                Child = row, BorderBrush = Ui.ColorOf("Line"), BorderThickness = new Thickness(0, 1, 0, 0),
                Padding = new Thickness(3, 7, 3, 7)
            };
        }

        // 天气码的细分与网页 morningWeather.js 一致，夜间晴空绘为弦月。
        private static FrameworkElement Landscape(object now)
        {
            string kind = Data.Text(now, "condition");
            string code = Data.Text(now, "iconCode");
            if (code == "150") kind = "clear";
            if (code == "302" || code == "303" || code == "304") kind = "thunder";
            if (kind == "") return null;
            var art = new Canvas {
                Width = 120, Height = 86, VerticalAlignment = VerticalAlignment.Center,
                Clip = new RectangleGeometry(new Rect(0, 0, 120, 86), 14, 14),
                Background = Ui.ColorOf("Sky"), IsHitTestVisible = false
            };
            Action<string, Brush> paint = (path, brush) => art.Children.Add(new Path {
                Data = Geometry.Parse("F1 " + path), Fill = brush
            });
            if (code == "150" || code == "151" || code == "152" || code == "153")
                paint("M79 9 A16 16 0 1 0 96 30 Q76 34 79 9Z", Ui.ColorOf("Sun"));
            else if (kind == "clear" || (kind == "cloud" && code != "104"))
                paint("M101 26 A16 16 0 1 1 69 26 A16 16 0 1 1 101 26Z", Brushes.SandyBrown);
            if (kind != "clear")
                paint("M20 31 Q18 22 31 22 C34 5 61 5 66 23 Q80 19 85 32 Q69 37 25 35Z", Brushes.FloralWhite);
            if (kind == "rain" || kind == "thunder")
                paint("M30 39 L34 39 L28 50 H25Z M48 40 H52 L47 49 H44Z M64 39 H68 L62 48 H59Z", Brushes.SteelBlue);
            if (kind == "thunder")
                paint("M54 26 L43 41 H51 L46 54 L63 36 H54 L60 26Z", Brushes.Goldenrod);
            if (kind == "snow")
                paint("M30 39 l3 3 -3 3 -3 -3Z M49 44 l3 3 -3 3 -3 -3Z M67 39 l3 3 -3 3 -3 -3Z", Brushes.White);
            if (kind == "fog")
                paint("M12 41 H94 V43 H12Z M46 48 H105 V50 H46Z", Brushes.FloralWhite);
            paint("M0 55 Q25 46 61 63 Q95 47 120 48 V86 H0Z", Ui.ColorOf("Hill"));
            paint("M60 59 L72 47 L84 59 V74 H60Z", Brushes.OldLace);
            paint("M54 60 L72 43 L90 60 H82 L72 51 L62 60Z M69 62 H76 V73 H69Z", Brushes.Sienna);
            paint("M0 62 Q38 72 66 69 Q98 64 120 76 V86 H0Z", Brushes.DarkOliveGreen);
            paint("M70 69 Q51 76 72 86 H90 Q62 75 78 69Z", Brushes.Wheat);
            return art;
        }
    }
}
