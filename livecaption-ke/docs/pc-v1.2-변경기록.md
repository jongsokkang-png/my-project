# LiveCaption KE PC v1.2 변경 기록 (2026-10-18)

현재 PC판에 빠져 있는 하이브리드 번역·문맥·용어집·요금 추적을 넣을 때 참고하는 기록. 실행용 스크립트가 아니다.

## Add hybrid routing and context to PC engine
```powershell
$f=(Resolve-Path "src\CaptionEngine.cs").Path; $c=[IO.File]::ReadAllText($f)
$pairs = @(
 @('                string key = from + ">" + to + ":" + s.Engine + ":" + seg;', '                string engine = EngineFor(isLast);
                string key = from + ">" + to + ":" + engine + ":" + s.OpenAIModel + ":" + seg;'),
 @('                    if (isLast) RequestPartial(seg, key, from, to);
                    else RequestFull(seg, key, from, to);', '                    // 맥락: 이 문장 앞의 문장 최대 3개 (OpenAI/DeepL 번역 품질 향상)
                    string ctx = string.Join(" ", segs.Skip(Math.Max(0, i - 3)).Take(Math.Min(i, 3)));
                    if (isLast) RequestPartial(seg, key, from, to, engine, ctx);
                    else RequestFull(seg, key, from, to, engine, ctx);'),
 @('        void RequestFull(string seg, string key, string from, string to)', '        // 하이브리드: 진행 중 문장은 빠른 무료 Google, 확정 문장은 OpenAI
        string EngineFor(bool partial)
        {
            if (s.Engine == "Hybrid") return partial ? "Google" : "OpenAI";
            return s.Engine;
        }

        void RequestFull(string seg, string key, string from, string to, string engine, string ctx)'),
 @('            Run(seg, key, from, to, false);', '            Run(seg, key, from, to, engine, ctx, false);'),
 @('        void RequestPartial(string seg, string key, string from, string to)', '        void RequestPartial(string seg, string key, string from, string to, string engine, string ctx)'),
 @('            Run(seg, key, from, to, true);', '            Run(seg, key, from, to, engine, ctx, true);'),
 @('        async void Run(string seg, string key, string from, string to, bool partial)', '        async void Run(string seg, string key, string from, string to, string engine, string ctx, bool partial)'),
 @('                string res = await tr.TranslateAsync(seg, from, to);', '                string res = await tr.TranslateAsync(seg, from, to, engine, ctx);')
)
foreach($p in $pairs){ $a=$p[0].Replace("`r`n","`n"); $b=$p[1].Replace("`r`n","`n"); if(-not $c.Contains($a)){ $a=$a.Replace("`n","`r`n"); $b=$b.Replace("`n","`r`n") }; if(-not $c.Contains($a)){ throw "missing: $a" }; $c=$c.Replace($a,$b) }
[IO.File]::WriteAllText($f,$c,(New-Object Text.UTF8Encoding($true))); "ok"
```

## Update PC settings and translator signatures
```powershell
$f=(Resolve-Path "src\Core.cs").Path; $c=[IO.File]::ReadAllText($f).Replace("`r`n","`n")
function Rep([string]$a,[string]$b){ $a=$a.Replace("`r`n","`n"); $b=$b.Replace("`r`n","`n"); if(-not $script:c.Contains($a)){ throw "missing: $a" }; $script:c=$script:c.Replace($a,$b) }
Rep '        public string Engine { get; set; }          // Google, DeepL, OpenAI' '        public string Engine { get; set; }          // Google, DeepL, OpenAI, Hybrid(진행 중 Google + 확정 OpenAI)
        public string Glossary { get; set; }        // 줄마다 "원문=번역"
        public string UsageMonth { get; set; }      // OpenAI 사용량(예상 요금) 월별 누적
        public double UsageCost { get; set; }
        public long UsageIn { get; set; }
        public long UsageOut { get; set; }
        public long UsageCalls { get; set; }'
Rep 'OpenAIModel = "gpt-4o-mini";' 'OpenAIModel = "gpt-4.1-mini"; Glossary = ""; UsageMonth = "";'
Rep @'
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
'@ @'
        public Task<string> TranslateAsync(string text, string from, string to)
        {
            return TranslateAsync(text, from, to, s.Engine == "Hybrid" ? "OpenAI" : s.Engine, "");
        }

        /// <summary>engine: Google / DeepL / OpenAI, context: 앞 문장(번역하지 않고 맥락으로만 사용)</summary>
        public async Task<string> TranslateAsync(string text, string from, string to, string engine, string context)
        {
            if (string.IsNullOrWhiteSpace(text)) return "";
            switch (engine)
            {
                case "DeepL": return await DeepL(text, from, to, context);
                case "OpenAI": return await OpenAI(text, from, to, context);
                default: return await Google(text, from, to);
            }
        }

        // OpenAI 공식 가격표(2026-10 기준) USD / 1M 토큰: {입력, 출력}
        static readonly Dictionary<string, double[]> prices = new Dictionary<string, double[]>
        {
            { "gpt-4o-mini", new[] { 0.15, 0.60 } }, { "gpt-4.1-nano", new[] { 0.10, 0.40 } },
            { "gpt-4.1-mini", new[] { 0.40, 1.60 } }, { "gpt-4.1", new[] { 2.00, 8.00 } },
            { "gpt-5-nano", new[] { 0.05, 0.40 } }, { "gpt-5-mini", new[] { 0.25, 2.00 } }, { "gpt-5", new[] { 1.25, 10.00 } },
            { "gpt-5.4-nano", new[] { 0.20, 1.25 } }, { "gpt-5.4-mini", new[] { 0.75, 4.50 } }, { "gpt-5.6-luna", new[] { 0.20, 1.20 } },
        };

        void AddUsage(string model, int inTok, int outTok)
        {
            string month = DateTime.Now.ToString("yyyyMM");
            if (s.UsageMonth != month) { s.UsageMonth = month; s.UsageCost = 0; s.UsageIn = 0; s.UsageOut = 0; s.UsageCalls = 0; }
            double[] p;
            if (prices.TryGetValue(model, out p)) s.UsageCost += (inTok * p[0] + outTok * p[1]) / 1000000.0;
            s.UsageIn += inTok; s.UsageOut += outTok; s.UsageCalls++;
        }

        public static string UsageSummary(AppSettings s)
        {
            if (s.UsageMonth != DateTime.Now.ToString("yyyyMM") || s.UsageCalls == 0) return "이번 달 OpenAI 사용량: 없음";
            return string.Format("이번 달 OpenAI 예상 요금: ${0:0.000}  (호출 {1:N0}회, 토큰 입력 {2:N0} / 출력 {3:N0})",
                s.UsageCost, s.UsageCalls, s.UsageIn, s.UsageOut);
        }
'@
Rep '        async Task<string> DeepL(string text, string from, string to)' '        async Task<string> DeepL(string text, string from, string to, string context)'
Rep @'
                new KeyValuePair<string, string>("target_lang", to == "en" ? "EN-US" : "KO"),
            });
'@ @'
                new KeyValuePair<string, string>("target_lang", to == "en" ? "EN-US" : "KO"),
                new KeyValuePair<string, string>("context", context ?? ""),
            });
'@
Rep '        async Task<string> OpenAI(string text, string from, string to)' '        async Task<string> OpenAI(string text, string from, string to, string context)'
[IO.File]::WriteAllText($f,$c,(New-Object Text.UTF8Encoding($true))); "ok"; Select-String -Path $f -Pattern "string fromName" -Context 0,40 | % { $_.Context.PostContext } | Select -First 40
```

## Core.cs
기존:
```csharp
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
```
변경:
```csharp
            string model = string.IsNullOrWhiteSpace(s.OpenAIModel) ? "gpt-4.1-mini" : s.OpenAIModel.Trim();
            var sys = new StringBuilder();
            sys.Append("You are a professional real-time subtitle translator. Translate the " + fromName + " speech-recognition transcript into natural, fluent " + toName + " subtitles. ");
            sys.Append("The transcript may contain recognition errors or be an incomplete sentence: infer the intended meaning from context, keep it concise, and do not add explanations. ");
            sys.Append("Output only the translation.");
            var glossary = new List<string>();
            foreach (var line in (s.Glossary ?? "").Split('\n'))
                if (line.Contains("=")) glossary.Add(line.Trim());
            if (glossary.Count > 0) sys.Append("\nGlossary (source = target), always use these:\n").Append(string.Join("\n", glossary));
            string user = string.IsNullOrWhiteSpace(context) ? text
                : "Previous sentences (context only, do not translate):\n" + context + "\n\nTranslate this:\n" + text;
            var payload = new Dictionary<string, object>
            {
                { "model", model },
                { "messages", new object[]
                    {
                        new Dictionary<string, object> { { "role", "system" }, { "content", sys.ToString() } },
                        new Dictionary<string, object> { { "role", "user" }, { "content", user } },
                    }
                },
            };
            // gpt-5 계열은 추론 모델: 지연을 줄이려 추론 최소화, temperature 미지원
            if (model == "gpt-5" || model == "gpt-5-mini" || model == "gpt-5-nano") payload["reasoning_effort"] = "minimal";
            else if (!model.StartsWith("gpt-5") && !model.StartsWith("o")) payload["temperature"] = 0;
```

## Core.cs
기존:
```csharp
            if (!resp.IsSuccessStatusCode) throw new Exception("API HTTP " + (int)resp.StatusCode);
            var d = new JavaScriptSerializer().DeserializeObject(body) as Dictionary<string, object>;
            var choices = d["choices"] as object[];
```
변경:
```csharp
            if (!resp.IsSuccessStatusCode) throw new Exception("API HTTP " + (int)resp.StatusCode + " " + ErrorMessage(body));
            var d = new JavaScriptSerializer().DeserializeObject(body) as Dictionary<string, object>;
            object usageObj;
            if (d.TryGetValue("usage", out usageObj))
            {
                var u = usageObj as Dictionary<string, object>;
                if (u != null) AddUsage(model, Convert.ToInt32(u["prompt_tokens"]), Convert.ToInt32(u["completion_tokens"]));
            }
            var choices = d["choices"] as object[];
```

## Core.cs
기존:
```csharp
                new KeyValuePair<string, string>("context", context ?? ""),
            });
```
변경:
```csharp
            }.Concat(string.IsNullOrWhiteSpace(context) ? new KeyValuePair<string, string>[0]
                     : new[] { new KeyValuePair<string, string>("context", context) }));
```

## Core.cs
기존:
```csharp
        public static string UsageSummary(AppSettings s)
```
변경:
```csharp
        static string ErrorMessage(string body)
        {
            try
            {
                var d = new JavaScriptSerializer().DeserializeObject(body) as Dictionary<string, object>;
                var e = d["error"] as Dictionary<string, object>;
                return "(" + e["message"] + ")";
            }
            catch { return ""; }
        }

        public static string UsageSummary(AppSettings s)
```

## Add Linq using, find settings UI lines
```powershell
$f=(Resolve-Path "src\Core.cs").Path; $c=[IO.File]::ReadAllText($f); if(-not $c.Contains("using System.Linq;")){ $c=$c.Replace("using System.IO;","using System.IO;`r`nusing System.Linq;"); [IO.File]::WriteAllText($f,$c,(New-Object Text.UTF8Encoding($true))) }; Select-String -Path src\Windows.cs -Pattern "engine\.|Engine|oaModel|Row\(""모델""" | % { "$($_.LineNumber): $($_.Line.Trim())" }
```

## Windows.cs
기존:
```csharp
            engine.Items.Add("OpenAI 호환 API (OpenAI / Ollama 등)");
            engine.SelectedIndex = s.Engine == "DeepL" ? 1 : (s.Engine == "OpenAI" ? 2 : 0);
```
변경:
```csharp
            engine.Items.Add("OpenAI 호환 API (모든 문장, 비용 큼)");
            engine.Items.Add("하이브리드 ★추천 (진행 중: Google, 확정 문장: OpenAI + 앞 문장 맥락)");
            engine.SelectedIndex = s.Engine == "DeepL" ? 1 : (s.Engine == "OpenAI" ? 2 : (s.Engine == "Hybrid" ? 3 : 0));
```

## Windows.cs
기존:
```csharp
            oaModel = new TextBox { Text = s.OpenAIModel };
            Row("모델", oaModel);
```
변경:
```csharp
            oaModel = new TextBox { Text = s.OpenAIModel, ToolTip = "추천 gpt-4.1-mini · 최저가 gpt-4o-mini · 고품질 gpt-4.1" };
            Row("모델 (추천 gpt-4.1-mini)", oaModel);
            glossary = new TextBox { Text = s.Glossary ?? "", AcceptsReturn = true, Height = 64, TextWrapping = TextWrapping.Wrap,
                VerticalScrollBarVisibility = ScrollBarVisibility.Auto, ToolTip = "한 줄에 하나씩 원문=번역 (예: 갤럭시=Galaxy)" };
            Row("용어집 (원문=번역)", glossary);
            var usage = new TextBlock { Text = Translator.UsageSummary(s), TextWrapping = TextWrapping.Wrap, Foreground = Brushes.DimGray };
            var usageReset = new Button { Content = "초기화", Padding = new Thickness(8, 1, 8, 1), Margin = new Thickness(8, 0, 0, 0) };
            usageReset.Click += (o, e) => { s.UsageCost = 0; s.UsageIn = 0; s.UsageOut = 0; s.UsageCalls = 0; usage.Text = Translator.UsageSummary(s); };
            var up = new DockPanel();
            DockPanel.SetDock(usageReset, Dock.Right);
            up.Children.Add(usageReset);
            up.Children.Add(usage);
            Row("사용량", up);
```

## Windows.cs
기존:
```csharp
            t.Engine = engine.SelectedIndex == 1 ? "DeepL" : (engine.SelectedIndex == 2 ? "OpenAI" : "Google");
```
변경:
```csharp
            t.Engine = engine.SelectedIndex == 1 ? "DeepL" : (engine.SelectedIndex == 2 ? "OpenAI" : (engine.SelectedIndex == 3 ? "Hybrid" : "Google"));
            t.Glossary = glossary.Text;
```

## Windows.cs
기존:
```csharp
        TextBox deeplKey, oaBase, oaKey, oaModel, srcColor, trColor, interval;
```
변경:
```csharp
        TextBox deeplKey, oaBase, oaKey, oaModel, srcColor, trColor, interval, glossary;
```
