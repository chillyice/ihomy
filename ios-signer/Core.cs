using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Runtime.Serialization;
using System.Runtime.Serialization.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

namespace IhomySigner
{
    [DataContract]
    public sealed class Settings
    {
        [DataMember(IsRequired = true)] public List<Account> Accounts { get; set; } = new List<Account>();
        [DataMember(IsRequired = true)] public List<Phone> Phones { get; set; } = new List<Phone>();
        [DataMember(IsRequired = true)] public List<Record> History { get; set; } = new List<Record>();
        [DataMember] public bool AutoEnabled { get; set; }
        [DataMember] public string IpaPath { get; set; } = "";
        [DataMember] public string IpaHash { get; set; } = "";
    }

    [DataContract]
    public sealed class Account
    {
        public const string LegacyVolume = "ihomy-xtool-personal-v1";
        private string volume;

        [DataMember(IsRequired = true)] public string Id { get; set; } = Guid.NewGuid().ToString("N");
        [DataMember(IsRequired = true)] public string Name { get; set; }
        // 仅记录容器卷引用。Apple 凭证与签名密钥始终由对应卷内的 xtool 管理。
        [DataMember(IsRequired = true)]
        public string Volume
        {
            get { return volume ?? "ihomy-xtool-" + Id; }
            set { volume = value; }
        }
    }

    [DataContract]
    public sealed class Phone
    {
        [DataMember(IsRequired = true)] public string Udid { get; set; }
        [DataMember(IsRequired = true)] public string Name { get; set; }
        [DataMember(IsRequired = true)] public string AccountId { get; set; }
        [DataMember] public bool Auto { get; set; }
        [DataMember] public bool NeedsAction { get; set; }
        [DataMember(EmitDefaultValue = false)] public DateTime LastSuccess { get; set; }
        [DataMember(EmitDefaultValue = false)] public DateTime LastAttempt { get; set; }
        [DataMember] public string LastMessage { get; set; } = "";
    }

    [DataContract]
    public sealed class Record
    {
        [DataMember] public DateTime At { get; set; }
        [DataMember] public string Name { get; set; }
        [DataMember] public string Message { get; set; }
        [DataMember] public bool Success { get; set; }
    }

    public static class Policy
    {
        public const int RenewDays = 5;
        public const int ValidDays = 7;
        public const int HistoryLimit = 50;
        public static readonly TimeSpan RetryDelay = TimeSpan.FromHours(1);
        private static readonly Regex AccountId = new Regex(@"\A[a-f0-9]{32}\z");
        private static readonly Regex DeviceId = new Regex(@"\A(?:[0-9a-fA-F]{8}-[0-9a-fA-F]{16}|[0-9a-fA-F]{40})\z");
        private static readonly Regex Sensitive = new Regex(
            @"[\r\n@]|://|[a-z]:[\\/]|[0-9a-f]{8}-[0-9a-f]{16}|[a-z0-9+/=_-]{22,}|\d{7,}|bearer\s+|(?:token|secret|password|验证码|密码)\s*[:=：]",
            RegexOptions.IgnoreCase | RegexOptions.CultureInvariant);

        private static string Label(string text)
        {
            if (string.IsNullOrWhiteSpace(text) || text.Any(char.IsControl))
                throw new ArgumentException("请填写有效的名称。");
            return text.Trim();
        }

        // 消息源仅允许适配器生成的简短摘要。意外传入原始输出时，整条丢弃。
        private static string Summary(string text, string fallback)
        {
            if (string.IsNullOrWhiteSpace(text) || text.Length > 160 || Sensitive.IsMatch(text))
                return fallback;
            return text.Trim();
        }

        public static void AddAccount(Settings s, Account a)
        {
            if (a == null || !AccountId.IsMatch(a.Id ?? "") ||
                (a.Volume != Account.LegacyVolume && a.Volume != "ihomy-xtool-" + a.Id))
                throw new ArgumentException("签名账户配置无效。");
            a.Name = Label(a.Name);
            if (s.Accounts.Any(x => x.Id == a.Id || x.Volume == a.Volume))
                throw new ArgumentException("此签名环境已登记。");
            s.Accounts.Add(a);
        }

        public static void Bind(Settings s, Phone p)
        {
            if (p == null || !DeviceId.IsMatch(p.Udid ?? ""))
                throw new ArgumentException("无法识别设备标识，请重新连接设备。");
            if (!s.Accounts.Any(a => a.Id == p.AccountId))
                throw new ArgumentException("请先选择已登记的签名账户。");
            if (s.Phones.Any(x => SameDevice(p.Udid, x.Udid)))
                throw new ArgumentException("这台设备已绑定，请勿重复添加。");
            p.Name = Label(p.Name);
            s.Phones.Add(p);
        }

        private static bool SameDevice(string a, string b)
        {
            return string.Equals(a, b, StringComparison.OrdinalIgnoreCase);
        }

        public static FoundDevice Match(Phone p, List<FoundDevice> devices)
        {
            if (p == null || devices == null || !DeviceId.IsMatch(p.Udid ?? "")) return null;
            FoundDevice wireless = null;
            foreach (var device in devices)
            {
                if (device == null || !SameDevice(p.Udid, device.Udid)) continue;
                if (device.Usb) return device;
                wireless = device;
            }
            return wireless;
        }

        private static DateTime Utc(DateTime time)
        {
            if (time == DateTime.MinValue) return time;
            return time.Kind == DateTimeKind.Local ? time.ToUniversalTime() : DateTime.SpecifyKind(time, DateTimeKind.Utc);
        }

        private static bool Bound(Settings s, Phone p)
        {
            return p != null && DeviceId.IsMatch(p.Udid ?? "") && s.Phones.Contains(p)
                && s.Accounts.Any(a => a.Id == p.AccountId);
        }

        // 首次安装要由用户确认。失败只更新尝试时间，不能延长估算有效期。
        public static bool Due(Settings s, Phone p, DateTime now)
        {
            now = Utc(now);
            return s.AutoEnabled && Bound(s, p) && p.Auto && !p.NeedsAction
                && p.LastSuccess != DateTime.MinValue && now - Utc(p.LastSuccess) >= TimeSpan.FromDays(RenewDays)
                && now - Utc(p.LastAttempt) >= RetryDelay;
        }

        public static void Finish(Settings s, Phone p, SignResult result, DateTime now)
        {
            if (!Bound(s, p)) throw new ArgumentException("设备绑定已变更，无法登记本次结果。");
            if (result == null) throw new ArgumentNullException(nameof(result));
            now = Utc(now);
            p.LastAttempt = now;
            p.NeedsAction = !result.Success && (result.NeedsAction || result.AccountBlocked);
            if (result.Success) p.LastSuccess = now;
            else if (result.AccountBlocked)
            {
                foreach (var other in s.Phones.Where(x => x != p && x.AccountId == p.AccountId))
                {
                    other.NeedsAction = true;
                    other.LastMessage = "此签名账户需人工处理，自动续签已暂停。";
                }
            }
            p.LastMessage = Summary(result.Message, result.Success ? "安装成功" : "安装未完成");
            s.History.Insert(0, new Record
            {
                At = now, Name = Summary(p.Name, "iPhone"), Message = p.LastMessage, Success = result.Success
            });
            TrimHistory(s);
        }

        private static void TrimHistory(Settings s)
        {
            if (s.History.Count > HistoryLimit)
                s.History.RemoveRange(HistoryLimit, s.History.Count - HistoryLimit);
        }

        internal static void Validate(Settings s)
        {
            if (s == null || s.Accounts == null || s.Phones == null || s.History == null)
                throw new InvalidDataException("签名管理器配置不完整。");
            var checkedSet = new Settings();
            foreach (var a in s.Accounts) AddAccount(checkedSet, a);
            foreach (var p in s.Phones)
            {
                Bind(checkedSet, p);
                p.LastSuccess = Utc(p.LastSuccess);
                p.LastAttempt = Utc(p.LastAttempt);
                p.LastMessage = Summary(p.LastMessage, "");
            }
            TrimHistory(s);
            foreach (var r in s.History)
            {
                if (r == null) throw new InvalidDataException("历史记录损坏。");
                r.At = Utc(r.At);
                r.Name = Summary(r.Name, "iPhone");
                r.Message = Summary(r.Message, r.Success ? "安装成功" : "安装未完成");
            }
        }
    }

    public sealed class Store
    {
        private readonly string path;
        private static readonly byte[] Purpose = Encoding.UTF8.GetBytes("ihomy.ios-signer.settings.v1");
        private const int MaxBytes = 2 * 1024 * 1024;

        public Store(string path)
        {
            this.path = Path.GetFullPath(path);
        }

        private static DataContractJsonSerializer Serializer()
        {
            return new DataContractJsonSerializer(typeof(Settings), new DataContractJsonSerializerSettings
            {
                DateTimeFormat = new DateTimeFormat("o", CultureInfo.InvariantCulture) { DateTimeStyles = DateTimeStyles.RoundtripKind }
            });
        }

        public Settings Load()
        {
            byte[] encrypted;
            try
            {
                using (var stream = File.OpenRead(path))
                {
                    if (stream.Length == 0 || stream.Length > MaxBytes)
                        throw new InvalidDataException("签名管理器配置大小异常。");
                    encrypted = new BinaryReader(stream).ReadBytes((int)stream.Length);
                }
            }
            catch (FileNotFoundException) { return new Settings(); }
            catch (DirectoryNotFoundException) { return new Settings(); }

            try
            {
                var bytes = ProtectedData.Unprotect(encrypted, Purpose, DataProtectionScope.CurrentUser);
                try
                {
                    using (var stream = new MemoryStream(bytes, false))
                    {
                        var s = (Settings)Serializer().ReadObject(stream);
                        Policy.Validate(s);
                        return s;
                    }
                }
                finally { Array.Clear(bytes, 0, bytes.Length); }
            }
            catch (Exception ex) when (ex is CryptographicException || ex is SerializationException ||
                                        ex is FormatException || ex is ArgumentException || ex is System.Xml.XmlException)
            {
                throw new InvalidDataException("当前 Windows 用户无法读取原配置，请检查用户身份或配置完整性。");
            }
        }

        public void Save(Settings s)
        {
            Policy.Validate(s);
            byte[] encrypted;
            using (var stream = new MemoryStream())
            {
                Serializer().WriteObject(stream, s);
                var bytes = stream.ToArray();
                try { encrypted = ProtectedData.Protect(bytes, Purpose, DataProtectionScope.CurrentUser); }
                finally
                {
                    Array.Clear(bytes, 0, bytes.Length);
                    Array.Clear(stream.GetBuffer(), 0, (int)stream.Length);
                }
            }
            if (encrypted.Length > MaxBytes) throw new InvalidDataException("签名管理器配置过大。");
            Directory.CreateDirectory(Path.GetDirectoryName(path));
            var temp = path + "." + Guid.NewGuid().ToString("N") + ".tmp";
            try
            {
                using (var file = new FileStream(temp, FileMode.CreateNew, FileAccess.Write, FileShare.None))
                {
                    file.Write(encrypted, 0, encrypted.Length);
                    file.Flush(true);
                }
                if (File.Exists(path)) File.Replace(temp, path, null);
                else File.Move(temp, path);
            }
            finally { if (File.Exists(temp)) File.Delete(temp); }
        }
    }
}
