using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Web.Script.Serialization;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace Ihomy.DesktopPet
{
    internal static partial class Tests
    {
        private sealed class SampleApi : IDesktopApi
        {
            public bool SignedIn { get; set; }
            public bool MustChangePassword { get; set; }
            public string UserId { get { return "11"; } }
            public string DisplayName { get { return "小满"; } }
            public string Written;
            public bool Slow;
            public readonly TaskCompletionSource<object> Pending = new TaskCompletionSource<object>();
            public CancellationToken Waiting;

            private static Task<object> Json(object data)
            {
                var json = new JavaScriptSerializer();
                return Task.FromResult(json.DeserializeObject(json.Serialize(data)));
            }

            public Task<object> GetAsync(string path, CancellationToken cancel)
            {
                var day = DateTime.Today;
                var now = new { city = "杭州", temp = 12, text = "多云", condition = "cloudy", iconCode = "101" };
                if (path == "/public/weather")
                {
                    if (Slow) { Waiting = cancel; return Pending.Task; }
                    return Json(now);
                }
                if (path == "/public/weather/detail") return Json(new {
                    now, nowFull = new { feelsLike = 11, humidity = 63, windSpeed = 8 },
                    daily = Enumerable.Range(0, 5).Select(i => new {
                        fxDate = day.AddDays(i).ToString("yyyy-MM-dd"), tempMin = 3 + i, tempMax = 13 + i,
                        textDay = new[] { "多云", "晴", "小雨", "阴", "晴" }[i], textNight = i == 2 ? "阴" : "晴"
                    }).ToArray()
                });
                if (path == "/task/list") return Json(new object[] {
                    new { id = 28, title = "给阳台的绿植浇水", status = "IN_PROGRESS", assigneeId = 11,
                        assigneeName = "小满", createdBy = 9, rewardType = "POINTS", rewardPoints = 5 },
                    new { id = 29, title = "取回门口的快递", status = "OPEN", createdBy = 8, creatorName = "爸爸" },
                    new { id = 30, title = "整理周末的照片", status = "REVIEW", createdBy = 11, assigneeName = "小雨" },
                    new { id = 31, title = "收衣服", status = "DONE", createdBy = 11 }
                });
                if (path.StartsWith("/schedule/events?from="))
                {
                    string date = path.Split('=')[1].Substring(0, 10);
                    return Json(new { days = new Dictionary<string, object[]> { { date, new object[] {
                        new { id = 4, title = "给花盆换土", kind = "PLAN", date, time = "09:30:00", status = "ACTIVE" },
                        new { id = 5, title = "接小雨放学", kind = "REMINDER", date, time = "16:30:00" },
                        new { id = 6, title = "全家一起吃晚饭", kind = "PLAN", date, time = "18:30:00", shared = true, status = "ACTIVE" },
                        new { id = 7, title = "预约洗车", kind = "PLAN", date, status = "DONE" }
                    } } } });
                }
                throw new Exception("Unexpected API path " + path);
            }

            public Task<object> PostAsync(string path, object body, CancellationToken cancel)
            {
                Written = path;
                return Task.FromResult<object>(null);
            }

            public Task<object> PutAsync(string path, object body, CancellationToken cancel)
            {
                return PostAsync(path, body, cancel);
            }

            public Task<object> CaptchaAsync(CancellationToken cancel)
            {
                var visual = new DrawingVisual();
                using (var dc = visual.RenderOpen())
                {
                    dc.DrawRectangle(Brushes.AntiqueWhite, null, new Rect(0, 0, 120, 40));
                    dc.DrawText(new FormattedText("6  K  9  T", CultureInfo.InvariantCulture,
                        FlowDirection.LeftToRight, new Typeface("Consolas"), 18, Brushes.DarkOliveGreen, 1.0), new Point(10, 9));
                }
                var target = new RenderTargetBitmap(120, 40, 96, 96, PixelFormats.Pbgra32);
                target.Render(visual);
                var encoder = new PngBitmapEncoder();
                encoder.Frames.Add(BitmapFrame.Create(target));
                using (var file = new MemoryStream())
                {
                    encoder.Save(file);
                    return Json(new { captchaId = "test", image = "data:image/png;base64," + Convert.ToBase64String(file.ToArray()) });
                }
            }

            public Task LoginAsync(string username, string password, string key, string code, CancellationToken cancel)
            {
                Check(username == "test@example.invalid" && password == " test " && key == "test" && code == "6K9T", "Login fields");
                SignedIn = true;
                return Task.FromResult(0);
            }

            public Task ChangePasswordAsync(string oldPassword, string newPassword, CancellationToken cancel)
            {
                MustChangePassword = false;
                return Task.FromResult(0);
            }

            public Task LogoutAsync() { SignedIn = false; return Task.FromResult(0); }
        }

        private static void DesktopPanels(bool dark)
        {
            Ui.Theme(dark);
            var api = new SampleApi();
            var view = new DesktopPanel(api, Preferences.Defaults(), () => { }, () => { });
            string suffix = dark ? "-dark" : "";
            Action<string> render = name => Render(view, "desktop-" + name + suffix, 416, 562);
            view.LoadAsync("/home", DateTime.Today).GetAwaiter().GetResult();
            render("login");
            var fields = Children<TextBox>(view).ToArray();
            fields[0].Text = "test@example.invalid";
            fields[1].Text = "6K9T";
            Children<PasswordBox>(view).Single().Password = " test ";
            Click(view, Ui.T("登录", "Sign in"));
            render("today");
            Check(api.SignedIn && Children<TextBlock>(view).Any(t => t.Text == "接小雨放学"), "Native login and overview");
            Check(!Children<TextBlock>(view).Any(t => t.Text == "预约洗车"), "Completed plan on overview");
            Click(view, Ui.T("日程", "Schedule"));
            render("schedule");
            string done = Ui.T("完成", "Done") + " ";
            Check(!Children<Button>(view).Any(b => AutomationProperties.GetName(b) == done + "全家一起吃晚饭"), "Shared write");
            Click(view, done + "给花盆换土");
            Check(api.Written == "/plan/4", "Complete plan");
            view.UpdateLayout();
            Children<TextBox>(view).Single().Text = "阅读";
            Click(view, Ui.T("添加计划", "Add plan"));
            Check(api.Written == "/plan", "Add plan");
            Click(view, Ui.T("任务", "Tasks"));
            render("tasks");
            Click(view, Ui.T("领取", "Claim"));
            Check(api.Written == "/task/29/claim", "Claim task");
            view.UpdateLayout();
            Click(view, Ui.T("提交完成", "Submit"));
            Check(api.Written == "/task/28/finish", "Submit task");
            Click(view, Ui.T("天气", "Weather"));
            render("weather");
            Check(Children<TextBlock>(view).Any(t => t.Text == "12°C"), "Native forecast");
            Check(WeatherPane.Summary(new Dictionary<string, object> { { "temp", 0 } }).Contains("0°C"), "Zero degrees");
            api.Slow = true;
            Task delayed = view.LoadAsync("/home", DateTime.Today);
            view.UpdateLayout();
            Check(!delayed.IsCompleted && Children<TextBlock>(view).Any(t => t.Text == "接小雨放学"), "Weather blocked today");
            view.LoadAsync("/task", DateTime.Today).GetAwaiter().GetResult();
            Check(api.Waiting.IsCancellationRequested, "Previous tab still active");
            api.Pending.SetResult(null);
            view.UpdateLayout();
            Check(Children<TextBlock>(view).Any(t => t.Text == "整理周末的照片"), "Late reply replaced tab");
            Click(view, Ui.T("退出登录", "Sign out"));
            view.UpdateLayout();
            Check(!api.SignedIn && Children<PasswordBox>(view).Count() == 1, "Logout");
            api.SignedIn = api.MustChangePassword = true;
            view.LoadAsync("/plan", DateTime.Today).GetAwaiter().GetResult();
            view.UpdateLayout();
            Check(Children<PasswordBox>(view).Count() == 3 && !Children<TextBlock>(view).Any(t => t.Text == "接小雨放学"),
                "Require a password change before opening family data");
            view.ClosePanel();
            Check(!typeof(DesktopPanel).Assembly.GetReferencedAssemblies().Any(a => a.Name.Contains("WebView")),
                "Desktop shortcuts must not load a web engine");
        }
    }
}
