// 반투명 자막 오버레이: 상단 원문 / 하단 번역, 사용자가 정한 줄 수(2~3줄)로 박스 크기 고정
using System;
using System.Diagnostics;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Shell;
using System.Windows.Threading;

namespace LiveCaptionKE
{
    public static class Ui
    {
        public const string IconFont = "Segoe Fluent Icons, Segoe MDL2 Assets";
        static ControlTemplate btnTemplate;

        public static ControlTemplate ButtonTemplate
        {
            get
            {
                if (btnTemplate == null)
                {
                    btnTemplate = (ControlTemplate)XamlReader.Parse(
                        "<ControlTemplate xmlns='http://schemas.microsoft.com/winfx/2006/xaml/presentation' " +
                        "xmlns:x='http://schemas.microsoft.com/winfx/2006/xaml' TargetType='Button'>" +
                        "<Border x:Name='b' Background='{TemplateBinding Background}' CornerRadius='5' Padding='{TemplateBinding Padding}'>" +
                        "<ContentPresenter HorizontalAlignment='Center' VerticalAlignment='Center'/></Border>" +
                        "<ControlTemplate.Triggers>" +
                        "<Trigger Property='IsMouseOver' Value='True'><Setter TargetName='b' Property='Background' Value='#40FFFFFF'/></Trigger>" +
                        "<Trigger Property='IsPressed' Value='True'><Setter TargetName='b' Property='Background' Value='#70FFFFFF'/></Trigger>" +
                        "</ControlTemplate.Triggers></ControlTemplate>");
                }
                return btnTemplate;
            }
        }

        public static Button Btn(string content, bool icon, string tip, RoutedEventHandler click)
        {
            var b = new Button();
            b.Template = ButtonTemplate;
            b.Content = content;
            b.Foreground = Brushes.White;
            b.Background = Brushes.Transparent;
            b.FontSize = icon ? 15 : 13;
            if (icon) b.FontFamily = new FontFamily(IconFont);
            b.Padding = icon ? new Thickness(7, 4, 7, 4) : new Thickness(8, 3, 8, 3);
            b.Margin = new Thickness(1, 0, 1, 0);
            b.MinWidth = 30;
            b.Height = 28;
            b.ToolTip = tip;
            b.Focusable = false;
            b.Cursor = Cursors.Hand;
            b.Click += click;
            return b;
        }

        public static Brush ParseBrush(string hex, Color fallback)
        {
            try { return new SolidColorBrush((Color)ColorConverter.ConvertFromString(hex)); }
            catch { return new SolidColorBrush(fallback); }
        }
    }

    public class OverlayWindow : Window
    {
        const double HeaderH = 34, PadV = 8, PadH = 16, DivH = 11, LineFactor = 1.36;

        readonly AppSettings s;
        readonly LiveCaptionsBridge lc;
        readonly CaptionEngine eng;
        readonly DispatcherTimer timer;
        Border header, body, srcBox, trBox, divider;
        StackPanel tools;
        Canvas srcCanvas, trCanvas;
        TextBlock srcText, trText, statusText;
        Button btnLang, btnMic, btnPause, btnLines, btnMode, btnPin;
        Slider opSlider;
        bool applying, sizing, paused, micFailed;
        DispatcherTimer flashTimer;
        string lcStatus = "", trStatus = "";
        int ticks;
        HistoryWindow historyWin;

        public OverlayWindow()
        {
            s = AppSettings.Load();
            lc = new LiveCaptionsBridge();
            eng = new CaptionEngine(s);

            Title = "LiveCaption KE";
            WindowStyle = WindowStyle.None;
            AllowsTransparency = true;
            Background = Brushes.Transparent;
            ResizeMode = ResizeMode.CanResize;
            Topmost = s.Topmost;
            ShowInTaskbar = true;
            MinWidth = 520;
            MinHeight = 80;
            var chrome = new WindowChrome();
            chrome.CaptionHeight = 0;
            chrome.ResizeBorderThickness = new Thickness(7);
            chrome.GlassFrameThickness = new Thickness(0);
            chrome.CornerRadius = new CornerRadius(0);
            chrome.UseAeroCaptionButtons = false;
            WindowChrome.SetWindowChrome(this, chrome);

            BuildUi();
            ApplyStyle();
            ApplyLayout(true);
            PlaceInitially();

            lc.CaptionChanged += t => Dispatcher.BeginInvoke(new Action(() => eng.OnCaption(t)));
            lc.StatusChanged += st => Dispatcher.BeginInvoke(new Action(() => { lcStatus = st; UpdateStatus(); }));
            lc.MicSynced += (want, ok) => Dispatcher.BeginInvoke(new Action(() => OnMicSynced(want, ok)));
            eng.Updated += Render;
            eng.Error += e => { trStatus = e; UpdateStatus(); };

            timer = new DispatcherTimer(DispatcherPriority.Background);
            timer.Interval = TimeSpan.FromMilliseconds(250);
            timer.Tick += (o, e) =>
            {
                eng.Tick();
                if (++ticks % 120 == 0) eng.SaveLog(false);  // 30초마다 기록 저장
            };
            timer.Start();

            Loaded += (o, e) =>
            {
                var src = (HwndSource)PresentationSource.FromVisual(this);
                src.AddHook(WndProc);
                bool devChanged = ApplyPreferredMicDevice();
                lc.SetLanguage(s.SourceLang == "ko" ? "ko-KR" : "en-US");
                lc.SetMic(s.MicOn);
                if (devChanged) lc.RestartLiveCaptions();
                lc.Start();
                UpdateStatus();
            };
            Closing += (o, e) => SaveWindowState();
            Closed += (o, e) =>
            {
                timer.Stop();
                eng.SaveLog(false);
                lc.Shutdown(s.CloseLiveCaptionsOnExit);
                Application.Current.Shutdown();
            };
            SizeChanged += OnSizeChanged;
            MouseEnter += (o, e) => ShowTools(true);
            MouseLeave += (o, e) => ShowTools(false);
        }

        // ---------------- UI 구성 ----------------
        void BuildUi()
        {
            var root = new Grid();
            root.RowDefinitions.Add(new RowDefinition { Height = new GridLength(HeaderH) });
            root.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });

            header = new Border();
            header.CornerRadius = new CornerRadius(8, 8, 0, 0);
            header.Background = new SolidColorBrush(Color.FromArgb(1, 0, 0, 0));
            header.Padding = new Thickness(4, 3, 4, 3);
            header.MouseLeftButtonDown += DragStart;
            var hg = new Grid();
            hg.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            hg.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            hg.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            tools = new StackPanel { Orientation = Orientation.Horizontal, Opacity = 0 };
            btnLang = Ui.Btn("EN → KO", false, "입력/출력 언어 전환 (영어 ↔ 한국어)", (o, e) => ToggleLanguage());
            btnLang.FontWeight = FontWeights.SemiBold;
            btnMic = Ui.Btn("", true, "마이크 입력 포함 켜기/끄기 (시스템 오디오는 항상 인식)", (o, e) => ToggleMic());
            var micMenu = new ContextMenu();
            micMenu.Opened += (o, e) => FillMicMenu(micMenu, true);
            btnMic.ContextMenu = micMenu;
            btnPause = Ui.Btn("", true, "자막 일시정지 / 재개", (o, e) => TogglePause());
            btnLines = Ui.Btn("2줄", false, "자막 박스 줄 수 (2줄 / 3줄)", (o, e) => ToggleLines());
            btnMode = Ui.Btn("원문+번역", false, "표시 모드 전환 (원문+번역 / 번역만 / 원문만)", (o, e) => ToggleMode());
            var fMinus = Ui.Btn("", true, "글자 작게", (o, e) => ChangeFont(-2));
            var fPlus = Ui.Btn("", true, "글자 크게", (o, e) => ChangeFont(+2));
            var opIcon = new TextBlock { Text = "", FontFamily = new FontFamily(Ui.IconFont), Foreground = Brushes.White, FontSize = 14, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(8, 0, 4, 0), ToolTip = "배경 투명도" };
            opSlider = new Slider { Minimum = 0, Maximum = 100, Width = 90, VerticalAlignment = VerticalAlignment.Center, Value = s.BgOpacity * 100, ToolTip = "배경 불투명도 (0 = 완전 투명)", Focusable = false, IsMoveToPointEnabled = true };
            opSlider.ValueChanged += (o, e) => { s.BgOpacity = opSlider.Value / 100.0; ApplyStyle(); };
            btnPin = Ui.Btn("", true, "항상 위에 표시", (o, e) => { s.Topmost = !s.Topmost; Topmost = s.Topmost; UpdateButtons(); });
            foreach (var c in new UIElement[] { btnLang, Sep(), btnMic, btnPause, Sep(), btnLines, btnMode, Sep(), fMinus, fPlus, opIcon, opSlider, Sep(), btnPin })
                tools.Children.Add(c);
            Grid.SetColumn(tools, 0);
            hg.Children.Add(tools);

            statusText = new TextBlock { Foreground = new SolidColorBrush(Color.FromRgb(255, 190, 120)), FontSize = 12, VerticalAlignment = VerticalAlignment.Center, TextTrimming = TextTrimming.CharacterEllipsis, Margin = new Thickness(8, 0, 8, 0) };
            statusText.Effect = new DropShadowEffect { ShadowDepth = 1, BlurRadius = 3, Color = Colors.Black, Opacity = 1 };
            Grid.SetColumn(statusText, 1);
            hg.Children.Add(statusText);

            var right = new StackPanel { Orientation = Orientation.Horizontal };
            right.Children.Add(Ui.Btn("", true, "자막 기록", (o, e) => ShowHistory()));
            right.Children.Add(Ui.Btn("", true, "설정", (o, e) => ShowSettings()));
            right.Children.Add(Ui.Btn("", true, "종료", (o, e) => Close()));
            right.Opacity = 0;
            right.Tag = "tools";
            Grid.SetColumn(right, 2);
            hg.Children.Add(right);
            header.Child = hg;
            Grid.SetRow(header, 0);
            root.Children.Add(header);

            body = new Border();
            body.CornerRadius = new CornerRadius(10);
            body.Padding = new Thickness(PadH, PadV, PadH, PadV);
            body.MouseLeftButtonDown += DragStart;
            body.Cursor = Cursors.SizeAll;
            var sp = new StackPanel();
            srcText = MakeText();
            trText = MakeText();
            srcCanvas = new Canvas { ClipToBounds = true };
            trCanvas = new Canvas { ClipToBounds = true };
            srcCanvas.Children.Add(srcText);
            trCanvas.Children.Add(trText);
            srcCanvas.SizeChanged += (o, e) => PositionText();
            trCanvas.SizeChanged += (o, e) => PositionText();
            srcBox = new Border { Child = srcCanvas };
            trBox = new Border { Child = trCanvas };
            divider = new Border { Height = DivH, Child = new Border { Height = 1, VerticalAlignment = VerticalAlignment.Center, Background = new SolidColorBrush(Color.FromArgb(70, 255, 255, 255)) } };
            sp.Children.Add(srcBox);
            sp.Children.Add(divider);
            sp.Children.Add(trBox);
            body.Child = sp;
            body.ContextMenu = BuildContextMenu();
            Grid.SetRow(body, 1);
            root.Children.Add(body);

            Content = root;
            UpdateButtons();
            ShowTools(false);
        }

        static UIElement Sep()
        {
            return new Border { Width = 1, Height = 16, Margin = new Thickness(4, 0, 4, 0), Background = new SolidColorBrush(Color.FromArgb(80, 255, 255, 255)) };
        }

        TextBlock MakeText()
        {
            var t = new TextBlock();
            t.TextWrapping = TextWrapping.Wrap;
            t.LineStackingStrategy = LineStackingStrategy.BlockLineHeight;
            t.IsHitTestVisible = false;
            return t;
        }

        ContextMenu BuildContextMenu()
        {
            var m = new ContextMenu();
            Action<string, Action> add = (h, a) => { var mi = new MenuItem { Header = h }; mi.Click += (o, e) => a(); m.Items.Add(mi); };
            add("원문 복사", () => CopyText(eng.SourceDisplay));
            add("번역 복사", () => CopyText(eng.TransDisplay));
            m.Items.Add(new Separator());
            add("입력 언어 전환 (영어 ↔ 한국어)", ToggleLanguage);
            add("마이크 입력 켜기/끄기", ToggleMic);
            var micSub = new MenuItem { Header = "마이크 장치 선택" };
            micSub.Items.Add(new MenuItem { Header = "..." });
            m.Items.Add(micSub);
            m.Opened += (o, e) => FillMicMenu(micSub, false);
            add("일시정지 / 재개", TogglePause);
            m.Items.Add(new Separator());
            add("자막 기록 보기", ShowHistory);
            add("설정", ShowSettings);
            add("종료", Close);
            return m;
        }

        static void CopyText(string t)
        {
            try { if (!string.IsNullOrEmpty(t)) Clipboard.SetText(t); } catch { }
        }

        void DragStart(object sender, MouseButtonEventArgs e)
        {
            if (e.ChangedButton != MouseButton.Left) return;
            if (e.OriginalSource is Thumb || e.OriginalSource is Track) return;
            try { DragMove(); } catch { }
        }

        void ShowTools(bool show)
        {
            foreach (var c in ((Grid)header.Child).Children.OfType<StackPanel>())
            {
                c.Opacity = 1;
                c.Visibility = show ? Visibility.Visible : Visibility.Collapsed;
            }
            header.Background = new SolidColorBrush(show ? Color.FromArgb(200, 25, 25, 30) : Color.FromArgb(1, 0, 0, 0));
        }

        // ---------------- 스타일/레이아웃 ----------------
        double LineH { get { return Math.Round(s.FontSize * LineFactor, 2); } }
        int PanelCount { get { return s.DisplayMode == 0 ? 2 : 1; } }
        double BoxH { get { return LineH * s.Lines; } }
        double BodyH { get { return PadV * 2 + PanelCount * BoxH + (PanelCount == 2 ? DivH : 0); } }

        void ApplyStyle()
        {
            body.Background = new SolidColorBrush(Color.FromArgb((byte)Math.Round(s.BgOpacity * 255), 0, 0, 0));
            var ff = new FontFamily(s.FontFamily + ", Malgun Gothic, Segoe UI");
            srcText.FontFamily = ff; trText.FontFamily = ff;
            srcText.Foreground = Ui.ParseBrush(s.SourceColor, Colors.White);
            trText.Foreground = Ui.ParseBrush(s.TransColor, Color.FromRgb(255, 232, 115));
            Effect shadow = null;
            if (s.TextShadow) shadow = new DropShadowEffect { ShadowDepth = 1.5, BlurRadius = 4, Color = Colors.Black, Opacity = 0.95 };
            srcText.Effect = shadow;
            trText.Effect = s.TextShadow ? new DropShadowEffect { ShadowDepth = 1.5, BlurRadius = 4, Color = Colors.Black, Opacity = 0.95 } : null;
        }

        void ApplyLayout(bool setHeight)
        {
            applying = true;
            foreach (var t in new[] { srcText, trText })
            {
                t.FontSize = s.FontSize;
                t.LineHeight = LineH;
            }
            srcBox.Height = BoxH;
            trBox.Height = BoxH;
            srcBox.Visibility = s.DisplayMode == 1 ? Visibility.Collapsed : Visibility.Visible;
            trBox.Visibility = s.DisplayMode == 2 ? Visibility.Collapsed : Visibility.Visible;
            divider.Visibility = s.DisplayMode == 0 ? Visibility.Visible : Visibility.Collapsed;
            if (setHeight)
            {
                MinHeight = HeaderH + PadV * 2 + PanelCount * 10 * LineFactor * s.Lines + (PanelCount == 2 ? DivH : 0);
                Height = HeaderH + BodyH;
            }
            applying = false;
            PositionText();
            UpdateButtons();
        }

        // 텍스트를 박스 하단에 맞춰 배치 → 박스 크기는 고정, 넘치는 윗줄은 잘려서 보이지 않음
        void PositionText()
        {
            Place(srcCanvas, srcText);
            Place(trCanvas, trText);
        }

        void Place(Canvas c, TextBlock t)
        {
            double w = c.ActualWidth;
            if (w <= 0) w = Math.Max(100, ActualWidth - PadH * 2);
            t.Width = w;
            t.Measure(new Size(w, double.PositiveInfinity));
            Canvas.SetTop(t, BoxH - t.DesiredSize.Height);
            Canvas.SetLeft(t, 0);
        }

        void Render()
        {
            string src = eng.SourceDisplay;
            if (string.IsNullOrEmpty(src) && !string.IsNullOrEmpty(lcStatus)) src = "";
            srcText.Text = Tail(src);
            trText.Text = Tail(eng.TransDisplay);
            PositionText();
        }

        static string Tail(string t)
        {
            if (t == null) return "";
            return t.Length > 900 ? t.Substring(t.Length - 900) : t;
        }

        void OnSizeChanged(object sender, SizeChangedEventArgs e)
        {
            if (!applying && sizing && e.HeightChanged)
            {
                // 사용자가 높이를 조절하면 줄 수는 유지하고 글자 크기를 맞춤
                double avail = ActualHeight - HeaderH - PadV * 2 - (PanelCount == 2 ? DivH : 0);
                double lineH = avail / PanelCount / s.Lines;
                s.FontSize = Math.Max(10, Math.Min(96, Math.Floor(lineH / LineFactor * 2) / 2));
                ApplyLayout(false);
            }
            else PositionText();
        }

        IntPtr WndProc(IntPtr hwnd, int msg, IntPtr wParam, IntPtr lParam, ref bool handled)
        {
            const int WM_ENTERSIZEMOVE = 0x0231, WM_EXITSIZEMOVE = 0x0232;
            if (msg == WM_ENTERSIZEMOVE) sizing = true;
            else if (msg == WM_EXITSIZEMOVE)
            {
                sizing = false;
                ApplyLayout(true);  // 높이를 정확한 줄 단위로 맞춤
                SaveWindowState();
            }
            return IntPtr.Zero;
        }

        void PlaceInitially()
        {
            var wa = SystemParameters.WorkArea;
            double w = s.Width > 0 ? s.Width : Math.Min(1100, wa.Width * 0.7);
            Width = Math.Max(MinWidth, w);
            bool valid = s.Left >= SystemParameters.VirtualScreenLeft - 50 && s.Top >= SystemParameters.VirtualScreenTop - 50 &&
                         s.Left < SystemParameters.VirtualScreenLeft + SystemParameters.VirtualScreenWidth - 100 &&
                         s.Top < SystemParameters.VirtualScreenTop + SystemParameters.VirtualScreenHeight - 60;
            if (s.Left < 0 && s.Top < 0) valid = false;
            if (valid) { Left = s.Left; Top = s.Top; }
            else
            {
                Left = wa.Left + (wa.Width - Width) / 2;
                Top = wa.Bottom - Height - 40;
            }
        }

        void SaveWindowState()
        {
            if (WindowState == WindowState.Normal)
            {
                s.Left = Left; s.Top = Top; s.Width = ActualWidth;
            }
            s.Save();
        }

        // ---------------- 동작 ----------------
        void UpdateButtons()
        {
            if (btnLang == null) return;
            btnLang.Content = s.SourceLang == "ko" ? "KO → EN" : "EN → KO";
            btnLang.ToolTip = s.SourceLang == "ko" ? "입력: 한국어 → 출력: 영어 (클릭하여 전환)" : "입력: 영어 → 출력: 한국어 (클릭하여 전환)";
            btnMic.Foreground = s.MicOn ? new SolidColorBrush(Color.FromRgb(110, 230, 140)) : new SolidColorBrush(Color.FromArgb(150, 255, 255, 255));
            btnMic.Content = s.MicOn ? "" : "";
            if (micFailed) btnMic.Foreground = new SolidColorBrush(Color.FromRgb(255, 150, 70));
            string dev = AudioDevices.DefaultMic() ?? "알 수 없음";
            btnMic.ToolTip = (s.MicOn ? "마이크 입력 포함: 켜짐 (클릭하여 끄기)" : "마이크 입력 포함: 꺼짐 (클릭하여 켜기)") +
                             (micFailed ? "\n※ 라이브 캡션에 적용하지 못했습니다. 다시 눌러 주세요." : "") +
                             "\n듣는 마이크: " + dev + "\n오른쪽 클릭: 마이크 장치 선택";
            btnPause.Content = paused ? "" : "";
            btnPause.Foreground = paused ? new SolidColorBrush(Color.FromRgb(255, 180, 90)) : Brushes.White;
            btnLines.Content = s.Lines + "줄";
            btnMode.Content = s.DisplayMode == 0 ? "원문+번역" : (s.DisplayMode == 1 ? "번역만" : "원문만");
            btnPin.Foreground = s.Topmost ? new SolidColorBrush(Color.FromRgb(120, 190, 255)) : new SolidColorBrush(Color.FromArgb(150, 255, 255, 255));
        }

        void UpdateStatus()
        {
            string st = !string.IsNullOrEmpty(lcStatus) ? lcStatus : trStatus;
            if (paused) st = "일시정지됨";
            statusText.Text = st ?? "";
            statusText.ToolTip = string.IsNullOrEmpty(st) ? null : st;
        }

        void ToggleLanguage()
        {
            s.SourceLang = s.SourceLang == "ko" ? "en" : "ko";
            eng.Reset(true);
            lc.SetLanguage(s.SourceLang == "ko" ? "ko-KR" : "en-US");
            lc.SetMic(s.MicOn);
            UpdateButtons();
            s.Save();
        }

        void ToggleMic()
        {
            s.MicOn = !s.MicOn;
            lcStatus = s.MicOn ? "마이크 입력 켜는 중..." : "마이크 입력 끄는 중...";
            UpdateStatus();
            UpdateButtons();
            lc.SetMic(s.MicOn);
            s.Save();
        }

        // ---------------- 마이크 장치/상태 ----------------
        void OnMicSynced(bool want, bool ok)
        {
            if (want != s.MicOn) return;   // 그 사이 사용자가 다시 바꾼 경우 무시
            micFailed = !ok;
            if (ok) FlashStatus(want ? "마이크 인식 켜짐 · 장치: " + (AudioDevices.DefaultMic() ?? "알 수 없음") : "마이크 인식 꺼짐 (시스템 오디오만 인식)");
            UpdateButtons();
        }

        void FlashStatus(string msg)
        {
            lcStatus = msg;
            UpdateStatus();
            if (flashTimer == null)
            {
                flashTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(6) };
                flashTimer.Tick += (o, e) =>
                {
                    flashTimer.Stop();
                    if (lcStatus == (string)flashTimer.Tag) { lcStatus = ""; UpdateStatus(); }
                };
            }
            flashTimer.Stop();
            flashTimer.Tag = msg;
            flashTimer.Start();
        }

        // 사용자가 고른 마이크가 연결돼 있으면 Windows 기본 녹음 장치로 지정 (바뀐 경우 true)
        bool ApplyPreferredMicDevice()
        {
            if (string.IsNullOrEmpty(s.MicDeviceId)) return false;
            var d = AudioDevices.List().FirstOrDefault(x => x.Id == s.MicDeviceId);
            if (d == null || d.IsDefault) return false;   // 연결 안 됨 → 현재 Windows 기본값 사용
            return AudioDevices.SetDefault(d.Id, false);
        }

        void FillMicMenu(ItemsControl menu, bool withExtras)
        {
            menu.Items.Clear();
            menu.Items.Add(new MenuItem { Header = "라이브 캡션이 들을 마이크 (말하는 장치를 선택)", IsEnabled = false });
            var devs = AudioDevices.List();
            if (devs.Count == 0) menu.Items.Add(new MenuItem { Header = "연결된 마이크가 없습니다", IsEnabled = false });
            foreach (var d in devs)
            {
                var dev = d;
                var mi = new MenuItem { Header = dev.Name + (dev.IsDefaultComm ? "   (통화용 기본)" : ""), IsChecked = dev.IsDefault };
                mi.Click += (o, e) => SelectMic(dev);
                menu.Items.Add(mi);
            }
            menu.Items.Add(new Separator());
            if (withExtras)
            {
                var t = new MenuItem { Header = s.MicOn ? "마이크 입력 끄기" : "마이크 입력 켜기" };
                t.Click += (o, e) => ToggleMic();
                menu.Items.Add(t);
            }
            var so = new MenuItem { Header = "Windows 사운드(입력 장치) 설정 열기" };
            so.Click += (o, e) => { try { Process.Start(new ProcessStartInfo("ms-settings:sound") { UseShellExecute = true }); } catch { } };
            menu.Items.Add(so);
        }

        void SelectMic(MicDevice d)
        {
            if (!AudioDevices.SetDefault(d.Id, false))
            {
                FlashStatus("마이크 장치를 바꾸지 못했습니다. Windows 사운드 설정 > 입력에서 직접 선택하세요.");
                return;
            }
            s.MicDeviceId = d.Id; s.MicDeviceName = d.Name;
            s.MicOn = true;
            s.Save();
            FlashStatus("마이크 장치 변경: " + d.Name + " (라이브 캡션 재연결 중...)");
            lc.SetMic(true);
            lc.RestartLiveCaptions();   // 새 기본 장치로 다시 연결, 재시작 후 마이크 설정은 자동 재적용
            UpdateButtons();
        }

        void TogglePause()
        {
            paused = !paused;
            lc.Paused = paused;
            UpdateButtons();
            UpdateStatus();
        }

        void ToggleLines()
        {
            s.Lines = s.Lines == 2 ? 3 : 2;
            ApplyLayout(true);
            s.Save();
        }

        void ToggleMode()
        {
            s.DisplayMode = (s.DisplayMode + 1) % 3;
            ApplyLayout(true);
            eng.Tick();
            s.Save();
        }

        void ChangeFont(double d)
        {
            s.FontSize = Math.Max(10, Math.Min(96, s.FontSize + d));
            ApplyLayout(true);
            s.Save();
        }

        void ShowHistory()
        {
            if (historyWin != null && historyWin.IsLoaded) { historyWin.Activate(); return; }
            historyWin = new HistoryWindow(eng);
            historyWin.Topmost = true;
            historyWin.Show();
        }

        void ShowSettings()
        {
            var w = new SettingsWindow(s, lc);
            w.Owner = this;
            if (w.ShowDialog() == true)
            {
                ApplyStyle();
                ApplyLayout(true);
                eng.Reset(false);
                s.Save();
            }
        }
    }
}
