using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Web.Script.Serialization;

namespace Ihomy.DesktopPet
{
    internal sealed class Session
    {
        public readonly string Access, Refresh, UserId, DisplayName;
        public readonly bool MustChangePassword;
        public readonly DateTime RenewAt;

        private Session(string refresh, string id, string name, string access = null,
            bool restricted = false, int seconds = 0)
        {
            Refresh = refresh;
            UserId = id;
            DisplayName = name;
            Access = access;
            MustChangePassword = restricted;
            RenewAt = DateTime.UtcNow.AddSeconds(seconds - 30);
        }

        private static string Text(Dictionary<string, object> data, string key)
        {
            object value;
            return data != null && data.TryGetValue(key, out value)
                ? Convert.ToString(value, CultureInfo.InvariantCulture) : null;
        }

        public static Session Parse(object response)
        {
            var data = response as Dictionary<string, object>;
            object item;
            var user = data != null && data.TryGetValue("user", out item) ? item as Dictionary<string, object> : null;
            string id = Text(user, "id"), name = Text(user, "nickname");
            string access = Text(data, "accessToken"), refresh = Text(data, "refreshToken");
            if (string.IsNullOrWhiteSpace(name)) name = Text(user, "username");
            bool restricted = user != null && user.TryGetValue("mustChangePassword", out item) && true.Equals(item);
            int seconds;
            if (string.IsNullOrWhiteSpace(access) || string.IsNullOrWhiteSpace(id)
                || !int.TryParse(Text(data, "expiresIn"), out seconds) || seconds <= 0
                || (!restricted && string.IsNullOrWhiteSpace(refresh)))
                throw new InvalidOperationException(Ui.T("登录响应不完整，请检查站点地址。", "Incomplete sign-in response. Check your site URL."));
            return new Session(restricted ? null : refresh, id, name ?? id, access, restricted, seconds);
        }

        // Only the refresh token and display identity survive a restart. Never persist a
        // password, access token or a password-change-only session.
        internal sealed class Store
        {
            private readonly byte[] entropy;
            private readonly string file;

            public Store(string directory, string origin)
            {
                using (var hash = SHA256.Create())
                    entropy = hash.ComputeHash(Encoding.UTF8.GetBytes("ihomy/DesktopPet/" + origin));
                file = Path.Combine(directory, "native-" + BitConverter.ToString(entropy).Replace("-", "") + ".bin");
            }

            public Session Load()
            {
                try
                {
                    if (!File.Exists(file) || new FileInfo(file).Length > 65536) return null;
                    byte[] plain = ProtectedData.Unprotect(File.ReadAllBytes(file), entropy, DataProtectionScope.CurrentUser);
                    var fields = new JavaScriptSerializer().Deserialize<string[]>(Encoding.UTF8.GetString(plain));
                    if (fields != null && fields.Length == 3 && !string.IsNullOrWhiteSpace(fields[0])
                        && !string.IsNullOrWhiteSpace(fields[1]))
                        return new Session(fields[0], fields[1], fields[2]);
                }
                catch (CryptographicException) { }
                catch (IOException) { }
                catch (UnauthorizedAccessException) { }
                catch (ArgumentException) { }
                catch (InvalidOperationException) { }
                return null;
            }

            public void Save(Session session)
            {
                try
                {
                    if (session == null || session.MustChangePassword)
                    {
                        if (File.Exists(file)) File.Delete(file);
                        return;
                    }
                    var json = new JavaScriptSerializer().Serialize(new[] { session.Refresh, session.UserId, session.DisplayName });
                    var cipher = ProtectedData.Protect(Encoding.UTF8.GetBytes(json), entropy, DataProtectionScope.CurrentUser);
                    Directory.CreateDirectory(Path.GetDirectoryName(file));
                    string temp = file + "." + Guid.NewGuid().ToString("N");
                    try
                    {
                        File.WriteAllBytes(temp, cipher);
                        if (File.Exists(file)) File.Replace(temp, file, null);
                        else File.Move(temp, file);
                    }
                    finally { File.Delete(temp); }
                }
                catch (CryptographicException) { throw StorageError(); }
                catch (IOException) { throw StorageError(); }
                catch (UnauthorizedAccessException) { throw StorageError(); }
            }

            private static Exception StorageError()
            {
                return new InvalidOperationException(Ui.T("无法更新本机登录状态，请检查存储权限。",
                    "Cannot update the saved session. Check storage permissions."));
            }
        }
    }
}
