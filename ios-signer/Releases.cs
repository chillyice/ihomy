using System;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using Json = System.Collections.Generic.IDictionary<string, object>;

namespace IhomySigner
{
    // 与 frontend/src/utils/appUpdate.js 保持同一套分支、产物和构建来源校验。
    internal sealed class Releases
    {
        public string Url, Version;
        const string Repo = "chillyice/ihomy";
        const string Workflow = ".github/workflows/ios-ipa.yml";
        static readonly Regex Name = new Regex(@"\Aihomy-ios-V([0-9]{1,4}\.[0-9]{1,4})-([1-9][0-9]*)-(?:resign|unsigned)\z");

        public static Releases Check(string version)
        {
            using (var deadline = new CancellationTokenSource(10000))
            using (var client = new HttpClient(new HttpClientHandler {
                AllowAutoRedirect = false, UseCookies = false, UseDefaultCredentials = false
            }))
            {
                client.BaseAddress = new Uri("https://api.github.com/repos/" + Repo + "/actions/");
                client.DefaultRequestHeaders.UserAgent.ParseAdd("ihomy-ios-signer");
                client.MaxResponseContentBufferSize = 2 * 1024 * 1024;
                return Find(version, DateTimeOffset.UtcNow, path =>
                {
                    using (var response = client.GetAsync(path, deadline.Token).GetAwaiter().GetResult())
                    {
                        if (response.StatusCode != HttpStatusCode.OK) throw new IOException("无法获取 GitHub 构建信息。");
                        return response.Content.ReadAsStringAsync().GetAwaiter().GetResult();
                    }
                });
            }
        }

        static object Get(Json json, string key) => json != null && json.TryGetValue(key, out var value) ? value : null;
        static string Text(Json json, string key) => Get(json, key) as string ?? "";
        static long Number(Json json, string key)
        {
            var value = Get(json, key);
            return value is int i ? i : value is long l && l <= 9007199254740991L ? l : 0L;
        }

        internal static Releases Find(string version, DateTimeOffset now, Func<string, string> fetch)
        {
            var current = Regex.Match((version ?? "").Trim(), @"\A[Vv]?([0-9]+\.[0-9]+)\z");
            if (!System.Version.TryParse(current.Groups[1].Value, out var installed)) return null;
            var parser = new JavaScriptSerializer();
            Json Read(string path) => parser.DeserializeObject(fetch(path)) as Json;
            var artifacts = Get(Read("artifacts?per_page=30"), "artifacts") as object[];
            if (artifacts == null) throw new InvalidDataException("构建信息格式无效。");
            var candidates = artifacts.OfType<Json>().Select(a =>
            {
                var name = Name.Match(Text(a, "name"));
                var source = Get(a, "workflow_run") as Json;
                var branch = Text(source, "head_branch");
                var sha = Text(source, "head_sha");
                var id = Number(source, "id");
                var repo = Number(source, "repository_id");
                if (!name.Success || !long.TryParse(name.Groups[2].Value, out var number) ||
                    !Equals(Get(a, "expired"), false) ||
                    !DateTimeOffset.TryParse(Text(a, "expires_at"), CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var expiry) ||
                    expiry <= now || id <= 0 || repo <= 0 || repo != Number(source, "head_repository_id") ||
                    (branch != "main" && branch != "codex/ios-ipa") || !Regex.IsMatch(sha, @"\A[a-f0-9]{40}\z")) return null;
                return new { Version = new System.Version(name.Groups[1].Value), number, id, branch, sha };
            }).Where(x => x != null && x.Version > installed).OrderByDescending(x => x.Version).ThenByDescending(x => x.number);

            foreach (var item in candidates.Take(3))
            {
                var run = Read("runs/" + item.id);
                var path = Text(run, "path");
                if (Number(run, "id") != item.id || Number(run, "run_number") != item.number ||
                    Text(run, "head_branch") != item.branch || Text(run, "head_sha") != item.sha ||
                    Text(Get(run, "repository") as Json, "full_name") != Repo ||
                    Text(Get(run, "head_repository") as Json, "full_name") != Repo ||
                    Text(run, "event") != "push" || Text(run, "status") != "completed" || Text(run, "conclusion") != "success" ||
                    (path != Workflow && path != Workflow + "@" + item.branch && path != Workflow + "@refs/heads/" + item.branch)) continue;
                return new Releases { Version = item.Version.ToString(), Url = "https://github.com/" + Repo + "/actions/runs/" + item.id };
            }
            return null;
        }
    }
}
