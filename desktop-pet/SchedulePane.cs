using System;
using System.Collections.Generic;
using System.Globalization;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace Ihomy.DesktopPet
{
    internal static class SchedulePane
    {
        // The schedule API uses calendar dates and local wall times, not UTC instants.
        private static string DateKey(DateTime day) { return day.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture); }

        internal static string DayPath(DateTime day)
        {
            string key = DateKey(day);
            return "/schedule/events?from=" + key + "&to=" + key;
        }

        internal static IEnumerable<object> DayItems(object data, DateTime day)
        {
            return Data.List(Data.Get(Data.Get(data, "days"), DateKey(day)));
        }

        private static bool Flag(object item, string key)
        {
            string value = Data.Text(item, key);
            return value == "1" || string.Equals(value, "true", StringComparison.OrdinalIgnoreCase);
        }

        internal static bool IsDone(object item)
        {
            return Data.Text(item, "kind") == "PLAN" ? Data.Text(item, "status") == "DONE" : Flag(item, "done");
        }

        internal static async Task<FrameworkElement> LoadAsync(IDesktopApi api, DateTime day,
                                                              Action<DateTime> showDay, CancellationToken cancel)
        {
            day = day.Date;
            string user = api.UserId;
            var data = await api.GetAsync(DayPath(day), cancel);
            cancel.ThrowIfCancellationRequested();
            var panel = new StackPanel();
            var error = Ui.Text("", 13, "Alert");
            error.TextWrapping = TextWrapping.Wrap;
            error.Visibility = Visibility.Collapsed;
            error.Margin = new Thickness(0, 0, 0, 8);
            Func<bool> canWrite = () => api.SignedIn && !api.MustChangePassword
                && !string.IsNullOrWhiteSpace(user) && user == api.UserId;

            // Serialize writes until the refreshed view replaces this one. In particular,
            // a second toggle-done request would undo the first one.
            Action<Func<Task<object>>> save = async send => {
                if (!panel.IsEnabled || cancel.IsCancellationRequested) return;
                if (!canWrite()) { showDay(day); return; }
                panel.IsEnabled = false;
                error.Visibility = Visibility.Collapsed;
                try
                {
                    await send();
                }
                catch (Exception)
                {
                    if (cancel.IsCancellationRequested) return;
                    if (!canWrite()) { showDay(day); return; }
                    panel.IsEnabled = true;
                    error.Text = Ui.T("未能确认保存结果，请刷新日程后再试。", "Could not confirm the change. Refresh before retrying.");
                    error.Visibility = Visibility.Visible;
                    error.BringIntoView();
                    return;
                }
                if (!cancel.IsCancellationRequested) showDay(day);
            };

            panel.Children.Add(Navigation(day, showDay));
            bool signedIn = canWrite();
            if (signedIn) panel.Children.Add(NewPlan(title => save(() =>
                api.PostAsync("/plan", new { title, targetDate = DateKey(day) }, cancel))));
            panel.Children.Add(error);

            bool empty = true;
            foreach (var item in DayItems(data, day))
            {
                empty = false;
                var complete = signedIn ? Completion(api, item, day, cancel) : null;
                panel.Children.Add(Entry(item, complete == null ? null : new Action(() => save(complete))));
            }
            if (empty)
            {
                var label = Ui.Text(Ui.T("这一天还没有日程", "Nothing scheduled for this day"), 14, "Dim");
                label.HorizontalAlignment = HorizontalAlignment.Center;
                label.Margin = new Thickness(0, 30, 0, 0);
                panel.Children.Add(label);
            }
            return panel;
        }

        private static FrameworkElement Navigation(DateTime day, Action<DateTime> showDay)
        {
            var nav = Ui.Row();
            var previous = Ui.Icon("back", 17, "Ink");
            var next = Ui.Icon("back", 17, "Ink");
            next.LayoutTransform = new ScaleTransform(-1, 1);
            nav.Children.Add(Ui.Action(Ui.T("前一天", "Previous day"), previous, () => showDay(day.AddDays(-1))));
            string today = Ui.T("今天", "Today");
            var reset = Ui.Action(today, today, () => showDay(DateTime.Today));
            reset.Background = Ui.ColorOf(day == DateTime.Today ? "Tint" : "Pad");
            reset.Foreground = Ui.ColorOf("Accent");
            nav.Children.Add(reset);
            nav.Children.Add(Ui.Action(Ui.T("后一天", "Next day"), next, () => showDay(day.AddDays(1))));
            var culture = CultureInfo.GetCultureInfo(Ui.T("zh-CN", "en-US"));
            string format = day.Year == DateTime.Today.Year ? Ui.T("M月d日 ddd", "ddd, MMM d") : Ui.T("yyyy年M月d日", "MMM d, yyyy");
            var row = Ui.Pair(Ui.Text(day.ToString(format, culture), 17, "Ink", true), nav);
            row.Margin = new Thickness(0, 0, 0, 10);
            return row;
        }

        private static FrameworkElement NewPlan(Action<string> add)
        {
            var input = new TextBox { MaxLength = 100 };
            string label = Ui.T("新计划标题", "New plan title");
            AutomationProperties.SetName(input, label);
            var hint = Ui.Text(label, 13, "Dim");
            hint.Margin = new Thickness(10, 0, 0, 0);
            hint.IsHitTestVisible = false;
            var field = new Grid();
            field.Children.Add(input);
            field.Children.Add(hint);
            string caption = Ui.T("添加计划", "Add plan");
            var button = Ui.Action(caption, caption, () => add(input.Text.Trim()));
            button.Margin = new Thickness(8, 0, 0, 0);
            button.Background = Ui.ColorOf("Accent");
            button.Foreground = Ui.ColorOf("Paper");
            button.IsEnabled = false;
            input.TextChanged += delegate {
                hint.Visibility = input.Text.Length == 0 ? Visibility.Visible : Visibility.Collapsed;
                button.IsEnabled = !string.IsNullOrWhiteSpace(input.Text);
            };
            input.KeyDown += delegate(object sender, KeyEventArgs e) {
                if (e.Key != Key.Enter) return;
                e.Handled = true;
                if (button.IsEnabled) add(input.Text.Trim());
            };
            var row = Ui.Pair(field, button);
            row.Margin = new Thickness(0, 0, 0, 10);
            return row;
        }

        private static Func<Task<object>> Completion(IDesktopApi api, object item, DateTime day, CancellationToken cancel)
        {
            long id;
            if (IsDone(item) || Flag(item, "shared") || Flag(item, "readOnly")
                || Data.Text(item, "date") != DateKey(day)
                || !long.TryParse(Data.Text(item, "id"), NumberStyles.None, CultureInfo.InvariantCulture, out id)
                || id <= 0) return null;
            switch (Data.Text(item, "kind"))
            {
                case "PLAN":
                    if (Data.Text(item, "status") != "ACTIVE") return null;
                    return () => api.PutAsync("/plan/" + id, new { status = "DONE" }, cancel);
                case "PLAN_TASK":
                    return () => api.PutAsync("/plan/task/" + id, new { done = 1 }, cancel);
                // TASK denotes a repeating reminder here, independent of bounty tasks.
                case "TASK":
                    return () => api.PostAsync("/reminder/" + id + "/toggle-done?date=" + DateKey(day), null, cancel);
                case "REMINDER":
                    return () => api.PostAsync("/reminder/" + id + "/toggle-done", null, cancel);
                default: return null;
            }
        }

        private static FrameworkElement Entry(object item, Action complete)
        {
            bool done = IsDone(item);
            var row = new DockPanel { Margin = new Thickness(0, 9, 0, 9) };
            string time = Data.Text(item, "time");
            var clock = Ui.Text(string.IsNullOrEmpty(time) ? Ui.T("全天", "All day") : time.Substring(0, Math.Min(5, time.Length)),
                                13, done ? "Dim" : "Accent", true);
            clock.Width = 58;
            row.Children.Add(clock);
            string title = Data.Text(item, "title");
            FrameworkElement action = null;
            if (done) action = Ui.Caption("check", Ui.T("已完成", "Done"), "Dim");
            else if (complete != null)
            {
                string text = Ui.T("完成", "Done");
                var button = Ui.Action(text + " " + title, text, complete);
                button.Background = Ui.ColorOf("Tint");
                button.Foreground = Ui.ColorOf("Accent");
                action = button;
            }
            if (action != null)
            {
                DockPanel.SetDock(action, Dock.Right);
                action.Margin = new Thickness(8, 0, 0, 0);
                action.VerticalAlignment = VerticalAlignment.Center;
                row.Children.Add(action);
            }
            var details = new StackPanel();
            var name = Ui.Text(title, 14, done ? "Dim" : "Ink", !done);
            name.TextWrapping = TextWrapping.Wrap;
            details.Children.Add(name);
            string kind = KindLabel(Data.Text(item, "kind"));
            if (Flag(item, "shared")) kind += Ui.T(" · 分享只读", " · Shared, read-only");
            details.Children.Add(Ui.Text(kind, 12, "Dim"));
            row.Children.Add(details);
            return new Border { Child = row, BorderBrush = Ui.ColorOf("Line"), BorderThickness = new Thickness(0, 1, 0, 0) };
        }

        private static string KindLabel(string kind)
        {
            switch (kind)
            {
                case "PLAN": return Ui.T("计划", "Plan");
                case "PLAN_TASK": return Ui.T("子任务", "Subtask");
                case "REMINDER": return Ui.T("提醒", "Reminder");
                case "TASK": return Ui.T("循环提醒", "Recurring reminder");
                case "ANNIVERSARY": return Ui.T("纪念日", "Anniversary");
                case "LOAN": return Ui.T("贷款还款", "Loan repayment");
                case "FINANCE": return Ui.T("理财到期", "Investment maturity");
                case "ITEM_EXPIRY": return Ui.T("食材到期", "Ingredient expiry");
                default: return Ui.T("日程", "Event");
            }
        }
    }
}
