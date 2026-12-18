using System;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shell;
using System.Windows.Threading;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.Wpf;

namespace Ihomy.DesktopPet
{
    internal sealed class PageView
    {
        private readonly Preferences prefs;
        private readonly Rect workArea;
        private readonly Rect? remembered;
        private readonly Action<string> openUrl;
        private readonly Action<bool> onAuth;
        private readonly Action<Rect> onClosed;
        private readonly DispatcherTimer authTimer = new DispatcherTimer();
        private readonly Window window = new Window();
        private readonly WebView2 web = new WebView2();
        private readonly TextBlock title = Ui.Text("", 15, "Ink", true);
        private readonly ContentControl iconHost = new ContentControl {
            VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 8, 0)
        };
        private Button backButton, reloadButton;
        private bool initializing, ready, failed, closedWindow;
        private bool loadedOnce, authBusy;
        private bool? lastAuth;
        private string currentRoute;
        private Uri pendingUri, currentTarget;
        private Rect? closingBounds;

        internal PageView(Preferences prefs, Window owner, Rect workArea, Rect? remembered,
                          Action<string> openUrl, Action<bool> onAuth, Action<Rect> onClosed)
        {
            this.prefs = prefs;
            this.workArea = workArea;
            this.remembered = remembered;
            this.openUrl = openUrl;
            this.onAuth = onAuth;
            this.onClosed = onClosed;
            authTimer.Interval = TimeSpan.FromMilliseconds(700);
            authTimer.Tick += delegate { PollAuth(); };
            window.Title = "ihomy";
            window.Owner = owner;
            window.Topmost = true;
            window.ShowInTaskbar = true;
            window.WindowStyle = WindowStyle.None;
            window.ResizeMode = ResizeMode.CanResize;
            window.WindowStartupLocation = WindowStartupLocation.Manual;
            window.Background = Ui.ColorOf("Paper");
            window.FontFamily = new FontFamily("Segoe UI, Microsoft YaHei UI");
            window.FontSize = 14;
            window.UseLayoutRounding = true;
            window.SnapsToDevicePixels = true;
            window.Icon = Ui.WindowIcon();
            WindowChrome.SetWindowChrome(window, new WindowChrome {
                CaptionHeight = 0, ResizeBorderThickness = new Thickness(6),
                GlassFrameThickness = new Thickness(0), CornerRadius = new CornerRadius(0),
                UseAeroCaptionButtons = false
            });

            var region = new DockPanel { Background = Ui.ColorOf("Paper") };
            var header = BuildHeader();
            DockPanel.SetDock(header, Dock.Top);
            region.Children.Add(header);
            region.Children.Add(web);
            window.Content = new Border {
                BorderBrush = Ui.ColorOf("Line"), BorderThickness = new Thickness(1), Child = region
            };
            window.Loaded += delegate { Start(); };
            window.Closing += delegate {
                closingBounds = window.WindowState == WindowState.Normal
                    ? new Rect(window.Left, window.Top, window.Width, window.Height)
                    : window.RestoreBounds;
            };
            window.Closed += Closed;
        }

        internal static Rect StartBounds(Rect work)
        {
            double width = Math.Min(1120, Math.Max(420, work.Width * .72));
            double height = Math.Min(760, Math.Max(360, work.Height * .78));
            width = Math.Max(1, Math.Min(width, work.Width));
            height = Math.Max(1, Math.Min(height, work.Height));
            return new Rect(work.Left + (work.Width - width) * .5,
                            work.Top + (work.Height - height) * .5, width, height);
        }

        internal static Rect Fit(Rect bounds, Rect work)
        {
            double width = Math.Max(work.Width > 0 ? Math.Min(420, work.Width) : 1,
                Math.Min(Math.Max(1, bounds.Width), work.Width));
            double height = Math.Max(work.Height > 0 ? Math.Min(320, work.Height) : 1,
                Math.Min(Math.Max(1, bounds.Height), work.Height));
            double left = Math.Max(work.Left, Math.Min(bounds.Left, work.Right - width));
            double top = Math.Max(work.Top, Math.Min(bounds.Top, work.Bottom - height));
            return new Rect(left, top, width, height);
        }

        private Border BuildHeader()
        {
            title.VerticalAlignment = VerticalAlignment.Center;
            title.TextTrimming = TextTrimming.CharacterEllipsis;
            var left = Ui.Row();
            left.Children.Add(iconHost);
            left.Children.Add(title);
            backButton = ToolButton(Ui.T("后退", "Back"), "back", delegate {
                if (ready && web.CoreWebView2 != null && web.CoreWebView2.CanGoBack) web.CoreWebView2.GoBack();
            });
            reloadButton = ToolButton(Ui.T("刷新", "Reload"), "reload", delegate {
                if (ready && web.CoreWebView2 != null) web.CoreWebView2.Reload();
            });
            var external = ToolButton(Ui.T("在浏览器中打开", "Open in browser"), "external", OpenCurrentInBrowser);
            var minimize = ToolButton(Ui.T("最小化", "Minimize"), "min", delegate {
                window.WindowState = WindowState.Minimized;
            });
            var close = ToolButton(Ui.T("关闭", "Close"), "close", delegate { window.Close(); });
            var buttons = Ui.Row();
            buttons.Children.Add(backButton);
            buttons.Children.Add(reloadButton);
            buttons.Children.Add(external);
            buttons.Children.Add(minimize);
            buttons.Children.Add(close);
            var row = new DockPanel { LastChildFill = true };
            DockPanel.SetDock(buttons, Dock.Right);
            row.Children.Add(buttons);
            row.Children.Add(left);
            var header = new Border {
                Background = Ui.ColorOf("Paper"), BorderBrush = Ui.ColorOf("Line"),
                BorderThickness = new Thickness(0, 0, 0, 1), Padding = new Thickness(14, 8, 8, 8),
                Cursor = Cursors.SizeAll, Child = row
            };
            Ui.DragWindow(header);
            UpdateButtons();
            return header;
        }

        private static Button ToolButton(string label, string icon, Action click)
        {
            var button = Ui.Action(label, Ui.Icon(icon, 18, "Ink"), click);
            button.Padding = new Thickness(8, 6, 8, 6);
            button.Margin = new Thickness(2, 0, 0, 0);
            button.ToolTip = label;
            button.Focusable = false;
            return button;
        }

        internal void Close()
        {
            if (!closedWindow) window.Close();
        }

        internal void Go(string route)
        {
            if (closedWindow) return;
            var shortcut = Preferences.Catalog.FirstOrDefault(item => item.Path == route);
            if (shortcut == null) throw new ArgumentException("Shortcuts");
            currentRoute = route;
            UpdateHeading(Ui.T(shortcut.Label, shortcut.English), shortcut.Path);
            ShowAndNavigate(new Uri(prefs.Link(route)));
        }

        internal void GoLogin()
        {
            if (closedWindow) return;
            currentRoute = null;
            UpdateHeading(Ui.T("登录", "Sign in"), "login");
            ShowAndNavigate(new Uri(prefs.LoginLink()));
        }

        private void ShowAndNavigate(Uri target)
        {
            currentTarget = target;
            if (ready && web.CoreWebView2 != null) web.CoreWebView2.Navigate(target.AbsoluteUri);
            else pendingUri = target;
            if (!window.IsVisible)
            {
                Rect bounds = remembered.HasValue ? Fit(remembered.Value, workArea) : StartBounds(workArea);
                window.MinWidth = Math.Min(420, workArea.Width);
                window.MinHeight = Math.Min(320, workArea.Height);
                window.Left = bounds.Left;
                window.Top = bounds.Top;
                window.Width = bounds.Width;
                window.Height = bounds.Height;
                window.Show();
            }
            else if (window.WindowState == WindowState.Minimized)
            {
                window.WindowState = WindowState.Normal;
            }
            window.Activate();
        }

        private void UpdateHeading(string label, string iconKey)
        {
            iconHost.Content = Ui.Icon(iconKey, 18, "Accent");
            title.Text = label;
            window.Title = label + " · ihomy";
        }

        private async void Start()
        {
            if (initializing || ready || failed || closedWindow) return;
            initializing = true;
            try
            {
                string folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    "ihomy", "DesktopPet", "WebView2");
                Directory.CreateDirectory(folder);
                CoreWebView2Environment environment = await CoreWebView2Environment.CreateAsync(null, folder, null);
                if (closedWindow) return;
                await web.EnsureCoreWebView2Async(environment);
                if (closedWindow) return;
                CoreWebView2 core = web.CoreWebView2;
                if (core == null)
                {
                    Fail();
                    return;
                }
                core.Settings.IsStatusBarEnabled = false;
                core.Settings.AreDevToolsEnabled = false;
                core.SourceChanged += OnSourceChanged;
                core.NavigationStarting += delegate { loadedOnce = false; };
                core.NavigationCompleted += OnNavigationCompleted;
                core.NewWindowRequested += OnNewWindowRequested;
                try { await core.AddScriptToExecuteOnDocumentCreatedAsync(EmbedScript); }
                catch (Exception) { }
                if (closedWindow) return;
                ready = true;
                authTimer.Start();
                UpdateButtons();
                Uri target = pendingUri;
                pendingUri = null;
                if (target != null) core.Navigate(target.AbsoluteUri);
            }
            catch (Exception)
            {
                failed = true;
                Fail();
            }
            finally
            {
                initializing = false;
            }
        }

        private void Fail()
        {
            if (closedWindow) return;
            string url = currentTarget == null ? null : currentTarget.AbsoluteUri;
            closedWindow = true;
            window.Close();
            if (!string.IsNullOrEmpty(url) && openUrl != null) openUrl(url);
        }

        private void Closed(object sender, EventArgs e)
        {
            closedWindow = true;
            authTimer.Stop();
            try { web.Dispose(); } catch (Exception) { }
            if (onClosed != null)
            {
                Rect bounds = closingBounds.HasValue ? closingBounds.Value : window.RestoreBounds;
                if (bounds.IsEmpty || bounds.Width <= 0 || bounds.Height <= 0)
                    bounds = new Rect(window.Left, window.Top, window.Width, window.Height);
                onClosed(bounds);
            }
        }

        private void OnSourceChanged(object sender, CoreWebView2SourceChangedEventArgs e)
        {
            UpdateButtons();
            if (!ready || web.CoreWebView2 == null) return;
            Uri uri;
            if (!Uri.TryCreate(web.CoreWebView2.Source, UriKind.Absolute, out uri)) return;
            string path = uri.AbsolutePath;
            if (path.Length > 1 && path.EndsWith("/", StringComparison.Ordinal)) path = path.TrimEnd('/');
            if (path == "/login")
            {
                currentRoute = null;
                UpdateHeading(Ui.T("登录", "Sign in"), "login");
                return;
            }
            var shortcut = Preferences.Catalog.FirstOrDefault(item => item.Path == path);
            if (shortcut != null)
            {
                currentRoute = shortcut.Path;
                UpdateHeading(Ui.T(shortcut.Label, shortcut.English), shortcut.Path);
            }
        }

        private void OnNavigationCompleted(object sender, CoreWebView2NavigationCompletedEventArgs e)
        {
            UpdateButtons();
            if (!e.IsSuccess) return;
            loadedOnce = true;
            PollAuth();
        }

        private async void PollAuth()
        {
            if (authBusy || !ready || !loadedOnce || closedWindow || web.CoreWebView2 == null) return;
            authBusy = true;
            try
            {
                string result = await web.CoreWebView2.ExecuteScriptAsync(
                    "(function(){try{return !!localStorage.getItem('token');}catch(e){return false;}})()");
                if (closedWindow) return;
                bool logged = result != null && result.IndexOf("true", StringComparison.OrdinalIgnoreCase) >= 0;
                if (!lastAuth.HasValue || lastAuth.Value != logged)
                {
                    lastAuth = logged;
                    if (onAuth != null) onAuth(logged);
                }
            }
            catch (Exception) { }
            finally
            {
                authBusy = false;
            }
        }

        private void OnNewWindowRequested(object sender, CoreWebView2NewWindowRequestedEventArgs e)
        {
            e.Handled = true;
            Uri target;
            if (!Uri.TryCreate(e.Uri, UriKind.Absolute, out target)) return;
            bool http = string.Equals(target.Scheme, Uri.UriSchemeHttp, StringComparison.OrdinalIgnoreCase)
                || string.Equals(target.Scheme, Uri.UriSchemeHttps, StringComparison.OrdinalIgnoreCase);
            if (!http) return;
            if (SameSite(target) && ready && web.CoreWebView2 != null) web.CoreWebView2.Navigate(target.AbsoluteUri);
            else if (openUrl != null) openUrl(target.AbsoluteUri);
        }

        private bool SameSite(Uri target)
        {
            try
            {
                Uri site = new Uri(prefs.Site);
                return string.Equals(target.GetLeftPart(UriPartial.Authority),
                    site.GetLeftPart(UriPartial.Authority), StringComparison.OrdinalIgnoreCase);
            }
            catch (UriFormatException)
            {
                return false;
            }
        }

        private void UpdateButtons()
        {
            bool coreReady = ready && web.CoreWebView2 != null;
            if (backButton != null) backButton.IsEnabled = coreReady && web.CoreWebView2.CanGoBack;
            if (reloadButton != null) reloadButton.IsEnabled = coreReady;
        }

        private void OpenCurrentInBrowser()
        {
            string url = null;
            if (ready && web.CoreWebView2 != null) url = web.CoreWebView2.Source;
            if (string.IsNullOrEmpty(url) || url == "about:blank")
                url = currentTarget == null ? null : currentTarget.AbsoluteUri;
            if (!string.IsNullOrEmpty(url) && openUrl != null) openUrl(url);
        }

        // Hide the ihomy shell and ambient floating layers so a shortcut shows only its own page.
        private const string EmbedScript = @"
(function () {
  var css = `
html.ihomy-pet-embed .sun-light-layer,
html.ihomy-pet-embed .site-footer,
html.ihomy-pet-embed .gc-weatherbg,
html.ihomy-pet-embed .window-desk,
html.ihomy-pet-embed .paw-trail,
html.ihomy-pet-embed .garden-note,
html.ihomy-pet-embed .last-doing-float,
html.ihomy-pet-embed .chat-float-ball,
html.ihomy-pet-embed .chat-float-panel,
html.ihomy-pet-embed .chat-float-sheet,
html.ihomy-pet-embed .chat-float-bubble,
html.ihomy-pet-embed .back-to-top,
html.ihomy-pet-embed .install-prompt,
html.ihomy-pet-embed .web-update,
html.ihomy-pet-embed .gc-drag-ghost,
html.ihomy-pet-embed .music-player,
html.ihomy-pet-embed .window-player,
html.ihomy-pet-embed .child-lock,
html.ihomy-pet-embed .morning-overlay,
html.ihomy-pet-embed .ss,
html.ihomy-pet-embed .door-sign,
html.ihomy-pet-embed .gc-topbar .gc-brand,
html.ihomy-pet-embed .gc-topbar .gc-back,
html.ihomy-pet-embed .gc-topbar .gc-ctl,
html.ihomy-pet-embed .gc-side,
html.ihomy-pet-embed .app-sidebar,
html.ihomy-pet-embed .window-rail,
html.ihomy-pet-embed .window-top,
html.ihomy-pet-embed .mobile-header,
html.ihomy-pet-embed .mobile-tabbar,
html.ihomy-pet-embed .mobile-game-chrome { display: none !important; }
html.ihomy-pet-embed .gc-wrap {
  max-width: none !important; margin: 0 !important; padding: 0 !important; height: 100vh !important;
}
html.ihomy-pet-embed .gc-studio {
  border: 0 !important; border-radius: 0 !important; box-shadow: none !important; background: var(--color-bg) !important;
}
html.ihomy-pet-embed .gc-app { display: block !important; height: 100% !important; }
html.ihomy-pet-embed .gc-topbar {
  height: auto !important; min-height: 0 !important; margin: 0 !important; padding: 0 !important;
}
html.ihomy-pet-embed .gc-topbar:not(:has(.gc-pin > *)) { display: none !important; }
html.ihomy-pet-embed .gc-pin {
  height: auto !important; padding: 8px 12px 0 !important; box-sizing: border-box !important;
}
html.ihomy-pet-embed .gc-main {
  box-sizing: border-box !important; height: 100% !important; padding: 14px 16px !important;
}
html.ihomy-pet-embed .gc-main > .page {
  max-width: none !important; width: 100% !important; margin: 0 !important; padding: 0 !important;
}
html.ihomy-pet-embed .gc-main > .home-page { min-height: 0 !important; }
html.ihomy-pet-embed .gc-main > .gc-home { max-width: none !important; }
html.ihomy-pet-embed .gc-main .login-page { min-height: 100% !important; }
html.ihomy-pet-embed .app-main { min-height: 100vh !important; margin-left: 0 !important; }
html.ihomy-pet-embed .app-main > .page { max-width: none !important; }
html.ihomy-pet-embed .window-shell { display: block !important; min-height: 100vh !important; }
html.ihomy-pet-embed .window-content { width: 100% !important; }
html.ihomy-pet-embed .mobile-layout { min-height: 100vh !important; }
html.ihomy-pet-embed .mobile-sub-content { padding: 0 !important; min-height: 100vh !important; }
html.ihomy-pet-embed .mobile-tab-content { padding-bottom: 0 !important; min-height: 100vh !important; }
html.ihomy-pet-embed .chat-box { height: calc(100vh - 36px) !important; min-height: 0 !important; }
html.ihomy-pet-embed.theme-warm .chat-page {
  height: 100% !important; max-width: none !important; margin: 0 !important; padding: 0 !important;
}
html.ihomy-pet-embed.theme-warm .chat-box { height: 100% !important; }
`;
  function apply() {
    var root = document.documentElement;
    if (!root) return;
    root.classList.add(""ihomy-pet-embed"");
    if (document.getElementById(""ihomy-pet-embed-style"")) return;
    var style = document.createElement(""style"");
    style.id = ""ihomy-pet-embed-style"";
    style.textContent = css;
    (document.head || root).appendChild(style);
  }
  apply();
  if (document.readyState === ""loading"") document.addEventListener(""DOMContentLoaded"", apply);
})();";
    }
}
