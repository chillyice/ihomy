using System;
using System.IO;
using System.IO.Compression;
using System.Text;

namespace IhomySigner
{
    public static class PackageTests
    {
        static void Reject(string path, string expected = "")
        {
            try { PackageInfo.Read(path); }
            catch (InvalidDataException e) { if (!e.Message.Contains(expected)) throw; return; }
            throw new Exception("不应接受异常 IPA");
        }

        static byte[] FileBytes(ZipArchive z, string file)
        {
            using (var stream = z.GetEntry("Payload/App.app/" + file).Open())
            using (var result = new MemoryStream())
            {
                stream.CopyTo(result);
                return result.ToArray();
            }
        }

        // 伪造测试包只写入主程序和两份声明，不提取任何文件到磁盘。
        static void Fake(string path, byte[] plist, byte[] app, byte[] manifest, string extra = null)
        {
            using (var bytes = new MemoryStream())
            {
                using (var z = new ZipArchive(bytes, ZipArchiveMode.Create, true))
                {
                    Action<string, byte[]> put = (name, content) => {
                        using (var w = z.CreateEntry("Payload/App.app/" + name, CompressionLevel.Fastest).Open())
                            w.Write(content, 0, content.Length);
                    };
                    put("Info.plist", plist);
                    put("App", app);
                    put("_CodeSignature/CodeResources", manifest);
                    if (extra != null) put(extra, new byte[] { 1 });
                }
                // .NET Framework 的 ZipArchiveEntry 不支持写入 UNIX 权限。
                byte[] b = bytes.ToArray();
                int p = BitConverter.ToInt32(b, b.Length - 6);
                while (p < b.Length - 22)
                {
                    b[p + 40] = 0xed;
                    b[p + 41] = 0x81;
                    p += 46 + BitConverter.ToUInt16(b, p + 28) + BitConverter.ToUInt16(b, p + 30)
                        + BitConverter.ToUInt16(b, p + 32);
                }
                File.WriteAllBytes(path, b);
            }
        }

        public static void Run(string goodPath)
        {
            string path = Path.Combine(Path.GetTempPath(), "ihomy-check-" + Guid.NewGuid().ToString("N") + ".ipa");
            try
            {
                File.WriteAllBytes(path, new byte[32]);
                Reject(path);
                var fake = Encoding.UTF8.GetBytes("<plist><dict><key>CFBundleIdentifier</key><string>other.app</string></dict></plist>");
                Fake(path, fake, fake, fake);
                Reject(path, "个人版");
                Fake(path, fake, fake, fake, "../escape");
                Reject(path, "异常路径");
                if (string.IsNullOrEmpty(goodPath)) return;
                var info = PackageInfo.Read(goodPath);
                if (string.IsNullOrEmpty(info.Version) || !info.HealthKit || info.Hash.Length != 64
                    || (Path.GetFileName(goodPath) == "ihomy-V18.2-8fd370edc1-resign.ipa" &&
                        (info.Version != "18.2" || info.Hash != "6462f3275b41378169a5117e18108e28fd9971c109be1374be40288c88c66b11")))
                    throw new Exception("真实 IPA 元数据或 SHA256 读取错误");
                using (var file = File.OpenRead(goodPath))
                using (var z = new ZipArchive(file, ZipArchiveMode.Read))
                {
                    byte[] app = FileBytes(z, "App"), plist = FileBytes(z, "Info.plist");
                    byte[] resources = FileBytes(z, "_CodeSignature/CodeResources");
                    app[4096] ^= 1;
                    Fake(path, plist, app, resources);
                    Reject(path, "签名声明校验失败");
                    app[4096] ^= 1;
                    resources[0] ^= 1;
                    Fake(path, plist, app, resources);
                    Reject(path, "签名声明校验失败");
                }
            }
            finally { if (File.Exists(path)) File.Delete(path); }
        }
    }
}
