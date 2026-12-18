using System;
using System.IO;
using System.Linq;
using System.Text.RegularExpressions;

namespace Ihomy.DesktopPet
{
    internal static class PreferencesTests
    {
        private static void Check(bool success, string message)
        {
            if (!success) throw new Exception(message);
        }

        private static void Invalid(string field, Action<Preferences> edit)
        {
            var prefs = Preferences.Defaults();
            edit(prefs);
            string error;
            Check(!prefs.TryValidate(out error) && error == field, "Expected invalid field " + field);
        }

        public static void Run()
        {
            var defaults = Preferences.Defaults();
            string error;
            Check(defaults.TryValidate(out error), "Invalid defaults");
            Check(defaults.Shortcuts.SequenceEqual(new[] { "/home", "/plan", "/album", "/book", "/weather", "/chat" }),
                "Default shortcuts changed");
            Check(Preferences.Catalog.Select(s => s.Path).Distinct().Count() == 12, "Invalid catalog");
            foreach (var item in Preferences.Catalog)
                Check(defaults.Link(item.Path) == "https://ihomy.top" + item.Path, "Invalid link " + item.Path);
            Check(defaults.LoginLink() == "https://ihomy.top/login?redirect=/", "Invalid login link");

            var draft = defaults.Copy();
            draft.Shortcuts[0] = "/tools";
            Check(defaults.Shortcuts[0] == "/home", "Editing the draft changed the live menu");
            draft.Site = "http://localhost:5173/";
            Check(draft.Link("/tools") == "http://localhost:5173/tools", "Local development server");
            Check(draft.LoginLink() == "http://localhost:5173/login?redirect=/", "Local login link");
            draft.Site = "https://[::1]:8443";
            Check(new Uri(draft.Link("/chat")) == new Uri("https://[::1]:8443/chat"), "IPv6 server");

            Invalid("Name", p => p.Name = "  ");
            Invalid("Name", p => p.Name = "A\nB");
            Invalid("Name", p => p.Name = new string('A', Preferences.MaxNameLength + 1));
            Invalid("Species", p => p.Species = -1);
            Invalid("Species", p => p.Species = 2);
            Invalid("Size", p => p.Size = 79);
            Invalid("Speed", p => p.Speed = 101);
            Invalid("Coat", p => p.Coat = -1);
            Invalid("Accessory", p => p.Accessory = 4);
            Invalid("Shortcuts", p => p.Shortcuts = null);
            Invalid("Shortcuts", p => p.Shortcuts = new string[0]);
            Invalid("Shortcuts", p => p.Shortcuts = new[] { "/home", "/home" });
            Invalid("Shortcuts", p => p.Shortcuts = Preferences.Catalog.Take(7).Select(s => s.Path).ToArray());
            Invalid("Shortcuts", p => p.Shortcuts = new[] { "/settings" });
            foreach (string value in new[] { null, "ihomy.top", "file:///test", "https://", "ftp://example.org",
                "https://user:pw@example.org", "https://@example.org", "https://example.org:", "https://example.org:65536",
                "https://example.org/../", "https://example.org?a", "https://example.org/#x", "https://a\\b" })
                Invalid("Site", p => p.Site = value);
            try
            {
                defaults.Link("//example.org");
                throw new Exception("Unregistered route opened");
            }
            catch (ArgumentException) { }

            string dir = Path.Combine(Path.GetTempPath(), "ihomy-pet-" + Guid.NewGuid().ToString("N"));
            string file = Path.Combine(dir, "settings.json");
            try
            {
                Check(Preferences.Load(file).Name == defaults.Name, "Missing file");
                defaults.Save(file);
                draft.Name = "麻薯🐾";
                draft.Species = Preferences.CatSpecies;
                draft.Coat = 3;
                draft.Accessory = 1;
                draft.Size = 200;
                draft.Speed = 20;
                draft.Roam = false;
                draft.Shortcuts = new[] { "/games", "/plan" };
                draft.Save(file);
                var loaded = Preferences.Load(file);
                Check(loaded.Name == draft.Name && loaded.Species == Preferences.CatSpecies
                    && loaded.Coat == 3 && loaded.Accessory == 1
                    && loaded.Size == 200 && loaded.Speed == 20 && !loaded.Roam
                    && loaded.Site == draft.Site && loaded.Shortcuts.SequenceEqual(draft.Shortcuts), "Settings round trip");
                string legacy = Regex.Replace(File.ReadAllText(file), "\"Species\":\\d+,?", "");
                File.WriteAllText(file, legacy);
                Check(Preferences.Load(file).Species == Preferences.DogSpecies, "Legacy settings default to dog");
                draft.Site = "file:///test";
                try
                {
                    draft.Save(file);
                    throw new Exception("Invalid site saved");
                }
                catch (InvalidOperationException) { }
                Check(Preferences.Load(file).Name == loaded.Name, "Invalid draft overwrote previous settings");
                string valid = File.ReadAllText(file);
                foreach (var broken in new[] { "", "{", "null", "{}", valid.Replace("200", "999"), new string(' ', 65537) })
                {
                    File.WriteAllText(file, broken);
                    Check(Preferences.Load(file).Name == defaults.Name, "Bad settings did not recover");
                }
                string session = Path.Combine(dir, "session");
                Check(!Session.Load(session), "Login starts signed out");
                Session.Save(session, true);
                Check(Session.Load(session), "Login state saved");
                Session.Save(session, false);
                Check(!Session.Load(session), "Logout clears login state");
                Check(Directory.GetFiles(dir).Length == 1, "Temporary files left behind");
            }
            finally
            {
                File.Delete(file);
                if (Directory.Exists(dir)) Directory.Delete(dir);
            }
        }
    }
}
