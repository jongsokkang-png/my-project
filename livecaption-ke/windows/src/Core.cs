// 설정 저장/로드, 번역 엔진(Google 무료 / DeepL / OpenAI 호환·Ollama)
using System;
using System.Collections;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Text;
using System.Threading.Tasks;
using System.Web.Script.Serialization;

namespace LiveCaptionKE
{
    public class AppSettings
    {
        public string SourceLang { get; set; }      // "en" 또는 "ko" (입력 언어)
        public int Lines { get; set; }              // 2 또는 3 (고정 줄 수)
        public double FontSize { get; set; }
        public double BgOpacity { get; set; }       // 0.0 ~ 1.0 배경 불투명도
        public double Left { get; set; }
        public double Top { get; set; }
        public double Width { get; set; }
        public int DisplayMode { get; set; }        // 0 원문+번역, 1 번역만, 2 원문만
        public bool Topmost { get; set; }
        public bool MicOn { get; set; }
        public string MicDeviceId { get; set; }     // 사용자가 고른 마이크(시작 시 Windows 기본 녹음 장치로 지정). 비어 있으면 Windows 기본값 사용
        public string MicDeviceName { get; set; }
        public string Engine { get; set; }          // Google, DeepL, OpenAI
        public string DeepLKey { get; set; }
        public string OpenAIBase { get; set; }
        public string OpenAIKey { get; set; }
        public string OpenAIModel { get; set; }
        public string FontFamily { get; set; }
        public string SourceColor { get; set; }
        public string TransColor { get; set; }
        public bool TextShadow { get; set; }
        public bool SaveLog { get; set; }
        public bool CloseLiveCaptionsOnExit { get; set; }
        public int TranslateIntervalMs { get; set; }

        public AppSettings()
        {
            SourceLang = "en"; Lines = 2; FontSize = 24; BgOpacity = 0.55;
            Left = -1; Top = -1; Width = -1; DisplayMode = 0; Topmost = true; MicOn = true; MicDeviceId = ""; MicDeviceName = "";
            Engine = "Google"; DeepLKey = ""; OpenAIBase = "https://api.openai.com/v1"; OpenAIKey = ""; OpenAIModel = "gpt-4o-mini";
            FontFamily = "Malgun Gothic"; SourceColor = "#FFFFFF"; TransColor = "#FFE873";
            TextShadow = true; SaveLog = true; CloseLiveCaptionsOnExit = true; TranslateIntervalMs = 600;
        }

        public static string Dir
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "LiveCaptionKE"); }
        }
        static string FilePath { get { return Path.Combine(Dir, "settings.json"); } }

        public static AppSettings Load()
        {
            try
            {
                if (File.Exists(FilePath))
                {
                    var s = new JavaScriptSerializer().Deserialize<AppSettings>(File.ReadAllText(FilePath, Encoding.UTF8));
                    if (s != null) { s.Fix(); return s; }
                }
            }
            catch { }
            return new AppSettings();
        }

        public void Save()
        {
            try
            {
                Directory.CreateDirectory(Dir);
                File.WriteAllText(FilePath, new JavaScriptSerializer().Serialize(this), Encoding.UTF8);
            }
            catch { }
        }

        void Fix()
        {
            if (SourceLang != "ko") SourceLang = "en";
            if (Lines < 1 || Lines > 5) Lines = 2;
            FontSize = Math.Max(10, Math.Min(96, FontSize));
            BgOpacity = Math.Max(0, Math.Min(1, BgOpacity));
            if (DisplayMode < 0 || DisplayMode > 2) DisplayMode = 0;
            if (string.IsNullOrEmpty(Engine)) Engine = "Google";
            if (TranslateIntervalMs < 200) TranslateIntervalMs = 200;
            if (string.IsNullOrEmpty(FontFamily)) FontFamily = "Malgun Gothic";
        }

        public string TargetLang { get { return SourceLang == "ko" ? "en" : "ko"; } }
    }

    public class Translator
    {
        static readonly HttpClient http;
        static int googleIndex;
        static readonly string[] googleUrls = new string[]
        {
            "https://translate.google.com/translate_a/single?client=gtx&dt=t&sl={0}&tl={1}&q={2}",
            "https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl={0}&tl={1}&q={2}",
            "https://translate.googleapis.com/translate_a/single?client=gtx&dt=t&sl={0}&tl={1}&q={2}",
        };

        static Translator()
        {
            ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12 | (SecurityProtocolType)12288; // TLS1.3
            http = new HttpClient();
            http.Timeout = TimeSpan.FromSeconds(8);
            http.DefaultRequestHeaders.TryAddWithoutValidation("User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36");
        }

        readonly AppSettings s;
        public Translator(AppSettings settings) { s = settings; }

        public async Task<string> TranslateAsync(string text, string from, string to)
        {
            if (string.IsNullOrWhiteSpace(text)) return "";
            switch (s.Engine)
            {
                case "DeepL": return await DeepL(text, from, to);
                case "OpenAI": return await OpenAI(text, from, to);
                default: return await Google(text, from, to);
            }
        }

        async Task<string> Google(string text, string from, string to)
        {
            Exception last = null;
            for (int attempt = 0; attempt < googleUrls.Length; attempt++)
            {
                int idx = googleIndex % googleUrls.Length;
                string url = string.Format(googleUrls[idx], from, to, Uri.EscapeDataString(text));
                try
                {
                    var resp = await http.GetAsync(url);
                    if (!resp.IsSuccessStatusCode) throw new Exception("HTTP " + (int)resp.StatusCode);
                    string body = await resp.Content.ReadAsStringAsync();
                    return ParseGoogle(body);
                }
                catch (Exception ex)
                {
                    last = ex;
                    googleIndex = idx + 1;   // 다음 엔드포인트로 전환
                }
            }
            throw last ?? new Exception("번역 실패");
        }

        static string ParseGoogle(string body)
        {
            object o = new JavaScriptSerializer().DeserializeObject(body);
            var arr = o as object[];
            if (arr == null || arr.Length == 0) return "";
            // dict-chrome-ex: ["번역"] 또는 [["번역","en"]]
            if (arr[0] is string) return (string)arr[0];
            var first = arr[0] as object[];
            if (first == null) return "";
            if (first.Length > 0 && first[0] is string) return (string)first[0];
            var sb = new StringBuilder();
            foreach (var seg in first)
            {
                var sa = seg as object[];
                if (sa != null && sa.Length > 0 && sa[0] is string) sb.Append((string)sa[0]);
            }
            return sb.ToString();
        }

        async Task<string> DeepL(string text, string from, string to)
        {
            if (string.IsNullOrWhiteSpace(s.DeepLKey)) throw new Exception("DeepL API 키를 설정하세요");
            string host = s.DeepLKey.Trim().EndsWith(":fx") ? "https://api-free.deepl.com" : "https://api.deepl.com";
            var req = new HttpRequestMessage(HttpMethod.Post, host + "/v2/translate");
            req.Headers.TryAddWithoutValidation("Authorization", "DeepL-Auth-Key " + s.DeepLKey.Trim());
            req.Content = new FormUrlEncodedContent(new[]
            {
                new KeyValuePair<string, string>("text", text),
                new KeyValuePair<string, string>("source_lang", from.ToUpperInvariant()),
                new KeyValuePair<string, string>("target_lang", to == "en" ? "EN-US" : "KO"),
            });
            var resp = await http.SendAsync(req);
            string body = await resp.Content.ReadAsStringAsync();
            if (!resp.IsSuccessStatusCode) throw new Exception("DeepL HTTP " + (int)resp.StatusCode);
            var d = new JavaScriptSerializer().DeserializeObject(body) as Dictionary<string, object>;
            var list = d["translations"] as object[];
            return (string)((Dictionary<string, object>)list[0])["text"];
        }

        async Task<string> OpenAI(string text, string from, string to)
        {
            string baseUrl = (s.OpenAIBase ?? "").Trim().TrimEnd('/');
            if (baseUrl.Length == 0) baseUrl = "https://api.openai.com/v1";
            string fromName = from == "ko" ? "Korean" : "English";
            string toName = to == "ko" ? "Korean" : "English";
            var payload = new Dictionary<string, object>
            {
                { "model", s.OpenAIModel },
                { "temperature", 0 },
                { "messages", new object[]
                    {
                        new Dictionary<string, object> { { "role", "system" }, { "content",
                            "You are a real-time subtitle translator. Translate the " + fromName + " speech transcript the user sends into natural, concise " + toName +
                            ". The transcript may be an incomplete sentence; translate it as-is. Output only the translation, nothing else." } },
                        new Dictionary<string, object> { { "role", "user" }, { "content", text } },
                    }
                },
            };
            var req = new HttpRequestMessage(HttpMethod.Post, baseUrl + "/chat/completions");
            if (!string.IsNullOrWhiteSpace(s.OpenAIKey)) req.Headers.TryAddWithoutValidation("Authorization", "Bearer " + s.OpenAIKey.Trim());
            req.Content = new StringContent(new JavaScriptSerializer().Serialize(payload), Encoding.UTF8, "application/json");
            var resp = await http.SendAsync(req);
            string body = await resp.Content.ReadAsStringAsync();
            if (!resp.IsSuccessStatusCode) throw new Exception("API HTTP " + (int)resp.StatusCode);
            var d = new JavaScriptSerializer().DeserializeObject(body) as Dictionary<string, object>;
            var choices = d["choices"] as object[];
            var msg = ((Dictionary<string, object>)choices[0])["message"] as Dictionary<string, object>;
            return ((string)msg["content"]).Trim();
        }
    }

    public class HistoryEntry
    {
        public DateTime Time;
        public string Source;
        public string Translation;
        public string Key;
    }
}
