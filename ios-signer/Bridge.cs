using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading.Tasks;

namespace IhomySigner
{
    // Docker Desktop 只接本机 Linux 引擎。账号凭据和签名材料只交给 xtool 的专用卷。
    public sealed class Bridge
    {
        private const string Image = "python@sha256:9534e5a8e315485d4061ed659af0fd78a284c015f9b73661b41d6bab25604534";
        private const string Endpoint = "npipe:////./pipe/dockerDesktopLinuxEngine";
        private const string DeviceId = @"(?:[0-9a-fA-F]{8}-[0-9a-fA-F]{16}|[0-9a-fA-F]{40})";
        private const string EngineError = "请确认 Docker Desktop 的 Linux 引擎已运行，且已安装所需镜像。";
        private static readonly string Docker = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
            @"Docker\Docker\resources\bin\docker.exe");
        private static readonly Dictionary<string, string> Tools = new Dictionary<string, string> {
            {"xtool.AppImage","285a85fc34e6a94ede307269fb646e93cf288e9cf1c02a6bc4780b75e2bbb47d"},
            {"libcom-err2.deb","bd43e020b8fed399db3eebf098111f10fba4c436fff99ccad72cc7e27c9764ec"},
            {"zip.deb","35b7ee1f2afbced2c356d5f7486ff5a05a961628fe7c7f08c582b6b2843e6489"},
            {"unzip.deb","fc11f8736bdec6fc46a6864f75bce0c8206a790df37dbcab5ddb25b1bf0f58f0"}
        };
        private readonly string toolsDir;
        public Bridge(string toolsDir) { this.toolsDir = toolsDir; }

        private sealed class Reply
        {
            public int Code;
            public string Text;
        }

        // 无 cmd / PowerShell 插值；每个参数都独立传给 docker.exe。
        private static string Quote(string arg)
        {
            return "\"" + Regex.Replace(arg, @"(\\*)(""|$)", m =>
                new string('\\', m.Groups[1].Length * 2) + (m.Groups[2].Length == 0 ? "" : "\\\"")) + "\"";
        }

        private static Reply Run(IEnumerable<string> args, int seconds, string container = null,
                                 bool interactive = false, string device = null)
        {
            // 登录时由 GUI 父进程直接创建 docker.exe 控制台，不能重定向其输入、密码或验证码。
            var psi = new ProcessStartInfo(Docker, "--context desktop-linux " + string.Join(" ", args.Select(Quote))) {
                WorkingDirectory = Path.GetDirectoryName(Docker),
                UseShellExecute = false, CreateNoWindow = !interactive,
                RedirectStandardError = !interactive, RedirectStandardOutput = !interactive, RedirectStandardInput = !interactive
            };
            if (!interactive) psi.StandardOutputEncoding = psi.StandardErrorEncoding = new UTF8Encoding(false);
            using (var proc = Process.Start(psi))
            {
                Task<string> stdout = null, stderr = null;
                if (!interactive)
                {
                    stdout = proc.StandardOutput.ReadToEndAsync();
                    stderr = proc.StandardError.ReadToEndAsync();
                    if (device != null)
                    {
                        byte[] line = Encoding.ASCII.GetBytes(device + "\n");
                        proc.StandardInput.BaseStream.Write(line, 0, line.Length);
                    }
                    proc.StandardInput.Close();
                }
                if (!proc.WaitForExit(seconds * 1000) ||
                    (!interactive && !Task.WaitAll(new Task[] { stdout, stderr }, 5000)))
                {
                    try { proc.Kill(); } catch { }
                    if (container != null)
                    {
                        try { Run(new[] { "stop", "--time", "3", container }, 10); } catch { }
                    }
                    return new Reply { Code = 124, Text = "" };
                }
                return new Reply { Code = proc.ExitCode, Text = interactive ? "" : stdout.Result + "\n" + stderr.Result };
            }
        }

        private static bool ValidVolume(string volume)
        {
            return volume != null && Regex.IsMatch(volume, @"\Aihomy-xtool-(?:personal-v1|[0-9a-f]{32})\z");
        }

        private static void LocalOnly()
        {
            var r = Run(new[] { "context", "inspect", "--format", "{{.Endpoints.docker.Host}}", "desktop-linux" }, 14);
            if (r.Code != 0 || r.Text.Trim() != Endpoint) throw new InvalidOperationException(EngineError);
        }

        private static bool VolumeExists(string volume)
        {
            var result = Run(new[] { "volume", "ls", "--format", "{{.Name}}", "--filter", "name=^" + volume + "$" }, 15);
            if (result.Code != 0) throw new InvalidOperationException(EngineError);
            return result.Text.Split('\r','\n').Contains(volume);
        }

        private static string Bind(string source, string target)
        {
            if (string.IsNullOrEmpty(source) || source.IndexOfAny(new[] {',','\n','\r','"'}) >= 0
                || !Regex.IsMatch(source, @"\A[A-Za-z]:[\\/]") || !File.Exists(source))
                throw new InvalidOperationException("请检查签名工具和安装包所在的本机路径。");
            return "type=bind,source=" + Path.GetFullPath(source) + ",target=" + target + ",readonly";
        }

        private const string Setup = @"set -eu
umask 077
cd /tmp
cp /tools/xtool.AppImage ./start
for f in /tools/*.deb; do cp ""$f"" .; done
";
        private const string Extract = @"chmod 700 ./start
./start --appimage-extract >/dev/null
for f in ./*.deb; do dpkg-deb --extract ""$f"" /tmp/deps; done
export PATH=""/tmp/deps/usr/bin:$PATH""
export LD_LIBRARY_PATH=/tmp/squashfs-root/usr/lib:/tmp/deps/usr/lib/x86_64-linux-gnu
";
        private const string Connect = @"addr=$(python -IB -c ""import socket; print(socket.gethostbyname('host.docker.internal'))"")
export USBMUXD_SOCKET_ADDRESS=""$addr:27015""
";

        private enum Mode { Scan, Install, Status, Login }
        private Reply Execute(Mode mode, bool usb = false, string volume = null, string device = null,
                              string ipa = null, string hash = null)
        {
            string tag = "ihomy-signer-" + Guid.NewGuid().ToString("N");
            var cmd = new List<string> {
                "run","--rm","--name",tag,"--pull=never","--read-only","--cap-drop=ALL","--log-driver=none",
                "--security-opt","no-new-privileges","--hostname","ihomy-xtool","-w","/tmp",
                "--tmpfs","/tmp:rw,exec,nosuid,nodev,size=1024m","-e","HOME=/root","-e","LANG=C.UTF-8"
            };
            var sh = new StringBuilder(Setup);
            foreach (var pair in Tools)
            {
                cmd.Add("--mount");
                cmd.Add(Bind(Path.Combine(toolsDir, pair.Key), "/tools/" + pair.Key));
                // 先复制到隔离临时目录，再校验执行，避免检查后发生替换。
                string name = pair.Key == "xtool.AppImage" ? "start" : pair.Key;
                sh.Append("echo '").Append(pair.Value).Append("  ").Append(name)
                    .Append("' | sha256sum --check --status || exit 81\n");
            }
            sh.Append(Extract);
            if (mode == Mode.Scan || mode == Mode.Install) sh.Append(Connect);
            if (mode == Mode.Scan)
                cmd.AddRange(new[] { "--tmpfs", "/root:rw,nosuid,nodev,size=16m" });
            else
            {
                if (!ValidVolume(volume)) throw new InvalidOperationException("账户配置无效。");
                cmd.AddRange(new[] { "--mount","type=volume,source=" + volume + ",target=/root,volume-nocopy" +
                    (mode == Mode.Status ? ",readonly" : "") });
            }
            const string xtool = "/tmp/squashfs-root/AppRun";
            string link = usb ? "--usb" : "--network";
            int wait;
            switch (mode)
            {
                case Mode.Scan:
                    sh.Append("exec timeout -k 3 35 " + xtool + " devices " + link + " --no-wait");
                    wait = 68;
                    break;
                case Mode.Install:
                    cmd.AddRange(new[] { "-i","--mount",Bind(ipa, "/input.ipa") });
                    // 设备 ID 通过管道传递，不放进宿主机命令行。不交互，撤证确认只送一次 no。
                    sh.Append("IFS= read -r target\ncp /input.ipa /tmp/ihomy.ipa\n")
                        .Append("echo '").Append(hash).Append("  ihomy.ipa' | sha256sum --check --status || exit 82\n")
                        .Append("printf 'no\\n' | timeout -k 5 300 " + xtool + " install " + link + " --udid \"$target\" /tmp/ihomy.ipa");
                    wait = 355;
                    break;
                case Mode.Status:
                    cmd.AddRange(new[] { "--network", "none" });
                    sh.Append("status=$(" + xtool + " auth status)\ncase \"$status\" in 'Logged in.'*) exit 0;; 'Logged out'*) exit 84;; *) exit 85;; esac");
                    wait = 60;
                    break;
                default:
                    cmd.Add("-it");
                    sh.Append("exec timeout -k 5 600 " + xtool + " auth login --mode password");
                    wait = 660;
                    break;
            }
            cmd.AddRange(new[] { Image, "sh", "-ec", sh.ToString().Replace("\r", "") });
            return Run(cmd, wait, tag, mode == Mode.Login, device);
        }

        public static List<FoundDevice> ParseDevices(string text, bool usb)
        {
            var list = new List<FoundDevice>();
            string link = usb ? "usb" : "network";
            var pattern = new Regex(@"^(.*?) \[" + link + @"\]:\s*(" + DeviceId + @")\s*$", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant);
            foreach (var line in (text ?? "").Split('\n','\r'))
            {
                var match = pattern.Match(line);
                if (!match.Success) continue;
                string udid = match.Groups[2].Value;
                if (list.Any(d => string.Equals(d.Udid, udid, StringComparison.OrdinalIgnoreCase))) continue;
                string name = Regex.Replace(match.Groups[1].Value, @"[\p{Cc}\p{Cf}]", "").Trim();
                list.Add(new FoundDevice { Udid = udid, Name = name == "" ? "iPhone" : name, Usb = usb });
            }
            return list;
        }

        public List<FoundDevice> Discover()
        {
            try
            {
                LocalOnly();
                var scans = new[] { false, true }.Select(usb => Task.Run(() => {
                    try
                    {
                        var r = Execute(Mode.Scan, usb);
                        return r.Code == 0 ? ParseDevices(r.Text, usb) : null;
                    }
                    catch { return null; }
                })).ToArray();
                Task.WaitAll(scans);
                if (scans.All(t => t.Result == null)) throw new InvalidOperationException();
                return scans.Where(t => t.Result != null).SelectMany(t => t.Result).ToList();
            }
            catch { throw new InvalidOperationException("设备检测失败，请检查 Docker Desktop、签名工具和 Apple 移动设备服务。"); }
        }

        public bool IsLoggedIn(string volume)
        {
            try
            {
                LocalOnly();
                if (!ValidVolume(volume) || !VolumeExists(volume)) return false;
                var r = Execute(Mode.Status, volume: volume);
                if (r.Code == 84) return false;
                if (r.Code != 0) throw new InvalidOperationException();
                return true;
            }
            catch { throw new InvalidOperationException("无法检查登录状态，请检查 Docker Desktop 和签名工具。"); }
        }

        public bool Login(string volume)
        {
            try
            {
                LocalOnly();
                if (!ValidVolume(volume)) return false;
                return Execute(Mode.Login, volume: volume).Code == 0 && IsLoggedIn(volume);
            }
            catch { throw new InvalidOperationException("无法打开登录窗口，请检查 Docker Desktop 和签名工具。"); }
        }

        private static SignResult Fail(string message, bool manual = false, bool account = false)
        {
            return new SignResult { Message = message, NeedsAction = manual || account, AccountBlocked = account };
        }

        public static SignResult ParseInstall(string text, int exitCode)
        {
            var low = (text ?? "").ToLowerInvariant();
            if (low.Contains("certificates must be revoked") || low.Contains("certificates will be revoked"))
                return Fail("已拒绝撤销现有证书，请核对登录账户与证书。", account: true);
            if (exitCode == 0 && low.Contains("successfully installed!"))
                return new SignResult { Success = true, Message = "签名安装成功" };
            if (exitCode == 81 || exitCode == 82) return Fail("签名工具或安装包校验失败，请检查文件。", true);
            if (low.Contains("http 502") || low.Contains("bad gateway") || low.Contains("http 503") || low.Contains("http 504"))
                return Fail("签名服务暂时不可用，请稍后重试。");
            if (low.Contains("http 429") || low.Contains("too many requests")) return Fail("请求过于频繁，请稍后重试。");
            if (low.Contains("logged out") || low.Contains("log in") || low.Contains("not logged") || low.Contains("unauthorized") ||
                low.Contains("credentials are missing") || low.Contains("session has expired") || low.Contains("not authenticated") ||
                low.Contains("session expired") || low.Contains("http 401") || low.Contains("http 403"))
                return Fail("登录已失效或权限不足，请重新登录并核对团队。", account: true);
            if (low.Contains("unlock your device") || low.Contains("device is locked") || low.Contains("passcode"))
                return Fail("请解锁 iPhone 后重试。");
            if (low.Contains("tap 'trust'") || low.Contains("pairingfailed")) return Fail("请用数据线连接并在手机上信任此电脑。", true);
            if (exitCode == 124 || exitCode == 137) return Fail("连接超时，请保持手机解锁并检查连接。");
            if (low.Contains("certificate") || low.Contains("team id") || low.Contains("teamid") || low.Contains("no team"))
                return Fail("签名账户或证书异常，请检查个人团队。", account: true);
            if (low.Contains("profile") || low.Contains("entitlement") || low.Contains("app id limit"))
                return Fail("描述文件、账户配额或权限异常，请手动检查。", true);
            if (low.Contains("network") || low.Contains("connection") || low.Contains("timed out") || low.Contains("muxerror") ||
                low.Contains("device not found") || low.Contains("offline") || low.Contains("deadlineexceeded"))
                return Fail("连接中断，请检查网络和手机连接。");
            if (exitCode == 125) return Fail(EngineError);
            return Fail("安装未完成，请检查登录、设备信任与签名环境。", true);
        }

        public SignResult Install(string volume, string udid, bool usb, string ipa, string sha256)
        {
            if (!ValidVolume(volume)) return Fail("签名账户配置无效。", account: true);
            if (!Regex.IsMatch(udid ?? "", @"\A" + DeviceId + @"\z") ||
                !Regex.IsMatch(sha256 ?? "", @"\A[0-9a-f]{64}\z") || !File.Exists(ipa))
                return Fail("设备或安装包配置无效，请重新选择。", true);
            try
            {
                if (!IsLoggedIn(volume)) return Fail("请先登录该签名账户。", account: true);
                var r = Execute(Mode.Install, usb, volume, udid, ipa, sha256);
                return ParseInstall(r.Text, r.Code);
            }
            catch { return Fail("签名环境不可用，请检查 Docker Desktop 和本地依赖。"); }
        }
    }
}
