using System;
using System.Globalization;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;

namespace Ihomy.DesktopPet
{
    internal sealed class TaskPane : StackPanel
    {
        private readonly IDesktopApi api;
        private readonly Action reload;
        private readonly CancellationToken cancel;
        private readonly object[] items;
        private readonly StackPanel rows = new StackPanel();
        private readonly TextBlock message = Ui.Text("", 13, "Alert");
        private readonly Button toggle;
        private readonly TextBox title = new TextBox { MaxLength = 100 };
        private bool history;

        internal static async Task<FrameworkElement> LoadAsync(IDesktopApi api, Action reload, CancellationToken cancel)
        {
            object response = await api.GetAsync("/task/list", cancel);
            cancel.ThrowIfCancellationRequested();
            return new TaskPane(api, reload, cancel, Data.List(response).ToArray());
        }

        private TaskPane(IDesktopApi api, Action reload, CancellationToken cancel, object[] items)
        {
            this.api = api;
            this.reload = reload;
            this.cancel = cancel;
            this.items = items;
            toggle = Ui.Action("", "", () => { history = !history; RenderList(); });
            Children.Add(Ui.Pair(Ui.Text(Ui.T("家庭任务", "Family tasks"), 21, "Ink", true), toggle));
            var label = Ui.T("发布无奖励任务", "New task without a reward");
            var caption = Ui.Text(label, 13, "Dim");
            caption.Margin = new Thickness(0, 14, 0, 5);
            Children.Add(caption);
            AutomationProperties.SetName(title, label);
            var publish = Ui.T("发布", "Post");
            var post = Ui.Action(publish, publish, async () => {
                string name = title.Text.Trim();
                if (name.Length == 0) { message.Text = Ui.T("请填写任务标题。", "Enter a task title."); return; }
                await WriteAsync("/task", new { title = name, rewardType = "NONE" });
            });
            post.Margin = new Thickness(7, 0, 0, 0);
            post.Width = 66;
            post.Background = Ui.ColorOf("Accent");
            post.Foreground = Ui.ColorOf("Paper");
            Children.Add(Ui.Pair(title, post));
            message.TextWrapping = TextWrapping.Wrap;
            message.Margin = new Thickness(0, 6, 0, 2);
            Children.Add(message);
            Children.Add(rows);
            RenderList();
        }

        internal static bool Active(object item)
        {
            string status = Data.Text(item, "status");
            return status == "OPEN" || status == "IN_PROGRESS" || status == "REVIEW";
        }

        internal static string Status(object item)
        {
            switch (Data.Text(item, "status"))
            {
                case "OPEN": return Ui.T("待领取", "Open");
                case "IN_PROGRESS": return Ui.T("进行中", "In progress");
                case "REVIEW": return Ui.T("待确认", "In review");
                case "DONE": return Ui.T("已完成", "Done");
                case "CANCELLED": return Ui.T("已取消", "Cancelled");
                default: return Ui.T("未知", "Unknown");
            }
        }

        private void RenderList()
        {
            rows.Children.Clear();
            toggle.Content = history ? Ui.T("查看进行中", "Active") : Ui.T("查看已结束", "History");
            toggle.Background = Ui.ColorOf("Pad");
            AutomationProperties.SetName(toggle, (string)toggle.Content);
            var filtered = items.Where(item => Active(item) != history).ToArray();
            if (filtered.Length == 0)
                rows.Children.Add(Ui.Text(history ? Ui.T("还没有已结束的任务", "No past tasks")
                    : Ui.T("暂无进行中的任务", "No active tasks"), 14, "Dim"));
            else Append(filtered, 0);
        }

        private void Append(object[] filtered, int start)
        {
            foreach (var item in filtered.Skip(start).Take(12)) rows.Children.Add(Row(item));
            if (start + 12 >= filtered.Length) return;
            var text = Ui.T("显示更多任务", "Show more");
            Button more = null;
            more = Ui.Action(text, text, () => { rows.Children.Remove(more); Append(filtered, start + 12); });
            rows.Children.Add(more);
        }

        private FrameworkElement Row(object item)
        {
            var box = new StackPanel { Margin = new Thickness(0, 11, 0, 11) };
            string name = Data.Text(item, "title");
            string status = Data.Text(item, "status");
            var heading = Ui.Text(name, 15, "Ink", true);
            heading.TextWrapping = TextWrapping.Wrap;
            var state = Ui.Text(Status(item), 13, "Accent", true);
            state.Margin = new Thickness(10, 0, 0, 0);
            box.Children.Add(Ui.Pair(heading, state));
            string description = Data.Text(item, "description");
            if (description != "") box.Children.Add(Wrap(description));
            string reward = Data.Text(item, "rewardType") == "POINTS"
                ? Data.Text(item, "rewardPoints") + Ui.T(" 积分", " pts") : Data.Text(item, "rewardItem");
            string person = Data.Text(item, "assigneeName");
            string detail = person.Length > 0 ? Ui.T("领取人 ", "Assigned to ") + person
                : Ui.T("发布人 ", "Posted by ") + Data.Text(item, "creatorName");
            if (reward.Length > 0) detail += "  ·  " + reward;
            var info = Wrap(detail);
            string action = null, label = null;
            string user = api.UserId, author = Data.Text(item, "createdBy");
            if (status == "OPEN" && author != "" && author != user)
            { action = "claim"; label = Ui.T("领取", "Claim"); }
            if (status == "IN_PROGRESS" && Data.Text(item, "assigneeId") == user)
            { action = "finish"; label = Ui.T("提交完成", "Submit"); }
            if (status == "REVIEW" && author == user)
            { action = "confirm"; label = Ui.T("确认完成", "Approve"); }
            long id;
            if (action == null || string.IsNullOrEmpty(user) || !long.TryParse(Data.Text(item, "id"),
                NumberStyles.None, CultureInfo.InvariantCulture, out id) || id <= 0)
                box.Children.Add(info);
            else
            {
                var act = Ui.Action(label, label, async () => {
                    if (action == "confirm")
                    {
                        string prompt = Ui.T("确认完成「", "Approve “") + name + Ui.T("」？", "”?");
                        if (reward != "") prompt += "\n" + Ui.T("奖励 ", "Reward  ") + reward;
                        if (MessageBox.Show(Window.GetWindow(this), prompt, label, MessageBoxButton.YesNo,
                            MessageBoxImage.Question, MessageBoxResult.No) != MessageBoxResult.Yes) return;
                    }
                    await WriteAsync("/task/" + id.ToString(CultureInfo.InvariantCulture) + "/" + action, null);
                });
                act.Background = Ui.ColorOf("Tint");
                act.Foreground = Ui.ColorOf("Accent");
                act.Margin = new Thickness(8, 4, 0, 0);
                box.Children.Add(Ui.Pair(info, act));
            }
            return new Border { Child = box, BorderBrush = Ui.ColorOf("Line"), BorderThickness = new Thickness(0, 1, 0, 0) };
        }

        private static TextBlock Wrap(string value)
        {
            var text = Ui.Text(value, 13, "Dim");
            text.TextWrapping = TextWrapping.Wrap;
            text.Margin = new Thickness(0, 4, 0, 0);
            return text;
        }

        private async Task WriteAsync(string path, object body)
        {
            if (!IsEnabled || cancel.IsCancellationRequested) return;
            IsEnabled = false;
            message.Text = "";
            try
            {
                await api.PostAsync(path, body, cancel);
                if (!cancel.IsCancellationRequested) reload();
            }
            catch (Exception ex)
            {
                if (cancel.IsCancellationRequested) return;
                if (!api.SignedIn || api.MustChangePassword) { reload(); return; }
                message.Text = ex.Message;
                message.BringIntoView();
                IsEnabled = true;
            }
        }
    }
}
