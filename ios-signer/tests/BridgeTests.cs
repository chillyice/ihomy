using System;

namespace IhomySigner
{
    // 仅使用模拟输出和无效输入，不连接账户、Docker 或设备。
    public static class BridgeTests
    {
        private const string Phone = "00000001-AABBCCDDEE000001";
        private const string Legacy = "1234567890abcdef1234567890abcdef12345678";
        private const string Marker = "do-not-export@example.invalid";

        private static void Check(bool good, string note)
        {
            if (!good) throw new Exception("BridgeTests " + note);
        }

        private static void Failed(string raw, int code, bool needsAction, bool blocked)
        {
            SignResult r = Bridge.ParseInstall(raw + " " + Marker, code);
            Check(!r.Success && r.NeedsAction == needsAction && r.AccountBlocked == blocked,
                "错误分类 " + raw);
            Check(!string.IsNullOrEmpty(r.Message) && !r.Message.Contains(Marker), "失败结果脱敏");
        }

        public static void Run()
        {
            string listing = "一号机 [network]: " + Phone + "\r\n一号机 [usb]: " + Phone +
                "\r\n重复 [USB]: " + Phone + "\r\n测试 [旧款] [usb]: " + Legacy +
                "\n垃圾数据\n忽略 [usb]: --all\n忽略 [network]: " + Legacy + " --all";
            var usb = Bridge.ParseDevices(listing, true);
            var wifi = Bridge.ParseDevices(listing, false);
            Check(usb.Count == 2 && usb[0].Usb && usb[0].Udid == Phone && usb[1].Name == "测试 [旧款]", "USB 去重和名称解析");
            Check(wifi.Count == 1 && !wifi[0].Usb && wifi[0].Udid == Phone, "按链路隔离");
            Check(Bridge.ParseDevices(null, false).Count == 0, "无线离线");
            Check(Bridge.ParseDevices(" [usb]: " + Phone, true)[0].Name == "iPhone", "空设备名");

            var ok = Bridge.ParseInstall(Marker + "\nSuccessfully installed!\r\n", 0);
            Check(ok.Success && !ok.AccountBlocked && !ok.NeedsAction && !ok.Message.Contains(Marker), "成功结果");
            Failed("Successfully installed!", 1, true, false);
            Failed("[Provisioning] 100%", 0, true, false);
            Failed("The following certificates must be revoked: Successfully installed!", 0, true, true);
            Failed("The following certificates will be revoked:", 1, true, true);
            Failed("Please log in with xtool auth", 1, true, true);
            Failed("Your session has expired", 1, true, true);
            Failed("certificate does not match", 1, true, true);
            Failed("certificate middleware HTTP 502 Bad Gateway", 1, false, false);
            Failed("HTTP 429", 1, false, false);
            Failed("Please unlock your device...", 124, false, false);
            Failed("network connection lost", 1, false, false);
            Failed("Please tap 'trust' on your device...", 124, true, false);
            Failed("profile is invalid", 1, true, false);
            Failed("", 124, false, false);
            Failed("", 81, true, false);
            Failed("", 82, true, false);

            var bridge = new Bridge("missing");
            var account = bridge.Install("ihomy-xtool-../bad", Phone, true, "", "");
            Check(!account.Success && account.AccountBlocked, "拒绝非专用卷");
            var invalid = bridge.Install("ihomy-xtool-personal-v1", "--all", false, "", "");
            Check(!invalid.Success && invalid.NeedsAction && !invalid.AccountBlocked, "拒绝非定向安装");
            Console.WriteLine("BridgeTests passed");
        }
    }
}
