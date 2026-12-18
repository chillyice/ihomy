using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Web.Script.Serialization;

namespace Ihomy.DesktopPet
{
    internal static class ApiTests
    {
        private const string Site = "https://pet.example.invalid";
        private static readonly CancellationToken None = CancellationToken.None;

        private sealed class Fake : HttpMessageHandler
        {
            public Func<HttpRequestMessage, string, Task<HttpResponseMessage>> Respond;
            protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancel)
            {
                if (Respond == null) throw new Exception("Unexpected network request");
                var body = request.Content == null ? "" : request.Content.ReadAsStringAsync().GetAwaiter().GetResult();
                return Respond(request, body);
            }
        }

        private static Task<HttpResponseMessage> Reply(object data, int code = 0, int status = 200)
        {
            var json = new JavaScriptSerializer().Serialize(new { code, data, message = "private-error-detail" });
            return Task.FromResult(new HttpResponseMessage((HttpStatusCode)status) {
                Content = new StringContent(json, Encoding.UTF8, "application/json")
            });
        }

        private static object Tokens(string access, string refresh)
        {
            return new { accessToken = access, refreshToken = refresh, expiresIn = 7200,
                user = new { id = 42, username = "reader", nickname = "测试", mustChangePassword = refresh == null } };
        }

        private static void Check(bool success, string message)
        {
            if (!success) throw new Exception(message);
        }

        private static void Rejected(Task task)
        {
            try { task.GetAwaiter().GetResult(); }
            catch (InvalidOperationException e)
            {
                Check(!e.Message.Contains("private-error-detail"), "Remote detail escaped");
                return;
            }
            throw new Exception("Expected API rejection");
        }

        public static void Run()
        {
            var dir = Path.Combine(Path.GetTempPath(), "ihomy-api-" + Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(dir);
            try
            {
                using (var blocked = new DesktopApi("http://remote.invalid", new Fake(), dir))
                    Rejected(blocked.LoginAsync("user", "fake", "test", "code", None));
                using (var local = new DesktopApi("http://127.0.0.1:5173", new Fake {
                    Respond = (request, body) => Reply(new { captchaId = "id" }) }, dir))
                    Check(local.CaptchaAsync(None).Result is Dictionary<string, object>, "Loopback development site");

                var fake = new Fake();
                using (var api = new DesktopApi(Site, fake, dir))
                {
                    fake.Respond = (r, body) => {
                        Check(r.RequestUri.AbsoluteUri == Site + "/api/auth/login" && r.Headers.Authorization == null,
                            "Login location and credentials");
                        Check(body.Contains("\"email\":\"a@example.invalid\"") && body.Contains("\"captchaId\":\"id\"")
                            && body.Contains("\"captchaCode\":\"abcd\""), "Login payload");
                        return Reply(Tokens("restricted", null));
                    };
                    api.LoginAsync(" a@example.invalid ", "fake", "id", "abcd", None).GetAwaiter().GetResult();
                    Check(api.SignedIn && api.MustChangePassword && !Directory.GetFiles(dir).Any(), "Limited session is temporary");
                    fake.Respond = null;
                    Rejected(api.GetAsync("/task/list", None));
                    Rejected(api.ChangePasswordAsync("fake", "short", None));
                    fake.Respond = (r, body) => {
                        Check(r.Method == HttpMethod.Put && r.RequestUri.AbsolutePath == "/api/profile/password"
                            && r.Headers.Authorization.Parameter == "restricted" && body.Contains("newPassword"), "Password request");
                        return Reply(Tokens("access-one", "refresh-one"));
                    };
                    api.ChangePasswordAsync("fake", "second-password", None).GetAwaiter().GetResult();
                    Check(!api.MustChangePassword && api.UserId == "42" && api.DisplayName == "测试", "Full identity");
                    fake.Respond = null;
                    Rejected(api.GetAsync("//remote.invalid", None));
                    Rejected(api.GetAsync("/../not-api", None));
                }
                string path = Directory.GetFiles(dir).Single();
                string disk = Encoding.UTF8.GetString(File.ReadAllBytes(path));
                Check(!disk.Contains("refresh-one") && !disk.Contains("access-one") && !disk.Contains("second-password"), "Encrypted session");
                using (var other = new DesktopApi(Site + ":8443", new Fake(), dir))
                    Check(!other.SignedIn, "Separate origins");

                var failure = new Fake { Respond = (r, body) => {
                    Check(r.RequestUri.AbsolutePath == "/api/auth/refresh", "No guest fallback on a failed refresh");
                    return Reply(null, 503, 503);
                }};
                using (var offline = new DesktopApi(Site, failure, dir))
                {
                    Rejected(offline.GetAsync("/public/weather", None));
                    Check(offline.SignedIn, "A temporary outage should not discard a valid session");
                }

                var waiting = new TaskCompletionSource<HttpResponseMessage>();
                int refreshes = 0;
                fake = new Fake();
                using (var api = new DesktopApi(Site + "/", fake, dir))
                using (var cts = new CancellationTokenSource())
                {
                    Check(api.SignedIn && api.DisplayName == "测试", "Encrypted restore");
                    fake.Respond = (r, body) => {
                        if (r.RequestUri.AbsolutePath == "/api/auth/refresh")
                        {
                            Interlocked.Increment(ref refreshes);
                            Check(r.Headers.Authorization == null && body.Contains("refresh-one"), "Refresh body");
                            return waiting.Task;
                        }
                        Check(r.Headers.Authorization.ToString() == "Bearer access-two", "Guest fallback");
                        return Reply(new[] { "ok" });
                    };
                    var first = api.GetAsync("/task/list", cts.Token);
                    var second = api.GetAsync("/public/weather", None);
                    var third = api.GetAsync("/schedule/events?day=1", None);
                    cts.Cancel();
                    waiting.SetResult(Reply(Tokens("access-two", "refresh-two")).Result);
                    try { first.GetAwaiter().GetResult(); throw new Exception("Expected cancellation"); }
                    catch (OperationCanceledException) { }
                    Check(second.Result is object[] && third.Result is object[] && refreshes == 1, "Single shared refresh");
                    int attempts = 0;
                    fake.Respond = (r, body) => {
                        if (r.RequestUri.AbsolutePath == "/api/auth/refresh")
                        {
                            Check(body.Contains("refresh-two"), "Latest refresh token");
                            return Reply(Tokens("access-three", "refresh-three"));
                        }
                        Check(r.Method == HttpMethod.Post && body.Contains("content"), "Replay method and payload");
                        return ++attempts == 1 ? Reply(null, 401, 401) : Reply(123);
                    };
                    Check((int)api.PostAsync("/task", new { content = "test" }, None).Result == 123 && attempts == 2, "Retry once");
                    fake.Respond = (r, body) => Reply(null, 403);
                    Rejected(api.GetAsync("/task/list", None));
                    Check(api.SignedIn, "Authorization denial did not expire session");
                    fake.Respond = (r, body) => Reply(null, 401);
                    Rejected(api.GetAsync("/task/list", None));
                    Check(!api.SignedIn && !File.Exists(path), "Expired refresh clears the session");
                    fake.Respond = (r, body) => Reply(Tokens("again", "refresh-again"));
                    api.LoginAsync("a@example.invalid", "fake", "id", "abcd", None).GetAwaiter().GetResult();
                    fake.Respond = (r, body) => {
                        Check(!api.SignedIn && r.RequestUri.AbsolutePath == "/api/auth/logout"
                            && r.Headers.Authorization.Parameter == "again" && body.Contains("refresh-again"), "Logout revokes both tokens");
                        return Reply(null);
                    };
                    api.LogoutAsync().GetAwaiter().GetResult();
                    Check(!api.SignedIn && !File.Exists(path), "Logout clears the session");
                }

                var delayed = new TaskCompletionSource<HttpResponseMessage>();
                using (var seed = new DesktopApi(Site, new Fake { Respond = (r, body) => Reply(Tokens("old", "late-refresh")) }, dir))
                    seed.LoginAsync("a@example.invalid", "fake", "id", "abcd", None).GetAwaiter().GetResult();
                fake = new Fake { Respond = (r, body) => r.RequestUri.AbsolutePath == "/api/auth/refresh"
                    ? delayed.Task : Reply(null) };
                using (var api = new DesktopApi(Site, fake, dir))
                {
                    var inFlight = api.GetAsync("/public/weather", None);
                    api.LogoutAsync().GetAwaiter().GetResult();
                    delayed.SetResult(Reply(Tokens("late", "late-replacement")).Result);
                    Rejected(inFlight);
                    Check(!api.SignedIn && !File.Exists(path), "A late refresh cannot undo logout");
                }
            }
            finally
            {
                foreach (string file in Directory.GetFiles(dir)) File.Delete(file);
                Directory.Delete(dir);
            }
        }
    }
}
