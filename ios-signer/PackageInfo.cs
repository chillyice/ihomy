using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Xml;

namespace IhomySigner
{
    // 仅接收 scripts/build-ios-ipa.py 产出的待重签主应用。
    // 校验包内各部分的一致性，临时签名本身无法证明发行人身份。
    public sealed class PackageInfo
    {
        public string Version, Hash;
        public bool HealthKit;
        const string Root = "Payload/App.app/";
        const string Bundle = "top.ihomy.app";
        const int MiB = 1024 * 1024;
        static readonly Encoding Utf8 = new UTF8Encoding(false, true);

        static void Require(bool ok, string error = "安装包结构无效或已损坏。")
        {
            if (!ok) throw new InvalidDataException(error);
        }

        public static PackageInfo Read(string path)
        {
            Require(string.Equals(Path.GetExtension(path), ".ipa", StringComparison.OrdinalIgnoreCase),
                "请选择 ihomy 的 .ipa 文件。");
            try
            {
                using (var file = File.Open(path, FileMode.Open, FileAccess.Read, FileShare.Read))
                using (var sha = new SHA256CryptoServiceProvider())
                {
                    Require(file.Length >= 22 && file.Length <= 256 * MiB, "IPA 为空或超过 256 MB。");
                    InspectDirectory(file);
                    file.Position = 0;
                    string hash = BitConverter.ToString(sha.ComputeHash(file)).Replace("-", "").ToLowerInvariant();
                    file.Position = 0;
                    using (var zip = new ZipArchive(file, ZipArchiveMode.Read, true, Utf8))
                    {
                        byte[] info = Load(zip, "Info.plist", MiB);
                        var data = new Metadata(info);
                        Require(data.Get("CFBundleIdentifier") == Bundle && data.Get("CFBundleExecutable") == "App"
                            && data.Get("CFBundlePackageType") == "APPL" && data.Get("CFBundleSupportedPlatforms") == "iPhoneOS",
                            "请选择适用于 iPhone 的 ihomy 个人版。");
                        string version = data.Get("CFBundleShortVersionString");
                        Require(Regex.IsMatch(version, @"\A[0-9]{1,4}\.[0-9]{1,4}\z"), "未找到有效的 ihomy 版本号。");
                        Require(!string.IsNullOrWhiteSpace(data.Get("NSHealthShareUsageDescription"))
                            && string.IsNullOrEmpty(data.Get("NSHealthUpdateUsageDescription")),
                            "安装包缺少只读 Apple 健康权限说明。");
                        byte[] resources = Load(zip, "_CodeSignature/CodeResources", 8 * MiB);
                        VerifyApp(Load(zip, "App", 64 * MiB), info, resources, sha);
                        VerifyResources(zip, resources, sha);
                        return new PackageInfo { Hash = hash, Version = version, HealthKit = true };
                    }
                }
            }
            catch (Exception e) when (e is ArgumentException || e is IndexOutOfRangeException || e is FormatException
                || e is OverflowException || e is EndOfStreamException || e is XmlException || e is NotSupportedException)
            {
                throw new InvalidDataException("安装包格式异常，请重新下载个人版 IPA。", e);
            }
        }

        static void CheckExtra(BinaryReader r, int len)
        {
            long end = r.BaseStream.Position + len;
            while (r.BaseStream.Position < end)
            {
                int tag = r.ReadUInt16(), n = r.ReadUInt16();
                // unzip 能用 Unicode Path 重写文件名，拒绝名称存在二义性的条目。
                Require(tag != 0x7075 && r.BaseStream.Position + n <= end);
                r.BaseStream.Position += n;
            }
        }

        // 在构造 ZipArchive 前限制目录规模。只接受打包脚本所用的单卷普通 ZIP。
        static void InspectDirectory(Stream file)
        {
            var r = new BinaryReader(file, Utf8, true);
            long end = file.Length - 22;
            file.Position = end;
            Require(r.ReadUInt32() == 0x06054b50 && r.ReadUInt32() == 0);
            int count = r.ReadUInt16();
            Require(count > 0 && count <= 10000 && r.ReadUInt16() == count);
            long length = r.ReadUInt32(), start = r.ReadUInt32();
            Require(length <= 12 * MiB && start + length == end && r.ReadUInt16() == 0);
            file.Position = start;
            var names = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            long total = 0;
            for (int i = 0; i < count; i++)
            {
                Require(r.ReadUInt32() == 0x02014b50);
                file.Position += 4;
                int flags = r.ReadUInt16(), method = r.ReadUInt16();
                Require((flags & 1) == 0 && (method == 0 || method == 8));
                file.Position += 8;
                long compressed = r.ReadUInt32(), size = r.ReadUInt32();
                Require(size <= 128 * MiB && (total += size) <= 512 * MiB);
                int n = r.ReadUInt16(), extra = r.ReadUInt16(), comment = r.ReadUInt16();
                Require(n > 0 && n <= 1024 && r.ReadUInt16() == 0);
                file.Position += 2;
                uint mode = r.ReadUInt32() >> 16;
                long local = r.ReadUInt32();
                string path = Utf8.GetString(r.ReadBytes(n));
                long next = file.Position + extra + comment;
                CheckExtra(r, extra);
                bool dir = path.EndsWith("/", StringComparison.Ordinal);
                string key = dir ? path.Substring(0, path.Length - 1) : path;
                Require((path == "Payload/" || path.StartsWith(Root, StringComparison.Ordinal))
                    && names.Add(key.Normalize()) && !key.Any(char.IsControl)
                    && key.IndexOfAny(new[] { '\\', ':' }) < 0
                    && key.Split('/').All(p => p.Length != 0 && p != "." && p != "..")
                    && key.IndexOf(".appex", StringComparison.OrdinalIgnoreCase) < 0
                    && !key.EndsWith("embedded.mobileprovision", StringComparison.OrdinalIgnoreCase),
                    "安装包包含异常路径、扩展或已有描述文件。");
                Require((mode & 0xf000) == (dir ? 0x4000 : 0x8000) && (!dir || size == 0)
                    && (path != Root + "App" || (mode & 0x49) != 0), "安装包包含链接或主程序权限异常。");
                // xtool 使用 unzip，需确保本地条目与中央目录使用完全相同的路径。
                file.Position = local;
                Require(r.ReadUInt32() == 0x04034b50);
                file.Position += 2;
                Require(r.ReadUInt16() == flags && r.ReadUInt16() == method);
                file.Position += 16;
                Require(r.ReadUInt16() == n);
                int localExtra = r.ReadUInt16();
                Require(Utf8.GetString(r.ReadBytes(n)) == path && file.Position + localExtra + compressed <= start);
                CheckExtra(r, localExtra);
                file.Position = next;
            }
            Require(file.Position == end);
        }

        static byte[] Load(ZipArchive zip, string name, int max)
        {
            var e = zip.GetEntry(Root + name);
            Require(e != null && e.Length > 0 && e.Length <= max, "缺少安装包文件或大小异常：" + name);
            using (var s = e.Open())
            using (var reader = new BinaryReader(s))
            {
                byte[] result = reader.ReadBytes((int)e.Length);
                Require(result.Length == e.Length && s.ReadByte() == -1);
                return result;
            }
        }

        static XmlElement Dict(byte[] data, int start, int count)
        {
            var xml = new XmlDocument { XmlResolver = null };
            var settings = new XmlReaderSettings { DtdProcessing = DtdProcessing.Ignore, XmlResolver = null,
                MaxCharactersInDocument = 8 * MiB };
            using (var input = new MemoryStream(data, start, count, false))
            using (var r = XmlReader.Create(input, settings)) xml.Load(r);
            var root = xml.SelectSingleNode("/plist/dict") as XmlElement;
            Require(root != null);
            return root;
        }

        static void VerifyResources(ZipArchive zip, byte[] resources, HashAlgorithm sha)
        {
            Require((zip.GetEntry(Root + "public/index.html")?.Length ?? 0) > 0
                && (zip.GetEntry(Root + "capacitor.config.json")?.Length ?? 0) > 0, "缺少 ihomy 页面或配置。");
            var files = Dict(resources, 0, resources.Length).SelectSingleNode("key[.='files2']")?.NextSibling;
            Require(files != null && files.Name == "dict");
            var expected = new Dictionary<string, string>(StringComparer.Ordinal);
            foreach (XmlNode k in files.SelectNodes("key"))
            {
                var digest = k.NextSibling?.SelectSingleNode("key[.='hash2']")?.NextSibling;
                Require(digest != null && digest.Name == "data");
                expected.Add(Root + k.InnerText, digest.InnerText.Trim());
            }
            var buffer = new byte[65536];
            foreach (var e in zip.Entries)
            {
                if (e.FullName.EndsWith("/", StringComparison.Ordinal) || e.FullName == Root + "App"
                    || e.FullName == Root + "Info.plist" || e.FullName == Root + "_CodeSignature/CodeResources") continue;
                if (e.FullName == Root + "PkgInfo")
                {
                    Require(Encoding.ASCII.GetString(Load(zip, "PkgInfo", 8)) == "APPL????");
                    continue;
                }
                string digest;
                Require(expected.TryGetValue(e.FullName, out digest), "安装包包含未声明的文件。");
                using (var input = e.Open())
                {
                    sha.Initialize();
                    long left = e.Length;
                    int n;
                    while ((n = input.Read(buffer, 0, buffer.Length)) != 0)
                    {
                        Require((left -= n) >= 0);
                        sha.TransformBlock(buffer, 0, n, null, 0);
                    }
                    sha.TransformFinalBlock(buffer, 0, 0);
                    Require(left == 0 && Convert.ToBase64String(sha.Hash) == digest, "安装包资源校验失败。");
                }
                expected.Remove(e.FullName);
            }
            Require(expected.Count == 0, "安装包缺少已声明的文件。");
        }

        // 二进制 plist、Mach-O 签名子块中的整数为大端序，限制偏移与对象数。
        static int Number(byte[] b, int p, int width = 4)
        {
            Require(width > 0 && width <= 8 && p >= 0 && p <= b.Length - width);
            int x = 0;
            for (int i = 0; i < width; i++) x = checked(x * 256 + b[p + i]);
            return x;
        }

        sealed class Metadata
        {
            readonly byte[] b;
            readonly int refs, table, width, count;
            readonly Dictionary<string, int> keys = new Dictionary<string, int>();
            readonly XmlElement xml;

            public Metadata(byte[] bytes)
            {
                b = bytes;
                if (Encoding.ASCII.GetString(b, 0, 8) != "bplist00") { xml = Dict(b, 0, b.Length); return; }
                int t = b.Length - 32;
                width = b[t + 6]; refs = b[t + 7];
                count = Number(b, t + 8, 8); table = Number(b, t + 24, 8);
                Require(count <= 65536 && refs > 0 && refs <= 8 && width > 0 && width <= 8
                    && table + (long)count * width <= t);
                int root = At(Number(b, t + 16, 8));
                Require(b[root] >> 4 == 13);
                int n = Size(ref root);
                Require(n <= 512 && root + 2 * n * refs <= table);
                for (int i = 0; i < n; i++)
                    keys.Add(Text(At(Number(b, root + i * refs, refs))), At(Number(b, root + (i + n) * refs, refs)));
            }

            int At(int index)
            {
                Require(index < count);
                int pos = Number(b, table + index * width, width);
                Require(pos >= 8 && pos < table);
                return pos;
            }

            int Size(ref int p)
            {
                int n = b[p++] & 15;
                if (n != 15) return n;
                int tag = b[p++];
                Require(tag >= 16 && tag <= 19);
                int length = 1 << (tag - 16);
                n = Number(b, p, length);
                p += length;
                return n;
            }

            string Text(int p)
            {
                int tag = b[p] >> 4;
                Require(tag == 5 || tag == 6);
                int n = Size(ref p);
                Require(n <= 4096);
                return tag == 6 ? Encoding.BigEndianUnicode.GetString(b, p, n * 2) : Utf8.GetString(b, p, n);
            }

            public string Get(string key)
            {
                if (xml != null)
                {
                    var entries = xml.SelectNodes("key[.='" + key + "']");
                    Require(entries.Count <= 1);
                    if (entries.Count == 0) return "";
                    var value = entries[0].NextSibling;
                    if (key == "CFBundleSupportedPlatforms")
                    {
                        Require(value?.Name == "array" && value.ChildNodes.Count == 1);
                        value = value.FirstChild;
                    }
                    Require(value?.Name == "string");
                    return value.InnerText;
                }
                int p;
                if (!keys.TryGetValue(key, out p)) return "";
                if (key == "CFBundleSupportedPlatforms")
                {
                    Require((b[p] >> 4) == 10 && Size(ref p) == 1);
                    p = At(Number(b, p, refs));
                }
                return Text(p);
            }
        }

        static void VerifyApp(byte[] b, byte[] info, byte[] resources, HashAlgorithm sha)
        {
            Require(BitConverter.ToUInt32(b, 0) == 0xfeedfacf && BitConverter.ToUInt32(b, 4) == 0x0100000c
                && BitConverter.ToInt32(b, 12) == 2, "主程序必须为 arm64 真机应用。");
            int commands = BitConverter.ToInt32(b, 16), p = 32, start = 0, length = 0;
            bool ios = false;
            Require(commands > 0 && commands <= 4096);
            for (int i = 0; i < commands; i++)
            {
                int cmd = BitConverter.ToInt32(b, p), sz = BitConverter.ToInt32(b, p + 4);
                Require(sz >= 8 && sz <= b.Length - p);
                if (cmd == 0x32) ios = sz >= 24 && BitConverter.ToInt32(b, p + 8) == 2;
                if (cmd == 0x1d)
                {
                    Require(sz == 16 && start == 0);
                    start = BitConverter.ToInt32(b, p + 8);
                    length = BitConverter.ToInt32(b, p + 12);
                }
                p += sz;
            }
            Require(ios && p - 32 == BitConverter.ToInt32(b, 20) && start >= p && length == b.Length - start,
                "未找到 iPhone 真机签名。");
            Require(Number(b, start, 2) == 0xfade && Number(b, start + 2, 2) == 0x0cc0);
            int end = Number(b, start + 4), total = Number(b, start + 8);
            Require(end <= length && total <= 64 && end >= 12 + 8 * total);
            var slots = new Dictionary<int, int>();
            for (int i = 0; i < total; i++)
            {
                int slot = start + 12 + 8 * i, offset = Number(b, slot + 4);
                Require(offset >= 12 + 8 * total && offset <= end - 8);
                int len = Number(b, start + offset + 4);
                Require(len >= 8 && len <= end - offset && Number(b, start + offset, 2) == 0xfade);
                slots.Add(Number(b, slot), start + offset);
            }
            Require(slots.ContainsKey(0) && slots.ContainsKey(5) && slots.ContainsKey(7), "缺少 HealthKit 签名声明。");
            int cd = slots[0], xml = slots[5];
            Require(Number(b, cd + 2, 2) == 0x0c02 && Number(b, xml + 2, 2) == 0x7171
                && Number(b, slots[7] + 2, 2) == 0x7172 && b[cd + 36] == 32 && b[cd + 37] == 2);
            int hashes = Number(b, cd + 16), ident = Number(b, cd + 20), pages = Number(b, cd + 28);
            Require(Number(b, cd + 24) == 7 && Number(b, cd + 32) == start && b[cd + 39] == 12
                && pages == (start + 4095) / 4096 && hashes + 32L * pages <= Number(b, cd + 4)
                && ident >= 44 && ident + Bundle.Length + 1L <= hashes - 7 * 32
                && Encoding.ASCII.GetString(b, cd + ident, Bundle.Length + 1) == Bundle + "\0");
            Action<int, byte[]> check = (idx, digest) => {
                int pos = cd + hashes + idx * 32;
                for (int i = 0; i < digest.Length; i++)
                    Require(b[pos + i] == digest[i], "主程序或签名声明校验失败。");
            };
            check(-1, sha.ComputeHash(info));
            check(-3, sha.ComputeHash(resources));
            foreach (int slot in new[] { 5, 7 })
                check(-slot, sha.ComputeHash(b, slots[slot], Number(b, slots[slot] + 4)));
            for (int i = 0; i < pages; i++)
                check(i, sha.ComputeHash(b, 4096 * i, Math.Min(4096, start - 4096 * i)));
            var entitlements = Dict(b, xml + 8, Number(b, xml + 4) - 8);
            Require(entitlements.ChildNodes.Count == 2 && entitlements.FirstChild.Name == "key"
                && entitlements.FirstChild.InnerText == "com.apple.developer.healthkit"
                && entitlements.LastChild.Name == "true", "主应用签名缺少 HealthKit 或含非个人版权限。");
        }
    }
}
