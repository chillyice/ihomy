using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shell;

namespace Ihomy.DesktopPet
{
    internal sealed class DesktopWindow : Window
    {
        private readonly DesktopPanel panel;
        internal Rect LastBounds { get; private set; }

        internal DesktopWindow(IDesktopApi api, Preferences prefs, Rect work, Rect? remembered)
        {
            var bounds = Fit(remembered ?? StartBounds(work), work);
            WindowStartupLocation = WindowStartupLocation.Manual;
            MinWidth = Math.Min(360, bounds.Width);
            MinHeight = Math.Min(340, bounds.Height);
            Left = bounds.X;
            Top = bounds.Y;
            Width = bounds.Width;
            Height = bounds.Height;
            Title = Ui.T("ihomy 桌面版", "ihomy Desktop");
            WindowStyle = WindowStyle.None;
            ResizeMode = ResizeMode.CanResize;
            Topmost = ShowInTaskbar = true;
            Background = Ui.ColorOf("Paper");
            FontFamily = new FontFamily("Segoe UI, Microsoft YaHei UI");
            UseLayoutRounding = SnapsToDevicePixels = true;
            Icon = Ui.WindowIcon();
            WindowChrome.SetWindowChrome(this, new WindowChrome {
                CaptionHeight = 0, ResizeBorderThickness = new Thickness(6),
                GlassFrameThickness = new Thickness(0), UseAeroCaptionButtons = false
            });
            panel = new DesktopPanel(api, prefs, () => WindowState = WindowState.Minimized, Close);
            Content = panel;
            PreviewKeyDown += delegate(object sender, KeyEventArgs e) {
                if (e.Key == Key.Escape) { e.Handled = true; Close(); }
            };
            Closing += delegate {
                LastBounds = WindowState == WindowState.Normal ? new Rect(Left, Top, Width, Height) : RestoreBounds;
                panel.ClosePanel();
            };
        }

        internal void Open(string route)
        {
            if (WindowState == WindowState.Minimized) WindowState = WindowState.Normal;
            if (!IsVisible) Show();
            Activate();
            panel.Navigate(route);
        }

        internal static Rect StartBounds(Rect work)
        {
            double w = Math.Min(416, work.Width), h = Math.Min(562, work.Height);
            return new Rect(work.X + (work.Width - w) / 2, work.Y + (work.Height - h) / 2, w, h);
        }

        internal static Rect Fit(Rect bounds, Rect work)
        {
            double w = Math.Min(work.Width, Math.Max(360, bounds.Width));
            double h = Math.Min(work.Height, Math.Max(340, bounds.Height));
            return new Rect(Math.Max(work.Left, Math.Min(work.Right - w, bounds.Left)),
                Math.Max(work.Top, Math.Min(work.Bottom - h, bounds.Top)), w, h);
        }
    }

    // Only the active pane owns requests. A late reply cannot replace another tab.
    internal sealed class DesktopPanel : Border
    {
        private readonly IDesktopApi api;
        private readonly Preferences prefs;
        private readonly ScrollViewer scroll = new ScrollViewer {
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, Focusable = false
        };
        private readonly TextBlock account = Ui.Text("", 13, "Dim");
        private readonly UniformGrid tabs = new UniformGrid { Rows = 1 };
        private readonly Button reload, signOut;
        private CancellationTokenSource active;
        private string current;
        private DateTime selectedDay;
        private bool signingOut, closed;

        internal DesktopPanel(IDesktopApi api, Preferences prefs, Action minimize, Action close)
        {
            this.api = api;
            this.prefs = prefs;
            Background = Ui.ColorOf("Paper");
            BorderBrush = Ui.ColorOf("Line");
            BorderThickness = new Thickness(1);
            System.Windows.Documents.TextElement.SetFontFamily(this, new FontFamily("Segoe UI, Microsoft YaHei UI"));
            var layout = new DockPanel();
            var controls = Ui.Row();
            reload = Tool("reload", Ui.T("刷新", "Refresh"), Reload);
            signOut = Tool("login", Ui.T("退出登录", "Sign out"), Logout);
            ((Viewbox)signOut.Content).LayoutTransform = new ScaleTransform(-1, 1);
            controls.Children.Add(reload);
            controls.Children.Add(signOut);
            controls.Children.Add(Tool("min", Ui.T("最小化", "Minimize"), minimize));
            controls.Children.Add(Tool("close", Ui.T("关闭", "Close"), close));
            var brand = Ui.Text("ihomy", 18, "Accent", true);
            brand.Margin = new Thickness(0, 0, 12, 0);
            account.TextTrimming = TextTrimming.CharacterEllipsis;
            var identity = new DockPanel();
            identity.Children.Add(brand);
            identity.Children.Add(account);
            var header = Ui.Pair(identity, controls);
            header.Background = Brushes.Transparent;
            header.Margin = new Thickness(19, 9, 10, 7);
            Ui.DragWindow(header);
            DockPanel.SetDock(header, Dock.Top);
            layout.Children.Add(header);
            var nav = new Border { Child = tabs, Padding = new Thickness(9, 7, 9, 8),
                BorderBrush = Ui.ColorOf("Line"), BorderThickness = new Thickness(0, 1, 0, 0) };
            DockPanel.SetDock(nav, Dock.Bottom);
            layout.Children.Add(nav);
            nav.SetBinding(VisibilityProperty, new System.Windows.Data.Binding("Visibility") { Source = tabs });
            foreach (var item in Preferences.Catalog)
            {
                string label = Ui.T(item.Label, item.English);
                var b = Ui.Action(label, null, () => Navigate(item.Path));
                b.Tag = item;
                b.Margin = new Thickness(2, 0, 2, 0);
                b.Padding = new Thickness(0, 5, 0, 5);
                tabs.Children.Add(b);
            }
            layout.Children.Add(scroll);
            Child = layout;
        }

        private static Button Tool(string icon, string label, Action click)
        {
            var b = Ui.Action(label, Ui.Icon(icon, 16, "Dim"), click);
            b.ToolTip = label;
            return b;
        }

        internal void ClosePanel() { closed = true; Stop(); }

        private void Stop()
        {
            if (active == null) return;
            active.Cancel();
            active.Dispose();
            active = null;
        }

        private void UpdateHeader(bool signedIn)
        {
            account.Text = api.SignedIn ? api.DisplayName : Ui.T("桌面版", "Desktop");
            account.ToolTip = account.Text;
            signOut.Visibility = api.SignedIn ? Visibility.Visible : Visibility.Collapsed;
            reload.Visibility = tabs.Visibility = signedIn ? Visibility.Visible : Visibility.Collapsed;
            if (!signedIn) return;
            foreach (Button button in tabs.Children)
            {
                var item = (Shortcut)button.Tag;
                bool selected = item.Path == current;
                string color = selected ? "Accent" : "Dim";
                button.Background = selected ? Ui.ColorOf("Tint") : Brushes.Transparent;
                var icon = new StackPanel();
                icon.Children.Add(Ui.Icon(item.Path, 18, color));
                var label = Ui.Text(Ui.T(item.Label, item.English), 12, color, selected);
                label.HorizontalAlignment = HorizontalAlignment.Center;
                label.Margin = new Thickness(0, 3, 0, 0);
                icon.Children.Add(label);
                button.Content = icon;
            }
        }

        private async void Logout()
        {
            if (signingOut) return;
            Stop();
            signingOut = true;
            IsEnabled = false;
            ShowContent(Ui.Text(Ui.T("正在退出…", "Signing out…")));
            string warning = null;
            try { await api.LogoutAsync(); }
            catch (Exception)
            {
                warning = Ui.T("退出未能完全确认，请检查网络和本机存储权限。", "Could not confirm sign-out. Check network and storage permissions.");
            }
            signingOut = false;
            IsEnabled = true;
            if (closed) return;
            Navigate("/home");
            if (warning != null)
            {
                account.Text = warning;
                account.ToolTip = warning;
            }
        }

        internal async void Navigate(string route)
        {
            await LoadAsync(route, DateTime.Today);
        }

        private async void SelectDay(DateTime day)
        {
            await LoadAsync("/plan", day);
        }

        private void ShowContent(FrameworkElement view)
        {
            scroll.Content = new Border { Padding = new Thickness(20, 6, 20, 16), Child = view };
            scroll.ScrollToTop();
        }

        internal async Task LoadAsync(string route, DateTime day)
        {
            if (closed || signingOut) return;
            Stop();
            active = new CancellationTokenSource();
            var cancel = active.Token;
            current = route;
            selectedDay = day;
            bool ready = api.SignedIn && !api.MustChangePassword;
            UpdateHeader(ready);
            try
            {
                if (!ready)
                {
                    var auth = new SignInPane(api, prefs, () => Navigate(route), cancel);
                    ShowContent(auth);
                    await auth.StartAsync();
                    return;
                }
                ShowContent(Ui.Text(Ui.T("正在同步…", "Syncing…"), 14, "Dim"));
                FrameworkElement result;
                switch (route)
                {
                    case "/plan":
                        result = await SchedulePane.LoadAsync(api, day, SelectDay, cancel);
                        break;
                    case "/task":
                        result = await TaskPane.LoadAsync(api, () => Navigate("/task"), cancel);
                        break;
                    case "/weather":
                        result = await WeatherPane.LoadAsync(api, cancel);
                        break;
                    default:
                        var today = new TodayPane(api, prefs, Navigate);
                        ShowContent(today);
                        await today.LoadAsync(cancel);
                        result = null;
                        break;
                }
                if (cancel.IsCancellationRequested) return;
                if (!api.SignedIn || api.MustChangePassword) { Navigate(route); return; }
                if (result != null) ShowContent(result);
            }
            catch (Exception ex)
            {
                if (cancel.IsCancellationRequested) return;
                if (ready && (!api.SignedIn || api.MustChangePassword)) { Navigate(route); return; }
                var box = new StackPanel { Margin = new Thickness(0, 26, 0, 0) };
                var error = Ui.Text(ex.Message, 14, "Alert");
                error.TextWrapping = TextWrapping.Wrap;
                box.Children.Add(error);
                var label = Ui.T("重试", "Retry");
                var retry = Ui.Action(label, Ui.Caption("reload", label, "Accent"), () => Reload());
                retry.HorizontalAlignment = HorizontalAlignment.Left;
                box.Children.Add(retry);
                ShowContent(box);
            }
        }

        private async void Reload() { await LoadAsync(current, selectedDay); }
    }

    internal static class Data
    {
        internal static object Get(object obj, string key)
        {
            object value;
            var fields = obj as IDictionary<string, object>;
            return fields != null && fields.TryGetValue(key, out value) ? value : null;
        }

        internal static string Text(object obj, string key, string fallback = "")
        {
            string value = Convert.ToString(Get(obj, key), CultureInfo.InvariantCulture);
            return string.IsNullOrWhiteSpace(value) ? fallback : value;
        }

        internal static IEnumerable<object> List(object obj)
        {
            return obj as IEnumerable<object> ?? Enumerable.Empty<object>();
        }
    }
}
