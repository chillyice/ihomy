using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;

namespace Ihomy.DesktopPet
{
    internal sealed class TodayPane : StackPanel
    {
        private readonly IDesktopApi api;
        private readonly DateTime day = DateTime.Today;
        private readonly TextBlock weather = Ui.Text(Ui.T("正在获取天气…", "Checking weather…"), 14, "Accent", true);
        private readonly StackPanel schedule = new StackPanel();
        private readonly StackPanel tasks = new StackPanel();

        internal TodayPane(IDesktopApi api, Preferences prefs, Action<string> open)
        {
            this.api = api;
            var summary = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            summary.Children.Add(Ui.Text(day.ToString(Ui.T("M月d日  dddd", "ddd, MMM d"),
                System.Globalization.CultureInfo.CurrentUICulture), 23, "Ink", true));
            weather.TextWrapping = TextWrapping.Wrap;
            weather.Margin = new Thickness(7, 0, 0, 0);
            var icon = Ui.Icon("/weather", 17, "Accent");
            icon.Margin = new Thickness(0, 0, 1, 0);
            var row = new DockPanel();
            row.Children.Add(icon);
            row.Children.Add(weather);
            var button = Ui.Action(Ui.T("查看天气", "Show weather"), row, () => open("/weather"));
            button.HorizontalAlignment = HorizontalAlignment.Left;
            button.Padding = new Thickness(0, 5, 0, 5);
            button.Margin = new Thickness(0, 4, 0, 0);
            summary.Children.Add(button);
            var portrait = Ui.Portrait(prefs);
            Children.Add(new Border { Background = Ui.ColorOf("Tint"), CornerRadius = new CornerRadius(14),
                Padding = new Thickness(16, 5, 6, 4), Child = Ui.Pair(summary, portrait) });
            Section(Ui.T("今日日程", "Today's schedule"), "/plan", schedule, open);
            Section(Ui.T("家庭任务", "Family tasks"), "/task", tasks, open);
        }

        private void Section(string title, string route, StackPanel list, Action<string> open)
        {
            var more = Ui.T("查看全部", "View all");
            var link = Ui.Action(title, Ui.Text(more + "  ›", 13, "Accent", true), () => open(route));
            link.Padding = new Thickness(6, 3, 5, 3);
            var header = Ui.Pair(Ui.Text(title, 16, "Ink", true), link);
            header.Margin = new Thickness(0, 13, 0, 4);
            Children.Add(header);
            Children.Add(list);
            list.Children.Add(Ui.Text(Ui.T("正在同步…", "Syncing…"), 13, "Dim"));
        }

        internal Task LoadAsync(CancellationToken cancel)
        {
            return Task.WhenAll(FillAsync(schedule, SchedulePane.DayPath(day), cancel),
                FillAsync(tasks, "/task/list", cancel), WeatherAsync(cancel));
        }

        private async Task WeatherAsync(CancellationToken cancel)
        {
            try
            {
                var response = await api.GetAsync("/public/weather", cancel);
                if (!cancel.IsCancellationRequested) weather.Text = WeatherPane.Summary(response);
            }
            catch (Exception ex)
            {
                if (cancel.IsCancellationRequested) return;
                weather.Text = Ui.T("天气暂不可用", "Weather unavailable");
                weather.ToolTip = ex.Message;
            }
        }

        private async Task FillAsync(StackPanel list, string path, CancellationToken cancel)
        {
            try
            {
                var response = await api.GetAsync(path, cancel);
                if (cancel.IsCancellationRequested) return;
                list.Children.Clear();
                bool isDay = list == schedule;
                var items = isDay ? SchedulePane.DayItems(response, day).Where(item => !SchedulePane.IsDone(item))
                    .OrderBy(item => Data.Text(item, "time")) : Data.List(response).Where(TaskPane.Active);
                foreach (var item in items.Take(3))
                {
                    string tag = isDay ? Data.Text(item, "time", Ui.T("全天", "All day")) : TaskPane.Status(item);
                    if (isDay && tag.Length == 8 && tag[2] == ':') tag = tag.Substring(0, 5);
                    var time = Ui.Text(tag, 13, "Accent", true);
                    time.MinWidth = 67;
                    time.Margin = new Thickness(0, 0, 9, 0);
                    var name = Ui.Text(Data.Text(item, "title"));
                    name.TextTrimming = TextTrimming.CharacterEllipsis;
                    name.ToolTip = name.Text;
                    var row = new DockPanel();
                    row.Children.Add(time);
                    row.Children.Add(name);
                    list.Children.Add(new Border { Child = row, BorderBrush = Ui.ColorOf("Line"),
                        BorderThickness = new Thickness(0, 0, 0, 1), Padding = new Thickness(1, 7, 1, 8) });
                }
                if (list.Children.Count == 0) list.Children.Add(Ui.Text(isDay ?
                    Ui.T("今天没有待办日程", "Nothing pending today") :
                    Ui.T("暂无进行中的任务", "No active tasks"), 14, "Dim"));
            }
            catch (Exception ex)
            {
                if (cancel.IsCancellationRequested) return;
                list.Children.Clear();
                var error = Ui.Text(ex.Message, 13, "Alert");
                error.TextWrapping = TextWrapping.Wrap;
                list.Children.Add(error);
            }
        }
    }
}
