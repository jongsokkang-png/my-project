// 라이브 캡션 텍스트를 문장 단위로 나누고, 문장별 번역을 캐시해서 번역 자막이 깜빡이지 않게 이어 붙인다
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;

namespace LiveCaptionKE
{
    public class CaptionEngine
    {
        const int MaxSegments = 8;
        readonly AppSettings s;
        readonly Translator tr;
        readonly Dictionary<string, string> cache = new Dictionary<string, string>();
        readonly Dictionary<string, string> prefixMap = new Dictionary<string, string>();
        readonly HashSet<string> pending = new HashSet<string>();
        readonly Dictionary<string, DateTime> failedUntil = new Dictionary<string, DateTime>();
        bool partialInFlight;
        DateTime lastPartialReq = DateTime.MinValue;
        string currentRaw = "";
        int generation;

        public readonly List<HistoryEntry> History = new List<HistoryEntry>();
        public int HistoryVersion;
        public string SourceDisplay = "";
        public string TransDisplay = "";
        public event Action Updated;
        public event Action<string> Error;

        readonly string logPath;
        int savedVersion = -1;

        public CaptionEngine(AppSettings settings)
        {
            s = settings;
            tr = new Translator(settings);
            string dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments), "LiveCaptionKE");
            logPath = Path.Combine(dir, "자막기록_" + DateTime.Now.ToString("yyyyMMdd_HHmmss") + ".txt");
        }

        public static string LogDir
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments), "LiveCaptionKE"); }
        }

        public void Reset(bool clearText)
        {
            generation++;
            pending.Clear();
            partialInFlight = false;
            lastPartialReq = DateTime.MinValue;
            if (clearText)
            {
                currentRaw = "";
                SourceDisplay = ""; TransDisplay = "";
                var h = Updated; if (h != null) h();
            }
            else Process();
        }

        public void OnCaption(string raw) { currentRaw = raw ?? ""; Process(); }
        public void Tick() { if (currentRaw.Length > 0) Process(); }

        public static List<string> Split(string raw)
        {
            var list = new List<string>();
            foreach (var line in raw.Replace("\r", "").Split('\n'))
            {
                string l = Regex.Replace(line, @"\s+([.,?!])", "$1").Trim();
                if (l.Length == 0) continue;
                foreach (var part in Regex.Split(l, @"(?<=[.!?。？！])\s+"))
                {
                    string p = part.Trim();
                    if (p.Length > 0) list.Add(p);
                }
            }
            return list;
        }

        string PrefixKey(string seg)
        {
            string n = Regex.Replace(seg.ToLowerInvariant(), @"[^\p{L}\p{N}]", "");
            return s.SourceLang + ":" + (n.Length > 10 ? n.Substring(0, 10) : n);
        }

        void Process()
        {
            var segs = Split(currentRaw);
            if (segs.Count > MaxSegments) segs = segs.Skip(segs.Count - MaxSegments).ToList();
            string from = s.SourceLang, to = s.TargetLang;
            var parts = new List<string>();
            for (int i = 0; i < segs.Count; i++)
            {
                bool isLast = i == segs.Count - 1;
                string seg = segs[i];
                string key = from + ">" + to + ":" + s.Engine + ":" + seg;
                string t;
                if (cache.TryGetValue(key, out t))
                {
                    parts.Add(t);
                    if (!isLast) AddHistory(seg, t);
                    continue;
                }
                if (s.DisplayMode != 2)
                {
                    if (isLast) RequestPartial(seg, key, from, to);
                    else RequestFull(seg, key, from, to);
                }
                string fb;
                if (prefixMap.TryGetValue(PrefixKey(seg), out fb)) parts.Add(fb);
            }
            SourceDisplay = string.Join(" ", segs);
            TransDisplay = string.Join(" ", parts);
            var h = Updated; if (h != null) h();
        }

        void RequestFull(string seg, string key, string from, string to)
        {
            if (pending.Contains(key)) return;
            DateTime until;
            if (failedUntil.TryGetValue(key, out until) && until > DateTime.Now) return;
            pending.Add(key);
            Run(seg, key, from, to, false);
        }

        void RequestPartial(string seg, string key, string from, string to)
        {
            if (partialInFlight || pending.Contains(key)) return;
            if ((DateTime.Now - lastPartialReq).TotalMilliseconds < s.TranslateIntervalMs) return;
            partialInFlight = true;
            lastPartialReq = DateTime.Now;
            pending.Add(key);
            Run(seg, key, from, to, true);
        }

        async void Run(string seg, string key, string from, string to, bool partial)
        {
            int gen = generation;
            try
            {
                string res = await tr.TranslateAsync(seg, from, to);
                if (gen != generation) return;
                if (cache.Count > 3000) cache.Clear();
                if (prefixMap.Count > 3000) prefixMap.Clear();
                cache[key] = res;
                prefixMap[PrefixKey(seg)] = res;
                var eh = Error; if (eh != null) eh("");
            }
            catch (Exception ex)
            {
                if (gen != generation) return;
                failedUntil[key] = DateTime.Now.AddSeconds(3);
                if (partial) lastPartialReq = DateTime.Now.AddSeconds(2);
                var eh = Error; if (eh != null) eh("번역 오류: " + ex.Message);
            }
            finally
            {
                if (gen == generation)
                {
                    pending.Remove(key);
                    if (partial) partialInFlight = false;
                }
            }
            if (gen == generation) Process();
        }

        void AddHistory(string seg, string t)
        {
            string pk = PrefixKey(seg);
            int start = Math.Max(0, History.Count - 15);
            for (int i = History.Count - 1; i >= start; i--)
            {
                var e = History[i];
                if (e.Source == seg) return;
                if (e.Key == pk)
                {
                    e.Source = seg; e.Translation = t; HistoryVersion++;
                    return;
                }
            }
            History.Add(new HistoryEntry { Time = DateTime.Now, Source = seg, Translation = t, Key = pk });
            if (History.Count > 5000) History.RemoveAt(0);
            HistoryVersion++;
        }

        public string HistoryText()
        {
            var sb = new StringBuilder();
            foreach (var e in History)
            {
                sb.Append('[').Append(e.Time.ToString("HH:mm:ss")).Append("] ").AppendLine(e.Source);
                sb.Append("           → ").AppendLine(e.Translation);
            }
            return sb.ToString();
        }

        public void SaveLog(bool force)
        {
            if (!s.SaveLog && !force) return;
            if (History.Count == 0 || savedVersion == HistoryVersion) return;
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(logPath));
                File.WriteAllText(logPath, HistoryText(), new UTF8Encoding(true));
                savedVersion = HistoryVersion;
            }
            catch { }
        }

        public void ClearHistory() { History.Clear(); HistoryVersion++; }
    }
}
