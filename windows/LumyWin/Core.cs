using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Threading.Tasks;
using System.Web.Script.Serialization;

namespace LumyWin
{
    // ─── JSON без внешних пакетов (JavaScriptSerializer есть в .NET Framework) ───
    internal static class Json
    {
        private static readonly JavaScriptSerializer S = new JavaScriptSerializer { MaxJsonLength = int.MaxValue };

        public static string To(object o) { return S.Serialize(o); }
        public static object Parse(string s) { return S.DeserializeObject(s); }

        public static Dictionary<string, object> Obj(object o)
        {
            return o as Dictionary<string, object> ?? new Dictionary<string, object>();
        }

        public static object[] Arr(object o) { return o as object[] ?? new object[0]; }

        public static string Str(Dictionary<string, object> d, string k, string def = "")
        {
            object v;
            return d.TryGetValue(k, out v) && v != null ? Convert.ToString(v) : def;
        }

        public static bool Bool(Dictionary<string, object> d, string k, bool def = false)
        {
            object v;
            return d.TryGetValue(k, out v) && v is bool ? (bool)v : def;
        }

        public static long Long(Dictionary<string, object> d, string k, long def = 0)
        {
            object v;
            if (!d.TryGetValue(k, out v) || v == null) return def;
            try { return Convert.ToInt64(v); } catch { return def; }
        }
    }

    // ─── Где хранятся данные: %AppData%\Lumy ───
    internal static class Paths
    {
        public static readonly string Dir = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Lumy");

        public static string File(string name)
        {
            Directory.CreateDirectory(Dir);
            return Path.Combine(Dir, name);
        }
    }

    // ─── Подключения к чужим Lumy ───
    internal class Remote
    {
        public string Id { get; set; }
        public string Name { get; set; }
        public string Url { get; set; }
        public string Key { get; set; }
        public override string ToString() { return Name; }
    }

    internal static class RemoteStore
    {
        public static List<Remote> Items = new List<Remote>();

        public static string Normalize(string raw)
        {
            var u = (raw ?? "").Trim().TrimEnd('/');
            if (!u.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
                !u.StartsWith("https://", StringComparison.OrdinalIgnoreCase)) u = "http://" + u;
            if (!u.EndsWith("/v1")) u += "/v1";
            return u;
        }

        /// <summary>Ссылка lumy://join?url=…&amp;key=…&amp;name=… → (имя, адрес, ключ) или null.</summary>
        public static Tuple<string, string, string> ParseInvite(string link)
        {
            Uri u;
            if (!Uri.TryCreate((link ?? "").Trim(), UriKind.Absolute, out u)) return null;
            if (u.Scheme != "lumy" || !string.Equals(u.Host, "join", StringComparison.OrdinalIgnoreCase)) return null;
            string url = null, key = null, name = "Lumy друга";
            foreach (var part in u.Query.TrimStart('?').Split(new[] { '&' }, StringSplitOptions.RemoveEmptyEntries))
            {
                var kv = part.Split(new[] { '=' }, 2);
                var v = kv.Length > 1 ? Uri.UnescapeDataString(kv[1].Replace('+', ' ')) : "";
                if (kv[0] == "url") url = v; else if (kv[0] == "key") key = v; else if (kv[0] == "name") name = v;
            }
            return url == null || key == null ? null : Tuple.Create(name, url, key);
        }

        public static Remote Add(string name, string url, string key)
        {
            var r = new Remote
            {
                Id = Guid.NewGuid().ToString("N"),
                Name = string.IsNullOrWhiteSpace(name) ? "Lumy друга" : name.Trim(),
                Url = Normalize(url),
                Key = key.Trim()
            };
            Items.Add(r);
            Save();
            return r;
        }

        public static void Remove(Remote r) { Items.Remove(r); Save(); }

        public static void Load()
        {
            try
            {
                var f = Paths.File("remotes.json");
                if (!File.Exists(f)) return;
                Items = Json.Arr(Json.Parse(File.ReadAllText(f, Encoding.UTF8))).Select(o =>
                {
                    var d = Json.Obj(o);
                    return new Remote { Id = Json.Str(d, "id"), Name = Json.Str(d, "name"), Url = Json.Str(d, "url"), Key = Json.Str(d, "key") };
                }).ToList();
            }
            catch { Items = new List<Remote>(); }
        }

        public static void Save()
        {
            var list = Items.Select(r => new Dictionary<string, object>
            {
                { "id", r.Id }, { "name", r.Name }, { "url", r.Url }, { "key", r.Key }
            }).ToList();
            File.WriteAllText(Paths.File("remotes.json"), Json.To(list), Encoding.UTF8);
        }
    }

    // ─── Настройки оформления ───
    internal static class Prefs
    {
        public static string Accent = "#7C5CFF", Accent2 = "#4ECBFF";
        public static double FontSize = 13;

        public static void Load()
        {
            try
            {
                var f = Paths.File("settings.json");
                if (!File.Exists(f)) return;
                var d = Json.Obj(Json.Parse(File.ReadAllText(f, Encoding.UTF8)));
                Accent = Json.Str(d, "accent", Accent);
                Accent2 = Json.Str(d, "accent2", Accent2);
                var fs = Json.Long(d, "font", 13);
                FontSize = fs < 11 ? 11 : fs > 20 ? 20 : fs;
            }
            catch { }
        }

        public static void Save()
        {
            var d = new Dictionary<string, object> { { "accent", Accent }, { "accent2", Accent2 }, { "font", (long)FontSize } };
            File.WriteAllText(Paths.File("settings.json"), Json.To(d), Encoding.UTF8);
        }
    }

    // ─── Клиент API Lumy ───
    internal static class Api
    {
        public class Me
        {
            public string Name, Model;
            public bool Chat, Learn, Approval;
            public int Left;
        }

        static Api()
        {
            // Windows 8.1: включаем TLS 1.2 явно (нужен для https-туннелей, например trycloudflare)
            ServicePointManager.SecurityProtocol |= (SecurityProtocolType)3072;
        }

        private static string ErrorText(WebException e)
        {
            try
            {
                if (e.Response != null)
                    using (var rd = new StreamReader(e.Response.GetResponseStream(), Encoding.UTF8))
                    {
                        var msg = Json.Str(Json.Obj(Json.Obj(Json.Parse(rd.ReadToEnd()))["error"]), "message");
                        if (msg.Length > 0) return msg;
                    }
            }
            catch { }
            return e.Message;
        }

        private static Task<Dictionary<string, object>> Call(Remote r, string method, string path, object body)
        {
            return Task.Run(() =>
            {
                var req = (HttpWebRequest)WebRequest.Create(r.Url + path);
                req.Method = method;
                req.Timeout = 120000;
                req.UserAgent = "Lumy-Desk/0.5";
                req.Headers["Authorization"] = "Bearer " + r.Key;
                if (body != null)
                {
                    req.ContentType = "application/json";
                    var bytes = Encoding.UTF8.GetBytes(Json.To(body));
                    using (var s = req.GetRequestStream()) s.Write(bytes, 0, bytes.Length);
                }
                try
                {
                    using (var resp = (HttpWebResponse)req.GetResponse())
                    using (var rd = new StreamReader(resp.GetResponseStream(), Encoding.UTF8))
                        return Json.Obj(Json.Parse(rd.ReadToEnd()));
                }
                catch (WebException e) { throw new Exception(ErrorText(e)); }
            });
        }

        public static async Task<Me> GetMe(Remote r)
        {
            var d = await Call(r, "GET", "/me", null);
            return new Me
            {
                Name = Json.Str(d, "name"), Model = Json.Str(d, "model"),
                Chat = Json.Bool(d, "allow_chat"), Learn = Json.Bool(d, "allow_learn"),
                Approval = Json.Bool(d, "require_approval"), Left = (int)Json.Long(d, "learn_left", -1)
            };
        }

        public static async Task<string> Chat(Remote r, List<KeyValuePair<string, bool>> history)
        {
            var msgs = history.Skip(Math.Max(0, history.Count - 8)).Select(h => (object)new Dictionary<string, object>
            {
                { "role", h.Value ? "user" : "assistant" }, { "content", h.Key }
            }).ToList();
            var d = await Call(r, "POST", "/chat/completions", new Dictionary<string, object> { { "messages", msgs } });
            var choice = Json.Obj(Json.Arr(d["choices"]).First());
            return Json.Str(Json.Obj(choice["message"]), "content");
        }

        /// <summary>"learned" или "pending" (ждёт одобрения владельца).</summary>
        public static async Task<string> Learn(Remote r, string q, string a)
        {
            var d = await Call(r, "POST", "/learn", new Dictionary<string, object> { { "prompt", q }, { "completion", a } });
            return Json.Str(d, "status");
        }
    }

    // ─── Чтение файла .lumy (проверка подписи и просмотр памяти) ───
    internal class MemRow
    {
        public string Kind, Q, A, Source, Date;
        public bool Archived;
        public int Count;

        public string Title { get { return (Archived ? "архив" : Kind) + " · " + Date + " · " + Source; } }
        public string Body { get { return A.Length > 0 && A != Q ? Q + "  →  " + A : Q; } }
    }

    internal class LumyInfo
    {
        public string Name;
        public long Params, Vocab, Steps, Bytes;
        public DateTime Created;
        public List<MemRow> Memory = new List<MemRow>();
    }

    internal static class LumyFile
    {
        // тот же ключ, что в Android-версии
        private static readonly byte[] Secret = Encoding.UTF8.GetBytes("Lumy-sign@v1\u00B7" + "7f3a9c" + "42");

        public static LumyInfo Read(string path)
        {
            var b = File.ReadAllBytes(path);
            if (b.Length < 4 + 1 + 32 || b[0] != 'L' || b[1] != 'U' || b[2] != 'M' || b[3] != 'Y')
                throw new Exception("Это не файл .lumy");

            byte[] calc;
            using (var h = new HMACSHA256(Secret)) calc = h.ComputeHash(b, 0, b.Length - 32);
            int diff = 0;
            for (int i = 0; i < 32; i++) diff |= calc[i] ^ b[b.Length - 32 + i];
            if (diff != 0) throw new Exception("Подпись не совпала: файл изменён или создан не Lumy");

            int pos = 5, end = b.Length - 32;
            Func<int> len = () =>
            {
                if (pos + 4 > end) throw new Exception("Файл повреждён");
                int n = (b[pos] << 24) | (b[pos + 1] << 16) | (b[pos + 2] << 8) | b[pos + 3];
                pos += 4;
                if (n < 0 || pos + n > end) throw new Exception("Файл повреждён");
                return n;
            };
            Func<byte[]> blob = () => { int n = len(); var r = new byte[n]; Buffer.BlockCopy(b, pos, r, 0, n); pos += n; return r; };

            var header = Json.Obj(Json.Parse(Encoding.UTF8.GetString(blob())));
            pos += len();                                   // веса — для просмотра не нужны
            int vocabLen = len(); pos += vocabLen;          // словарь
            var memory = Json.Arr(Json.Parse(Encoding.UTF8.GetString(blob())));

            var info = new LumyInfo
            {
                Name = Json.Str(header, "name", "Lumy"), Params = Json.Long(header, "params"),
                Vocab = Json.Long(header, "vocab"), Steps = Json.Long(header, "steps"), Bytes = b.Length,
                Created = new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc).AddMilliseconds(Json.Long(header, "created")).ToLocalTime()
            };
            foreach (var o in memory)
            {
                var d = Json.Obj(o);
                var kind = Json.Str(d, "k");
                info.Memory.Add(new MemRow
                {
                    Kind = kind == "PAIR" ? "пара" : kind == "FACT" ? "факт" : kind == "NOTE" ? "заметка" : "реплика",
                    Q = Json.Str(d, "q"), A = Json.Str(d, "a"), Source = Json.Str(d, "s", "app"),
                    Archived = Json.Bool(d, "r"), Count = (int)Json.Long(d, "n", 1),
                    Date = new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc).AddMilliseconds(Json.Long(d, "t")).ToLocalTime().ToString("dd.MM.yy HH:mm")
                });
            }
            return info;
        }

        public static string ParamsLabel(long n)
        {
            if (n >= 1000000) return (n / 1000000.0).ToString("0.#", System.Globalization.CultureInfo.InvariantCulture) + "M";
            if (n >= 1000) return (n / 1000) + "k";
            return n.ToString();
        }
    }
}
