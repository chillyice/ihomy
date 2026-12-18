using System;
using System.IO;

namespace Ihomy.DesktopPet
{
    // A local hint of whether the embedded browser still has a login token.
    internal static class Session
    {
        private static readonly string FilePath = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "ihomy", "DesktopPet", "session");

        public static bool Load() { return Load(FilePath); }
        public static void Save(bool loggedIn) { Save(FilePath, loggedIn); }

        internal static bool Load(string path)
        {
            try
            {
                return File.ReadAllText(path).Trim() == "1";
            }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
            return false;
        }

        internal static void Save(string path, bool loggedIn)
        {
            try
            {
                if (loggedIn)
                {
                    Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(path)));
                    File.WriteAllText(path, "1");
                }
                else if (File.Exists(path))
                {
                    File.Delete(path);
                }
            }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
        }
    }
}
