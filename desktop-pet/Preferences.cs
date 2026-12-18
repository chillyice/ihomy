using System;
using System.Collections.ObjectModel;
using System.IO;
using System.Linq;
using System.Runtime.Serialization;
using System.Runtime.Serialization.Json;
using System.Text.RegularExpressions;
using System.Xml;

namespace Ihomy.DesktopPet
{
    internal sealed class Shortcut
    {
        public readonly string Path;
        public readonly string Label;
        public readonly string English;

        public Shortcut(string path, string label, string english)
        {
            Path = path;
            Label = label;
            English = english;
        }
    }

    [DataContract]
    internal sealed class Preferences
    {
        public const int MaxNameLength = 12;

        // 对应 frontend/src/router/index.js；前六项也是首次启动的菜单。
        public static readonly ReadOnlyCollection<Shortcut> Catalog = Array.AsReadOnly(new[]
        {
            new Shortcut("/home", "首页", "Home"),
            new Shortcut("/plan", "日程", "Schedule"),
            new Shortcut("/album", "相册", "Albums"),
            new Shortcut("/book", "记账", "Ledger"),
            new Shortcut("/weather", "天气", "Weather"),
            new Shortcut("/chat", "聊天", "Chat"),
            new Shortcut("/music", "音乐", "Music"),
            new Shortcut("/cinema", "影院", "Cinema"),
            new Shortcut("/task", "任务", "Tasks"),
            new Shortcut("/kitchen", "厨房", "Kitchen"),
            new Shortcut("/tools", "工具", "Tools"),
            new Shortcut("/games", "游戏", "Games")
        });

        public const int DogSpecies = 0;
        public const int CatSpecies = 1;

        [DataMember(IsRequired = true)] public string Name { get; set; }
        // 旧版本配置没有该字段，缺省按小狗处理。
        [DataMember] public int Species { get; set; }
        [DataMember(IsRequired = true)] public int Coat { get; set; }
        [DataMember(IsRequired = true)] public int Accessory { get; set; }
        [DataMember(IsRequired = true)] public int Size { get; set; }
        [DataMember(IsRequired = true)] public int Speed { get; set; }
        [DataMember(IsRequired = true)] public bool Roam { get; set; }
        [DataMember(IsRequired = true)] public string Site { get; set; }
        [DataMember(IsRequired = true)] public string[] Shortcuts { get; set; }

        public static Preferences Defaults()
        {
            return new Preferences
            {
                Name = "团子", Species = DogSpecies, Size = 120, Speed = 50, Roam = true,
                Site = "https://ihomy.top",
                Shortcuts = Catalog.Take(6).Select(item => item.Path).ToArray()
            };
        }

        public Preferences Copy()
        {
            var copy = (Preferences)MemberwiseClone();
            copy.Shortcuts = (string[])Shortcuts.Clone();
            return copy;
        }

        // 仅允许站点根地址。在 Uri 规范化之前就拒绝凭据、路径和查询串。
        private bool IsValidSite()
        {
            Uri uri;
            return !string.IsNullOrEmpty(Site)
                && Regex.IsMatch(Site, @"\Ahttps?://[^\s@/?#\\]+(?<!:)/?\z", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant)
                && Uri.TryCreate(Site, UriKind.Absolute, out uri)
                && uri.IsWellFormedOriginalString() && uri.Port > 0;
        }

        private static bool IsShortcut(string path)
        {
            return Catalog.Any(item => item.Path == path);
        }

        public bool TryValidate(out string error)
        {
            error = null;
            if (string.IsNullOrWhiteSpace(Name) || Name.Length > MaxNameLength || Name.Any(char.IsControl)) error = "Name";
            else if (Species < DogSpecies || Species > CatSpecies) error = "Species";
            else if (Coat < 0 || Coat > 3) error = "Coat";
            else if (Accessory < 0 || Accessory > 3) error = "Accessory";
            else if (Size < 80 || Size > 200) error = "Size";
            else if (Speed < 20 || Speed > 100) error = "Speed";
            else if (!IsValidSite()) error = "Site";
            else if (Shortcuts == null || Shortcuts.Length < 1 || Shortcuts.Length > 6
                || !Shortcuts.All(IsShortcut) || Shortcuts.Distinct().Count() != Shortcuts.Length) error = "Shortcuts";
            return error == null;
        }

        public string Link(string path)
        {
            if (!IsShortcut(path)) throw new ArgumentException("Shortcuts");
            if (!IsValidSite()) throw new InvalidOperationException("Site");
            return new Uri(new Uri(Site), path).AbsoluteUri;
        }

        public string LoginLink()
        {
            if (!IsValidSite()) throw new InvalidOperationException("Site");
            return new Uri(new Uri(Site), "/login?redirect=/").AbsoluteUri;
        }

        private static readonly string FilePath = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "ihomy", "DesktopPet", "preferences.json");

        public static Preferences Load() { return Load(FilePath); }
        public void Save() { Save(FilePath); }

        internal static Preferences Load(string path)
        {
            try
            {
                using (var stream = File.OpenRead(path))
                {
                    if (stream.Length > 64 * 1024) return Defaults();
                    var serializer = new DataContractJsonSerializer(typeof(Preferences));
                    var prefs = serializer.ReadObject(stream) as Preferences;
                    string error;
                    if (prefs != null && prefs.TryValidate(out error)) return prefs;
                }
            }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
            catch (SerializationException) { }
            catch (XmlException) { }
            return Defaults();
        }

        internal void Save(string path)
        {
            string error;
            if (!TryValidate(out error)) throw new InvalidOperationException(error);
            Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(path)));
            string temp = path + "." + Guid.NewGuid().ToString("N") + ".tmp";
            try
            {
                using (var stream = File.Create(temp))
                    new DataContractJsonSerializer(typeof(Preferences)).WriteObject(stream, this);
                if (File.Exists(path)) File.Replace(temp, path, null);
                else File.Move(temp, path);
            }
            finally
            {
                File.Delete(temp);
            }
        }
    }
}
