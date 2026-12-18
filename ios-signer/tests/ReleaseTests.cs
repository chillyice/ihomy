using System;

namespace IhomySigner
{
    internal static class ReleaseTests
    {
        public static void Run()
        {
            const string item = @"{'name':'ihomy-ios-V18.10-7-resign','expired':false,'expires_at':'2027-01-01T00:00:00Z',
                'workflow_run':{'id':50239370882,'head_sha':'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
                'head_branch':'codex/ios-ipa','repository_id':11,'head_repository_id':11}}";
            const string run = @"{'id':50239370882,'run_number':7,'head_sha':'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
                'head_branch':'codex/ios-ipa','repository':{'full_name':'chillyice/ihomy'},'head_repository':{'full_name':'chillyice/ihomy'},
                'event':'push','status':'completed','conclusion':'success','path':'.github/workflows/ios-ipa.yml@refs/heads/codex/ios-ipa',
                'html_url':'https://example.invalid/'}";
            var now = new DateTimeOffset(2026, 12, 18, 0, 0, 0, TimeSpan.Zero);
            int calls = 0;
            Releases Check(string version, string list, string result)
            {
                calls = 0;
                return Releases.Find(version, now, path =>
                {
                    calls++;
                    if (path == "artifacts?per_page=30") return ("{'artifacts':[" + list + "]}").Replace('\'', '"');
                    if (path == "runs/50239370882") return result.Replace('\'', '"');
                    throw new Exception("意外的构建检查路径");
                });
            }
            var update = Check("18.2", item.Replace("18.10", "18.3") + "," + item, run);
            if (update?.Version != "18.10" || update.Url != "https://github.com/chillyice/ihomy/actions/runs/50239370882")
                throw new Exception("未选中最高版本或未固定仓库链接");
            if (Check("V18.10", item, run) != null || calls != 1) throw new Exception("同版本重复提示");
            if (Check("18.2", item.Replace("false", "true") + "," + item.Replace("2027", "2025") + "," +
                item.Replace("head_repository_id':11", "head_repository_id':12"), run) != null || calls != 1)
                throw new Exception("过期或外仓产物未排除");
            if (Check("18.2", string.Join(",", item, item, item, item), run.Replace("success", "failure")) != null || calls != 4)
                throw new Exception("失败产物或重试上限异常");
            if (Check("18.2", item, run.Replace("ios-ipa.yml", "other.yml")) != null ||
                Check("18.2", item, run.Replace("push", "pull_request")) != null ||
                Check("18.2", item, run.Replace("chillyice/", "other/")) != null)
                throw new Exception("不可信构建未排除");
        }
    }
}
