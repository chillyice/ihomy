using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Security.Authentication;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Web.Script.Serialization;

namespace Ihomy.DesktopPet
{
    internal interface IDesktopApi
    {
        bool SignedIn { get; }
        bool MustChangePassword { get; }
        string UserId { get; }
        string DisplayName { get; }
        Task<object> GetAsync(string path, CancellationToken cancel);
        Task<object> PostAsync(string path, object body, CancellationToken cancel);
        Task<object> PutAsync(string path, object body, CancellationToken cancel);
        Task<object> CaptchaAsync(CancellationToken cancel);
        Task LoginAsync(string username, string password, string captchaKey, string captchaCode, CancellationToken cancel);
        Task ChangePasswordAsync(string oldPassword, string newPassword, CancellationToken cancel);
        Task LogoutAsync();
    }

    internal sealed class DesktopApi : IDesktopApi, IDisposable
    {
        private readonly Uri root;
        private readonly Session.Store store;
        private readonly HttpClient http;
        private readonly object gate = new object();
        private volatile Session current;
        private Task<Session> renewing;
        private int generation;

        public DesktopApi(string site) : this(site, null, Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "ihomy", "DesktopPet")) { }

        internal DesktopApi(string site, HttpMessageHandler handler, string directory)
        {
            Uri uri;
            if (Uri.TryCreate(site, UriKind.Absolute, out uri) && uri.IsWellFormedOriginalString()
                && uri.UserInfo.Length == 0 && uri.AbsolutePath == "/" && uri.Query.Length == 0 && uri.Fragment.Length == 0
                && (uri.Scheme == "https" || (uri.Scheme == "http" && uri.IsLoopback)))
            {
                root = new Uri(uri, "/api/");
                store = new Session.Store(directory, uri.GetLeftPart(UriPartial.Authority));
                current = store.Load();
            }
            http = new HttpClient(handler ?? CreateHandler()) {
                Timeout = TimeSpan.FromSeconds(15), MaxResponseContentBufferSize = 2 * 1024 * 1024
            };
        }

        private HttpClientHandler CreateHandler()
        {
            var handler = new HttpClientHandler {
                AllowAutoRedirect = false, UseCookies = false, UseProxy = root != null && !root.IsLoopback,
                AutomaticDecompression = DecompressionMethods.GZip | DecompressionMethods.Deflate
            };
            // Older Framework defaults can be limited to TLS 1.0 for a standalone csc build.
            if (ServicePointManager.SecurityProtocol != 0 && (ServicePointManager.SecurityProtocol & SecurityProtocolType.Tls12) == 0)
                handler.SslProtocols = SslProtocols.Tls12;
            return handler;
        }

        public bool SignedIn { get { return current != null; } }
        public string UserId { get { var s = current; return s == null ? "" : s.UserId; } }
        public string DisplayName { get { var s = current; return s == null ? "" : s.DisplayName; } }
        public bool MustChangePassword { get { var s = current; return s != null && s.MustChangePassword; } }

        public Task<object> CaptchaAsync(CancellationToken cancel)
        {
            return SendAsync(HttpMethod.Get, "/auth/captcha", null, null, cancel);
        }

        public async Task LoginAsync(string username, string password, string captchaKey, string captchaCode, CancellationToken cancel)
        {
            int revision;
            lock (gate) revision = generation;
            var body = new { email = (username ?? "").Trim(), password, captchaId = captchaKey, captchaCode = (captchaCode ?? "").Trim() };
            object result = await SendAsync(HttpMethod.Post, "/auth/login", body, null, cancel).ConfigureAwait(false);
            cancel.ThrowIfCancellationRequested();
            Install(result, null, revision);
        }

        public async Task ChangePasswordAsync(string oldPassword, string newPassword, CancellationToken cancel)
        {
            int revision;
            Session s;
            lock (gate) { s = current; revision = generation; }
            if (s == null || s.Access == null) throw new Fault(401);
            if (string.IsNullOrWhiteSpace(oldPassword) || string.IsNullOrWhiteSpace(newPassword)
                || newPassword.Length < 6 || newPassword.Length > 30 || oldPassword == newPassword)
                throw new InvalidOperationException(Ui.T("请输入原密码，新密码须为 6 至 30 位且与原密码不同。",
                    "Enter your current password and a different 6–30 character password."));
            try
            {
                var body = new { oldPassword, newPassword };
                object result = await SendAsync(HttpMethod.Put, "/profile/password", body, s.Access, cancel).ConfigureAwait(false);
                Install(result, s, revision);
            }
            catch (Fault error)
            {
                if (error.Code == 401) Forget(s);
                throw;
            }
        }

        public async Task LogoutAsync()
        {
            Session s;
            lock (gate) { s = current; Forget(s); }
            if (s == null) return;
            await SendAsync(HttpMethod.Post, "/auth/logout", new { refreshToken = s.Refresh },
                s.Access, CancellationToken.None).ConfigureAwait(false);
        }

        private void Forget(Session observed)
        {
            lock (gate)
            {
                if (current != observed) return;
                generation++;
                current = null;
                renewing = null;
                if (store != null) store.Save(null);
            }
        }

        private Session Install(object response, Session previous, int revision)
        {
            var next = Session.Parse(response);
            lock (gate)
            {
                if (generation != revision || current != previous || (previous != null && next.UserId != previous.UserId))
                    throw new Fault(401);
                store.Save(next);
                current = next;
                return next;
            }
        }

        public Task<object> GetAsync(string path, CancellationToken cancel)
        {
            return RequestAsync(HttpMethod.Get, path, null, cancel);
        }

        public Task<object> PostAsync(string path, object body, CancellationToken cancel)
        {
            return RequestAsync(HttpMethod.Post, path, body, cancel);
        }

        public Task<object> PutAsync(string path, object body, CancellationToken cancel)
        {
            return RequestAsync(HttpMethod.Put, path, body, cancel);
        }

        private async Task<object> RequestAsync(HttpMethod method, string path, object body, CancellationToken cancel)
        {
            int revision;
            Session s;
            lock (gate) { s = current; revision = generation; }
            if (s == null) throw new Fault(401);
            // Public routes can silently return guest data with an expired token.
            for (int attempt = 0; ; attempt++)
            {
                cancel.ThrowIfCancellationRequested();
                if (s.MustChangePassword) throw new Fault(1010);
                if (attempt > 0 || DateTime.UtcNow >= s.RenewAt)
                    s = await RenewAsync(s, revision, cancel).ConfigureAwait(false);
                if (s.MustChangePassword) throw new Fault(1010);
                try
                {
                    object data = await SendAsync(method, path, body, s.Access, cancel).ConfigureAwait(false);
                    lock (gate) if (generation != revision) throw new Fault(401);
                    return data;
                }
                catch (Fault error)
                {
                    if (error.Code == 401 && attempt == 0) continue;
                    if (error.Code == 401 || error.Code == 1010) Forget(s);
                    throw;
                }
            }
        }

        // Share rotation even when one view is closed. A late 401 for a replaced
        // access token can retry with the current one without another rotation.
        private async Task<Session> RenewAsync(Session observed, int revision, CancellationToken cancel)
        {
            Task<Session> pending;
            lock (gate)
            {
                if (revision != generation || current == null) throw new Fault(401);
                if (observed != current) return current;
                if (renewing == null || renewing.IsCompleted) renewing = RotateAsync(observed, revision);
                pending = renewing;
            }
            if (cancel.CanBeCanceled && !pending.IsCompleted)
            {
                var stopped = new TaskCompletionSource<bool>();
                using (cancel.Register(() => stopped.TrySetResult(true)))
                {
                    await Task.WhenAny(pending, stopped.Task).ConfigureAwait(false);
                    cancel.ThrowIfCancellationRequested();
                }
            }
            return await pending.ConfigureAwait(false);
        }

        private async Task<Session> RotateAsync(Session s, int revision)
        {
            try
            {
                var data = await SendAsync(HttpMethod.Post, "/auth/refresh", new { refreshToken = s.Refresh },
                    null, CancellationToken.None).ConfigureAwait(false);
                return Install(data, s, revision);
            }
            catch (Fault error)
            {
                if (error.Code == 401 || error.Code == 403 || error.Code == 1002 || error.Code == 1010) Forget(s);
                throw;
            }
        }

        private async Task<object> SendAsync(HttpMethod method, string path, object body, string token, CancellationToken cancel)
        {
            cancel.ThrowIfCancellationRequested();
            if (root == null) throw new InvalidOperationException(Ui.T("登录需要 HTTPS 站点或本机回环地址。",
                "Use an HTTPS site or a loopback address to sign in."));
            Uri target;
            if (string.IsNullOrEmpty(path) || path[0] != '/' || path.StartsWith("//", StringComparison.Ordinal)
                || path.Contains("\\") || path.Contains("#") || !Uri.TryCreate(root, "/api" + path, out target)
                || !root.IsBaseOf(target)) throw new Fault(400);
            try
            {
                using (var request = new HttpRequestMessage(method, target))
                {
                    if (token != null) request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
                    var json = new JavaScriptSerializer();
                    if (body != null) request.Content = new StringContent(json.Serialize(body), Encoding.UTF8, "application/json");
                    using (var response = await http.SendAsync(request, cancel).ConfigureAwait(false))
                    {
                        int status = (int)response.StatusCode;
                        if (!response.IsSuccessStatusCode && status != 403) throw new Fault(status);
                        if (response.Content == null) throw new Fault(status == 403 ? status : 0);
                        string text = await response.Content.ReadAsStringAsync().ConfigureAwait(false);
                        var result = json.DeserializeObject(text) as Dictionary<string, object>;
                        object code, data;
                        if (result == null || !result.TryGetValue("code", out code) || !(code is int)) throw new Fault(0);
                        if ((int)code != 0) throw new Fault((int)code);
                        if (!response.IsSuccessStatusCode) throw new Fault(status);
                        return result.TryGetValue("data", out data) ? data : null;
                    }
                }
            }
            catch (Fault) { throw; }
            catch (OperationCanceledException)
            {
                cancel.ThrowIfCancellationRequested();
                throw new Fault(408);
            }
            catch (HttpRequestException) { throw new Fault(503); }
            catch (IOException) { throw new Fault(503); }
            catch (FormatException) { throw new Fault(0); }
            catch (ArgumentException) { throw new Fault(0); }
            catch (InvalidOperationException) { throw new Fault(0); }
        }

        // Never surface remote response text, request URLs, headers or serialization errors in the UI.
        private sealed class Fault : InvalidOperationException
        {
            internal readonly int Code;
            internal Fault(int code) : base(Describe(code)) { Code = code; }
            private static string Describe(int code)
            {
                switch (code)
                {
                    case 0: return Ui.T("站点响应无效，请检查站点地址。", "Invalid response. Check your site URL.");
                    case 400: return Ui.T("请检查填写的内容。", "Please check your input.");
                    case 401: return Ui.T("登录已失效，请重新登录。", "Your session expired. Sign in again.");
                    case 403: return Ui.T("当前账号无权访问。", "This account does not have permission.");
                    case 404: return Ui.T("找不到请求的内容。", "The requested item was not found.");
                    case 408: return Ui.T("请求超时，请稍后重试。", "Request timed out. Try again later.");
                    case 429: return Ui.T("操作过于频繁，请稍后重试。", "Too many requests. Try again later.");
                    case 1002:
                    case 1003: return Ui.T("邮箱或密码不正确。", "Incorrect email or password.");
                    case 1006: return Ui.T("验证码错误或已过期。", "Incorrect or expired verification code.");
                    case 1010: return Ui.T("请先修改登录密码。", "Change your password first.");
                    default: return Ui.T("无法完成请求，请检查网络和站点地址。", "Request failed. Check your connection and site URL.");
                }
            }
        }

        public void Dispose()
        {
            lock (gate) { generation++; current = null; renewing = null; }
            http.Dispose();
        }
    }
}
