using System;
using System.IO;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Media.Imaging;

namespace Ihomy.DesktopPet
{
    internal sealed class SignInPane : StackPanel
    {
        private readonly IDesktopApi api;
        private readonly CancellationToken cancel;
        private readonly Action signedIn;
        private readonly bool changing;
        private readonly TextBox email = new TextBox { MaxLength = 254 };
        private readonly TextBox answer = new TextBox { MaxLength = 12 };
        private readonly PasswordBox password = new PasswordBox();
        private readonly PasswordBox next = new PasswordBox { MaxLength = 30 };
        private readonly PasswordBox repeat = new PasswordBox { MaxLength = 30 };
        private readonly TextBlock error = Ui.Text("", 13, "Alert");
        private readonly Button captcha, submit;
        private readonly string label;
        private string captchaId;
        private bool busy;

        internal SignInPane(IDesktopApi api, Preferences prefs, Action signedIn, CancellationToken cancel)
        {
            this.api = api;
            this.signedIn = signedIn;
            this.cancel = cancel;
            changing = api.MustChangePassword;
            MaxWidth = 390;
            Margin = new Thickness(8, 2, 8, 0);
            var heading = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            heading.Children.Add(Ui.Text(changing ? Ui.T("设置新密码", "Set a new password")
                : Ui.T("登录 ihomy", "Sign in to ihomy"), 24, "Ink", true));
            var host = Ui.Text(new Uri(prefs.Site).Authority, 13, "Dim");
            host.TextTrimming = TextTrimming.CharacterEllipsis;
            host.ToolTip = prefs.Site;
            host.Margin = new Thickness(0, 5, 0, 0);
            heading.Children.Add(host);
            Children.Add(Ui.Pair(heading, Ui.Portrait(prefs)));
            if (!changing) Field(Ui.T("邮箱", "Email"), email);
            Field(changing ? Ui.T("原密码", "Current password") : Ui.T("密码", "Password"), password);
            if (changing)
            {
                Field(Ui.T("新密码（6 至 30 位）", "New password (6–30 characters)"), next);
                Field(Ui.T("确认新密码", "Confirm password"), repeat);
            }
            else
            {
                string refresh = Ui.T("换一张验证码", "New verification image");
                captcha = Ui.Action(refresh, "", async () => await StartAsync());
                captcha.Width = 132;
                captcha.Height = 45;
                captcha.ToolTip = refresh;
                captcha.Padding = new Thickness(1);
                captcha.Margin = new Thickness(9, 0, 0, 0);
                answer.Height = 41;
                string code = Ui.T("验证码", "Verification code");
                AutomationProperties.SetName(answer, code);
                Field(code, Ui.Pair(answer, captcha));
            }
            label = changing ? Ui.T("修改并登录", "Update and sign in") : Ui.T("登录", "Sign in");
            submit = Ui.Action(label, label, async () => await SubmitAsync());
            submit.IsDefault = true;
            submit.Height = 41;
            submit.FontSize = 15;
            submit.Background = Ui.ColorOf("Accent");
            submit.Foreground = Ui.ColorOf("Paper");
            submit.Margin = new Thickness(0, 21, 0, 8);
            Children.Add(submit);
            error.TextWrapping = TextWrapping.Wrap;
            Children.Add(error);
            var note = Ui.Text(Ui.T("登录状态在本机加密保存，密码不会写入磁盘。",
                "Your session is encrypted on this PC. Your password is never saved."), 12, "Dim");
            note.Margin = new Thickness(0, 7, 0, 0);
            note.TextWrapping = TextWrapping.Wrap;
            Children.Add(note);
        }

        private void Field(string name, FrameworkElement control)
        {
            var text = Ui.Text(name, 13, "Dim", true);
            text.Margin = new Thickness(0, 11, 0, 5);
            Children.Add(text);
            AutomationProperties.SetName(control, name);
            Children.Add(control);
        }

        internal async Task StartAsync()
        {
            if (changing || busy || cancel.IsCancellationRequested) return;
            error.Text = "";
            await RefreshAsync();
        }

        private async Task RefreshAsync()
        {
            captchaId = null;
            answer.Clear();
            captcha.Content = Ui.T("获取中…", "Loading…");
            captcha.IsEnabled = submit.IsEnabled = false;
            try
            {
                var response = await api.CaptchaAsync(cancel);
                if (cancel.IsCancellationRequested) return;
                string encoded = Data.Text(response, "image");
                const string prefix = "data:image/png;base64,";
                if (!encoded.StartsWith(prefix, StringComparison.OrdinalIgnoreCase) || encoded.Length > 256000)
                    throw new InvalidDataException(Ui.T("验证码格式有误，请重试。", "Retry the verification image."));
                var bitmap = new BitmapImage();
                using (var stream = new MemoryStream(Convert.FromBase64String(encoded.Substring(prefix.Length))))
                {
                    bitmap.BeginInit();
                    bitmap.CacheOption = BitmapCacheOption.OnLoad;
                    bitmap.DecodePixelWidth = 120;
                    bitmap.StreamSource = stream;
                    bitmap.EndInit();
                    bitmap.Freeze();
                }
                captcha.Content = new Image { Source = bitmap, Width = 120, Height = 40 };
                captchaId = Data.Text(response, "captchaId");
                if (captchaId.Length == 0) throw new InvalidDataException(Ui.T("请重新获取验证码。", "Retry the verification image."));
            }
            catch (Exception ex)
            {
                if (cancel.IsCancellationRequested) return;
                error.Text = ex.Message;
                captcha.Content = Ui.T("重新获取", "Retry");
            }
            finally
            {
                captcha.IsEnabled = true;
                submit.IsEnabled = !string.IsNullOrEmpty(captchaId);
            }
        }

        private async Task SubmitAsync()
        {
            if (busy || cancel.IsCancellationRequested) return;
            if (string.IsNullOrEmpty(password.Password) || (!changing &&
                (string.IsNullOrWhiteSpace(email.Text) || string.IsNullOrWhiteSpace(answer.Text))))
            {
                error.Text = changing ? Ui.T("请输入原密码。", "Enter your current password.")
                    : Ui.T("请填写邮箱、密码和验证码。", "Enter your email, password and verification code.");
                return;
            }
            if (changing && (next.Password.Length < 6 || next.Password == password.Password || next.Password != repeat.Password))
            {
                error.Text = Ui.T("请两次输入相同的新密码，至少 6 位，且与原密码不同。",
                    "Enter a different password of at least 6 characters and confirm it.");
                return;
            }
            busy = true;
            IsEnabled = false;
            error.Text = "";
            submit.Content = Ui.T("登录中…", "Signing in…");
            try
            {
                if (changing) await api.ChangePasswordAsync(password.Password, next.Password, cancel);
                else await api.LoginAsync(email.Text.Trim(), password.Password, captchaId, answer.Text.Trim(), cancel);
                password.Clear();
                next.Clear();
                repeat.Clear();
                if (!cancel.IsCancellationRequested) signedIn();
            }
            catch (Exception ex)
            {
                if (cancel.IsCancellationRequested) return;
                if (changing && !api.MustChangePassword) { signedIn(); return; }
                error.Text = ex.Message;
            }
            finally
            {
                busy = false;
                IsEnabled = true;
                submit.Content = label;
            }
            if (!changing && !cancel.IsCancellationRequested && error.Text.Length > 0) await RefreshAsync();
        }
    }
}
