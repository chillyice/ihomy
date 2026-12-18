using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;

namespace IhomySigner
{
    public static class CoreTests
    {
        private static readonly DateTime Start = new DateTime(2026, 12, 18, 8, 0, 0, DateTimeKind.Utc);
        private const string First = "00000001-AABBCCDDEE000001";
        private const string Second = "00000001-AABBCCDDEE000002";
        private const string Third = "1234567890abcdef1234567890abcdef12345678";

        private static void Check(bool valid, string message)
        {
            if (!valid) throw new Exception("CoreTests " + message);
        }

        private static void Reject<T>(Action action, string message) where T : Exception
        {
            try { action(); }
            catch (T) { return; }
            throw new Exception("CoreTests " + message);
        }

        private static Settings Fixture()
        {
            var s = new Settings();
            var a = new Account { Name = "甲", Volume = Account.LegacyVolume };
            var b = new Account { Name = "乙" };
            Policy.AddAccount(s, a);
            Policy.AddAccount(s, b);
            Policy.Bind(s, new Phone { Name = "手机", Udid = First, AccountId = a.Id });
            Policy.Bind(s, new Phone { Name = "手机", Udid = Second, AccountId = a.Id });
            Policy.Bind(s, new Phone { Name = "测试机", Udid = Third, AccountId = b.Id });
            return s;
        }

        private static void Binding()
        {
            var s = Fixture();
            var a = s.Accounts[0];
            var b = s.Accounts[1];
            Check(b.Id.Length == 32 && b.Volume == "ihomy-xtool-" + b.Id, "新账户绑定唯一卷");
            Check(a.Volume != b.Volume && a.Id != b.Id, "旧环境与新环境隔离");
            Reject<ArgumentException>(() => Policy.AddAccount(s, new Account { Name = "重复", Volume = Account.LegacyVolume }), "拒绝重复卷");
            Reject<ArgumentException>(() => Policy.AddAccount(s, new Account { Name = "非本机", Volume = "arbitrary" }), "拒绝未知卷");
            Reject<ArgumentException>(() => Policy.AddAccount(s, new Account { Name = "串号", Volume = b.Volume }), "拒绝另一账户的卷");
            Reject<ArgumentException>(() => Policy.Bind(s, new Phone { Name = "主机", Udid = First.ToLowerInvariant(), AccountId = b.Id }), "拒绝重复绑定");
            Reject<ArgumentException>(() => Policy.Bind(s, new Phone { Name = "无账户", Udid = new string('A', 40) }), "拒绝未分配账户的设备");
            Reject<ArgumentException>(() => Policy.Bind(s, new Phone { Name = "无效", Udid = "--all", AccountId = a.Id }), "拒绝无效 UDID");

            var usb = new FoundDevice { Name = "更名后", Udid = First, Usb = true };
            var wifi = new FoundDevice { Name = "更名后", Udid = First.ToLowerInvariant() };
            var other = new FoundDevice { Name = "手机", Udid = Second, Usb = true };
            var list = new List<FoundDevice> { other, wifi, usb };
            Check(Policy.Match(s.Phones[0], list) == usb, "同一设备优先 USB，不能选中同名手机");
            list.Remove(usb);
            Check(Policy.Match(s.Phones[0], list) == wifi, "无线发现同一设备");
            list.Remove(wifi);
            Check(Policy.Match(s.Phones[0], list) == null, "目标不在线时不得改用另一设备");
        }

        private static void Scheduling()
        {
            var s = Fixture();
            var p = s.Phones[0];
            var due = Start.AddDays(5);
            var done = new SignResult { Success = true, Message = "安装成功" };
            Check(!s.AutoEnabled && !p.Auto, "默认关闭自动签名");
            p.Auto = s.AutoEnabled = true;
            Check(!Policy.Due(s, p, due), "没有成功记录时禁止自动首次签名");
            Policy.Finish(s, p, done, Start);
            Check(!Policy.Due(s, p, due.AddTicks(-1)), "未满五天");
            Check(Policy.Due(s, p, due), "满五天后到期");
            Check(Policy.Due(s, p, Start.AddDays(8)), "已超过预计有效期仍能补签");
            s.AutoEnabled = false;
            Check(!Policy.Due(s, p, due), "总开关");
            s.AutoEnabled = true;
            p.Auto = false;
            Check(!Policy.Due(s, p, due), "单机开关");
            p.Auto = true;
            Policy.Finish(s, p, new SignResult { Message = "网关 502" }, due);
            Check(p.LastSuccess == Start && p.LastAttempt == due && !p.NeedsAction, "暂时失败保留时钟");
            Check(!Policy.Due(s, p, due.AddMinutes(59)) && Policy.Due(s, p, due.AddHours(1)), "失败冷却");
            Policy.Finish(s, p, new SignResult { NeedsAction = true }, due.AddHours(1));
            Check(!Policy.Due(s, p, due.AddDays(4)) && !s.Phones[1].NeedsAction, "设备级故障只暂停当前手机");
            Policy.Finish(s, p, new SignResult { AccountBlocked = true }, due.AddHours(2));
            Check(p.NeedsAction && s.Phones[1].NeedsAction && !s.Phones[2].NeedsAction, "账户级故障仅暂停同账户设备");
            Policy.Finish(s, p, done, due.AddHours(3));
            Check(!p.NeedsAction && s.Phones[1].NeedsAction && p.LastSuccess == due.AddHours(3), "手动成功只恢复当前手机");
            Check(s.History[0].Success && !s.History[1].Success, "最新尝试排在首位");
            s.Phones.Remove(p);
            Check(!Policy.Due(s, p, due.AddDays(10)), "已解绑手机不续签");
            Reject<ArgumentException>(() => Policy.Finish(s, p, done, due.AddDays(10)), "不能写入失效绑定");
        }

        private static void Persistence()
        {
            string path = Path.Combine(Path.GetTempPath(), "ihomy-signer-test-" + Guid.NewGuid().ToString("N") + ".dat");
            var store = new Store(path);
            try
            {
                Check(store.Load().Accounts.Count == 0, "初始配置");
                var s = Fixture();
                store.Save(s);
                var p = s.Phones[0];
                p.Name = "private@example.invalid";
                p.Auto = s.AutoEnabled = true;
                var when = Start.AddTicks(721);
                Policy.Finish(s, p, new SignResult { Success = true, Message = "完成" }, when);
                for (int i = 1; i < 80; i++)
                    Policy.Finish(s, p, new SignResult { Message = "Bearer not-for-logs" }, when.AddHours(i));
                Check(s.History.Count == 50 && s.History.All(x => x.Name == "iPhone" && !x.Message.Contains("not-for-logs")), "限量并脱敏");
                store.Save(s);
                var bytes = File.ReadAllBytes(path);
                Check(!Encoding.UTF8.GetString(bytes).Contains(First), "不在磁盘明文保存 UDID");
                var copy = store.Load();
                var q = copy.Phones[0];
                Check(copy.AutoEnabled && q.Auto && q.AccountId == copy.Accounts[0].Id && q.Udid == First, "配置加密往返");
                Check(q.LastSuccess.Kind == DateTimeKind.Utc && q.LastSuccess == when && q.LastAttempt == when.AddHours(79), "UTC 精度");
                Check(copy.Phones[1].LastSuccess == DateTime.MinValue && copy.Accounts[0].Volume == Account.LegacyVolume, "未签名状态与原账户");
                copy.Accounts[0].Volume = "invalid";
                Reject<ArgumentException>(() => store.Save(copy), "拒绝写入非法配置");
                Check(bytes.SequenceEqual(File.ReadAllBytes(path)), "保存失败不覆盖原配置");
                bytes[bytes.Length - 1] ^= 1;
                File.WriteAllBytes(path, bytes);
                Reject<InvalidDataException>(() => store.Load(), "配置损坏时禁止静默重置");
            }
            finally { if (File.Exists(path)) File.Delete(path); }
        }

        public static void Run()
        {
            Binding();
            Scheduling();
            Persistence();
        }
    }
}
