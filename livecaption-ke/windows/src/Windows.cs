// 설정 창, 자막 기록 창, 프로그램 진입점
using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Threading;

namespace LiveCaptionKE
{
    public class SettingsWindow : Window
    {
        readonly AppSettings s;
        readonly LiveCaptionsBridge lc;
        ComboBox engine, font;
        TextBox deeplKey, oaBase, oaKey, oaModel, srcColor, trColor, interval;
        CheckBox shadow, saveLog, closeLc;
        TextBlock testResult;
        Grid grid;
        int row;

        public SettingsWindow(AppSettings settings, LiveCaptionsBridge bridge)
        {
            s = settings; lc = bridge;
            Title = "LiveCaption KE 설정";
            Width = 560; SizeToContent = SizeToContent.Height;
            WindowStartupLocation = WindowStartupLocation.CenterOwner;
            ResizeMode = ResizeMode.NoResize;
            Topmost = true;
            FontFamily = new FontFamily("Malgun Gothic, Segoe UI");
            FontSize = 13;

            grid = new Grid { Margin = new Thickness(16) };
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(170) });
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });

            Header("번역");
            engine = new ComboBox();
            engine.Items.Add("Google 번역 (무료, 키 불필요)");
            engine.Items.Add("DeepL API");
            engine.Items.Add("OpenAI 호환 API (OpenAI / Ollama 등)");
            engine.SelectedIndex = s.Engine == "DeepL" ? 1 : (s.Engine == "OpenAI" ? 2 : 0);
            Row("번역 엔진", engine);
            deeplKey = new TextBox { Text = s.DeepLKey };
            Row("DeepL API 키", deeplKey);
            oaBase = new TextBox { Text = s.OpenAIBase };
            Row("API 주소 (Base URL)", oaBase);
            oaKey = new TextBox { Text = s.OpenAIKey };
            Row("API 키", oaKey);
            oaModel = new TextBox { Text = s.OpenAIModel };
            Row("모델", oaModel);
            interval = new TextBox { Text = s.TranslateIntervalMs.ToString() };
            Row("번역 갱신 간격 (ms)", interval);
            var testBtn = new Button { Content = "번역 테스트", Padding = new Thickness(10, 2, 10, 2), HorizontalAlignment = HorizontalAlignment.Left };
            testResult = new TextBlock { Margin = new Thickness(10, 0, 0, 0), VerticalAlignment = VerticalAlignment.Center, TextWrapping = TextWrapping.Wrap };
            testBtn.Click += async (o, e) =>
            {
                var tmp = new AppSettings();
                Collect(tmp);
                testResult.Text = "번역 중...";
                try
                {
                    string from = s.SourceLang, to = s.TargetLang;
                    string sample = from == "ko" ? "안녕하세요, 실시간 자막 테스트입니다." : "Hello, this is a live caption test.";
                    testResult.Text = await new Translator(tmp).TranslateAsync(sample, from, to);
                }
                catch (Exception ex) { testResult.Text = "실패: " + ex.Message; }
            };
            var tp = new DockPanel();
            tp.Children.Add(testBtn);
            tp.Children.Add(testResult);
            Row("", tp);

            Header("화면 표시");
            font = new ComboBox { IsEditable = true };
            foreach (var f in Fonts.SystemFontFamilies.Select(x => x.Source).OrderBy(x => x)) font.Items.Add(f);
            font.Text = s.FontFamily;
            Row("글꼴", font);
            srcColor = new TextBox { Text = s.SourceColor };
            Row("원문 글자색 (#RRGGBB)", srcColor);
            trColor = new TextBox { Text = s.TransColor };
            Row("번역 글자색 (#RRGGBB)", trColor);
            shadow = new CheckBox { Content = "글자 그림자 (밝은 배경에서도 잘 보이게)", IsChecked = s.TextShadow };
            Row("", shadow);

            Header("기타");
            saveLog = new CheckBox { Content = "자막 기록을 문서\\LiveCaptionKE 폴더에 자동 저장", IsChecked = s.SaveLog };
            Row("", saveLog);
            closeLc = new CheckBox { Content = "앱 종료 시 Windows 라이브 캡션도 함께 종료", IsChecked = s.CloseLiveCaptionsOnExit };
            Row("", closeLc);

            var tools = new WrapPanel();
            tools.Children.Add(SmallBtn("라이브 캡션 창 보이기", () => lc.SetVisible(true)));
            tools.Children.Add(SmallBtn("라이브 캡션 창 숨기기", () => lc.SetVisible(false)));
            tools.Children.Add(SmallBtn("Windows 언어 설정 열기", () => Open("ms-settings:regionlanguage")));
            tools.Children.Add(SmallBtn("기록 폴더 열기", () => { Directory.CreateDirectory(CaptionEngine.LogDir); Open(CaptionEngine.LogDir); }));
            Row("도구", tools);
            var help = new TextBlock
            {
                TextWrapping = TextWrapping.Wrap,
                Foreground = Brushes.DimGray,
                FontSize = 12,
                Margin = new Thickness(0, 6, 0, 0),
                Text = "• 음성 인식은 Windows 11 '라이브 캡션'을 사용합니다 (시스템 오디오 + 선택 시 마이크).\n" +
                       "• 라이브 캡션은 Windows 기본 녹음 장치만 듣습니다. 스피커폰·헤드셋 등 마이크가 여러 개면 자막창의 마이크 버튼을 오른쪽 클릭해 실제로 말하는 장치를 선택하세요.\n" +
                       "• 한국어 입력을 처음 쓰면 라이브 캡션 창이 나타나 한국어 음성 모델 다운로드를 요청할 수 있습니다.\n" +
                       "• 자막 박스는 설정한 줄 수로 고정되며, 창 높이를 드래그하면 줄 수는 그대로 두고 글자 크기가 조절됩니다."
            };
            Grid.SetColumnSpan(help, 2);
            AddRow(help);

            var buttons = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(0, 14, 0, 0) };
            var ok = new Button { Content = "저장", Width = 90, IsDefault = true, Margin = new Thickness(0, 0, 8, 0), Padding = new Thickness(0, 4, 0, 4) };
            ok.Click += (o, e) => { Collect(s); DialogResult = true; };
            var cancel = new Button { Content = "취소", Width = 90, IsCancel = true, Padding = new Thickness(0, 4, 0, 4) };
            buttons.Children.Add(ok); buttons.Children.Add(cancel);
            Grid.SetColumnSpan(buttons, 2);
            AddRow(buttons);

            Content = grid;
        }

        static void Open(string target)
        {
            try { Process.Start(new ProcessStartInfo(target) { UseShellExecute = true }); } catch { }
        }

        static Button SmallBtn(string text, Action a)
        {
            var b = new Button { Content = text, Margin = new Thickness(0, 0, 6, 6), Padding = new Thickness(8, 2, 8, 2) };
            b.Click += (o, e) => a();
            return b;
        }

        void Collect(AppSettings t)
        {
            t.Engine = engine.SelectedIndex == 1 ? "DeepL" : (engine.SelectedIndex == 2 ? "OpenAI" : "Google");
            t.DeepLKey = deeplKey.Text.Trim();
            t.OpenAIBase = oaBase.Text.Trim();
            t.OpenAIKey = oaKey.Text.Trim();
            t.OpenAIModel = oaModel.Text.Trim();
            int iv;
            if (int.TryParse(interval.Text.Trim(), out iv)) t.TranslateIntervalMs = Math.Max(200, Math.Min(5000, iv));
            if (!string.IsNullOrWhiteSpace(font.Text)) t.FontFamily = font.Text.Trim();
            t.SourceColor = srcColor.Text.Trim();
            t.TransColor = trColor.Text.Trim();
            t.TextShadow = shadow.IsChecked == true;
            t.SaveLog = saveLog.IsChecked == true;
            t.CloseLiveCaptionsOnExit = closeLc.IsChecked == true;
        }

        void Header(string text)
        {
            var h = new TextBlock { Text = text, FontWeight = FontWeights.Bold, FontSize = 14, Margin = new Thickness(0, row == 0 ? 0 : 12, 0, 6) };
            Grid.SetColumnSpan(h, 2);
            AddRow(h);
        }

        void Row(string label, UIElement el)
        {
            grid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            var l = new TextBlock { Text = label, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 3, 8, 3) };
            Grid.SetRow(l, row); grid.Children.Add(l);
            var fe = el as FrameworkElement;
            if (fe != null) fe.Margin = new Thickness(0, 3, 0, 3);
            Grid.SetRow(el, row); Grid.SetColumn(el, 1); grid.Children.Add(el);
            row++;
        }

        void AddRow(UIElement el)
        {
            grid.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            Grid.SetRow(el, row); grid.Children.Add(el);
            row++;
        }
    }

    public class HistoryWindow : Window
    {
        readonly CaptionEngine eng;
        readonly TextBox box;
        int shownVersion = -1;

        public HistoryWindow(CaptionEngine engine)
        {
            eng = engine;
            Title = "자막 기록";
            Width = 720; Height = 520;
            FontFamily = new FontFamily("Malgun Gothic, Segoe UI");
            var dp = new DockPanel { Margin = new Thickness(10) };
            var bar = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 0, 0, 8) };
            DockPanel.SetDock(bar, Dock.Top);
            bar.Children.Add(Btn("전체 복사", () => { try { Clipboard.SetText(eng.HistoryText()); } catch { } }));
            bar.Children.Add(Btn("파일로 저장...", SaveAs));
            bar.Children.Add(Btn("기록 지우기", () => { eng.ClearHistory(); Refresh(); }));
            dp.Children.Add(bar);
            box = new TextBox
            {
                IsReadOnly = true,
                TextWrapping = TextWrapping.Wrap,
                VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
                FontSize = 14,
                AcceptsReturn = true
            };
            dp.Children.Add(box);
            Content = dp;
            var t = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
            t.Tick += (o, e) => Refresh();
            t.Start();
            Closed += (o, e) => t.Stop();
            Refresh();
        }

        static Button Btn(string text, Action a)
        {
            var b = new Button { Content = text, Margin = new Thickness(0, 0, 6, 0), Padding = new Thickness(10, 3, 10, 3) };
            b.Click += (o, e) => a();
            return b;
        }

        void Refresh()
        {
            if (shownVersion == eng.HistoryVersion) return;
            shownVersion = eng.HistoryVersion;
            bool atEnd = box.VerticalOffset + box.ViewportHeight >= box.ExtentHeight - 20;
            box.Text = eng.HistoryText();
            if (atEnd) box.ScrollToEnd();
        }

        void SaveAs()
        {
            var dlg = new Microsoft.Win32.SaveFileDialog
            {
                FileName = "자막기록_" + DateTime.Now.ToString("yyyyMMdd_HHmm") + ".txt",
                Filter = "텍스트 파일 (*.txt)|*.txt"
            };
            if (dlg.ShowDialog(this) == true)
                File.WriteAllText(dlg.FileName, eng.HistoryText(), new UTF8Encoding(true));
        }
    }

    public static class Program
    {
        [STAThread]
        public static void Main()
        {
            bool created;
            using (var mutex = new Mutex(true, "LiveCaptionKE_SingleInstance", out created))
            {
                if (!created)
                {
                    MessageBox.Show("LiveCaption KE가 이미 실행 중입니다.", "LiveCaption KE");
                    return;
                }
                var app = new Application();
                app.ShutdownMode = ShutdownMode.OnMainWindowClose;
                app.DispatcherUnhandledException += (o, e) =>
                {
                    try
                    {
                        Directory.CreateDirectory(AppSettings.Dir);
                        File.AppendAllText(Path.Combine(AppSettings.Dir, "error.log"), DateTime.Now + " " + e.Exception + Environment.NewLine);
                    }
                    catch { }
                    e.Handled = true;
                };
                app.Run(new OverlayWindow());
            }
        }
    }
}
