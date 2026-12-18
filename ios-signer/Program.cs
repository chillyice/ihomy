using System;
using System.IO;
using System.Linq;
using System.Diagnostics;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Windows;
using Microsoft.Win32;

namespace IhomySigner
{
    internal static class Program
    {
        public const string Title = "ihomy iOS 签名管理器";
        const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        const string StartupName = "ihomy iOS Signer";
        public static readonly string Root = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"ihomy","ios-signer");
        public static readonly Store State = new Store(Path.Combine(Root, "settings.dat"));
        public static readonly Bridge Tool = new Bridge(Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "xtool-1.25.0"));
        public static readonly string Version = Assembly.GetExecutingAssembly().GetCustomAttribute<AssemblyInformationalVersionAttribute>().InformationalVersion;
        public static bool AutoStart
        {
            get {
                using (var key = Registry.CurrentUser.OpenSubKey(RunKey))
                    return key?.GetValue(StartupName) as string == StartupCommand;
            }
            set {
                using (var key = Registry.CurrentUser.CreateSubKey(RunKey))
                {
                    if (value) key.SetValue(StartupName, StartupCommand);
                    else key.DeleteValue(StartupName, false);
                }
            }
        }
        static string StartupCommand => "\"" + Assembly.GetExecutingAssembly().Location + "\" --tray";

        public static string Digest(string value)
        {
            using (var hash = SHA256.Create())
                return BitConverter.ToString(hash.ComputeHash(Encoding.UTF8.GetBytes(value.Trim().ToLowerInvariant()))).Replace("-", "").ToLowerInvariant();
        }

        public static string KeepPackage(string file, PackageInfo package)
        {
            var dir = Path.Combine(Root, "Packages");
            Directory.CreateDirectory(dir);
            var target = Path.Combine(dir, package.Hash + ".ipa");
            if (File.Exists(target))
            {
                try { if (PackageInfo.Read(target).Hash == package.Hash) return target; }
                catch (InvalidDataException) { }
            }
            var tmp = Path.Combine(dir, Guid.NewGuid().ToString("N") + ".ipa");
            try
            {
                File.Copy(file, tmp);
                if (PackageInfo.Read(tmp).Hash != package.Hash) throw new InvalidDataException();
                if (File.Exists(target)) File.Replace(tmp, target, null);
                else File.Move(tmp, target);
            }
            finally { if (File.Exists(tmp)) File.Delete(tmp); }
            return target;
        }

        // 安装时仅导入已确认过的设备，不执行登录、签名或部署。
        static int Setup(string[] args)
        {
            if (args.Length != 5 || File.Exists(Path.Combine(Root,"settings.dat"))) return 2;
            var pkg = PackageInfo.Read(args[1]);
            if (pkg.Hash != args[2] || !pkg.HealthKit) return 3;
            var phone = Tool.Discover().SingleOrDefault(x => x.Usb && Digest(x.Udid) == args[3]);
            if (phone == null) return 4;
            var installed = DateTimeOffset.FromUnixTimeSeconds(long.Parse(args[4])).UtcDateTime;
            if (installed > DateTime.UtcNow || installed < DateTime.UtcNow.AddDays(-1)) return 5;
            var s = new Settings { AutoEnabled = true, IpaHash = pkg.Hash, IpaPath = KeepPackage(args[1], pkg) };
            var a = new Account { Name = "我的账户", Volume = Account.LegacyVolume };
            Policy.AddAccount(s, a);
            Policy.Bind(s, new Phone {
                Name = "我的 iPhone", Udid = phone.Udid, AccountId = a.Id,
                Auto = true, LastSuccess = installed, LastMessage = "已关联本次手动安装，日期由本人确认。"
            });
            State.Save(s);
            AutoStart = true;
            return 0;
        }

        [STAThread]
        public static int Main(string[] args)
        {
            bool first;
            using (var gate = new Mutex(true, @"Local\ihomy-sign-manager-1", out first))
            using (var signal = new EventWaitHandle(false, EventResetMode.AutoReset, @"Local\ihomy-sign-manager-open-1"))
            {
                if (!first)
                {
                    if (args.Length == 0) signal.Set();
                    return args.Length > 0 && args[0]=="--setup" ? 9 : 0;
                }
                bool setup = args.Length > 0 && args[0] == "--setup";
                try
                {
                    if (setup) return Setup(args);
                    var state = State.Load();
                    var app = new Application { ShutdownMode = ShutdownMode.OnExplicitShutdown };
                    var window = new Manager(state);
                    app.MainWindow = window;
                    var reg = ThreadPool.RegisterWaitForSingleObject(signal,(o,t) =>
                        app.Dispatcher.BeginInvoke(new Action(window.Restore)),null, Timeout.Infinite,false);
                    window.Start(args.Contains("--tray"));
                    int code = app.Run();
                    reg.Unregister(null);
                    return code;
                }
                catch (Exception ex)
                {
                    if (!setup) MessageBox.Show("启动或运行失败，现有配置已保留。请检查本机权限与依赖。\n" + ex.GetType().Name,Title);
                    return 10;
                }
            }
        }
    }
}
