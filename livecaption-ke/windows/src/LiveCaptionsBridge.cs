// Windows 11 '라이브 캡션'(LiveCaptions.exe)을 UI Automation으로 제어하고 자막 텍스트를 읽어오는 브리지
using System;
using System.Collections.Concurrent;
using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;
using Microsoft.Win32;
using UIA = System.Windows.Automation;

namespace LiveCaptionKE
{
    static class Native
    {
        [DllImport("user32.dll")] public static extern int GetWindowLong(IntPtr h, int i);
        [DllImport("user32.dll")] public static extern int SetWindowLong(IntPtr h, int i, int v);
        [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int cx, int cy, uint flags);
        [DllImport("user32.dll")] public static extern bool SetLayeredWindowAttributes(IntPtr h, uint key, byte alpha, uint flags);
        [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int cmd);
        [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
        [DllImport("user32.dll")] public static extern bool IsWindow(IntPtr h);

        public const int GWL_EXSTYLE = -20;
        public const int WS_EX_TRANSPARENT = 0x20;
        public const int WS_EX_TOOLWINDOW = 0x80;
        public const int WS_EX_APPWINDOW = 0x40000;
        public const int WS_EX_LAYERED = 0x80000;
        public const uint LWA_ALPHA = 0x2;
        public const uint SWP_NOSIZE = 0x1, SWP_NOZORDER = 0x4, SWP_NOACTIVATE = 0x10, SWP_FRAMECHANGED = 0x20;
    }

    public class LiveCaptionsBridge
    {
        const string RegKey = @"Software\Microsoft\LiveCaptions\UI";
        const int HiddenPos = -4000;

        readonly ConcurrentQueue<Action> commands = new ConcurrentQueue<Action>();
        UIA.AutomationElement window, textEl;
        IntPtr hwnd;
        Process proc;
        Thread thread;
        volatile bool running;
        string lastText;
        DateTime lastFind = DateTime.MinValue, lastHide = DateTime.MinValue, lastPromptCheck = DateTime.MinValue, lastPopupCheck = DateTime.MinValue;
        int origX = 100, origY = 100;
        bool autoShownForPrompt;

        public volatile bool Hidden = true;
        public volatile bool Paused;

        public event Action<string> CaptionChanged;   // 작업 스레드에서 호출됨
        public event Action<string> StatusChanged;
        public event Action<bool, bool> MicSynced;     // (원하는 상태, 실제 적용 성공 여부)

        // ---- 마이크 동기화 상태 ----
        // 라이브 캡션은 재시작될 때마다 '마이크 오디오 포함'이 꺼짐으로 초기화되므로
        // 창이 새로 잡힐 때마다, 그리고 사용자가 바꿀 때마다 원하는 상태를 다시 적용하고 실제 상태를 검증한다.
        volatile bool desiredMic;
        bool micSyncPending;
        int micAttempts;
        DateTime nextMicTry = DateTime.MaxValue;
        const int MicMaxAttempts = 12;

        public void Start()
        {
            ReadOriginalPosition();
            thread = new Thread(Loop);
            thread.IsBackground = true;
            thread.SetApartmentState(ApartmentState.MTA);
            thread.Start();
        }

        public void Post(Action a) { commands.Enqueue(a); }

        void Loop()
        {
            running = true;
            while (running)
            {
                Action a;
                while (commands.TryDequeue(out a))
                {
                    try { a(); }
                    catch (Exception ex) { Status("라이브 캡션 제어 오류: " + ex.Message); }
                }
                if (!running) break;
                try
                {
                    if (!EnsureWindow()) { Thread.Sleep(800); continue; }
                    if (Hidden && !autoShownForPrompt && (DateTime.Now - lastHide).TotalSeconds > 3) HideWindow();
                    if (micSyncPending && DateTime.Now >= nextMicTry) SyncMic();
                    else DismissNoticePopups();
                    string t = ReadText();
                    if (t != null && t != lastText && !Paused)
                    {
                        lastText = t;
                        var h = CaptionChanged;
                        if (h != null) h(t);
                    }
                }
                catch (Exception)
                {
                    window = null; textEl = null;
                }
                Thread.Sleep(70);
            }
        }

        void Status(string s)
        {
            var h = StatusChanged;
            if (h != null) h(s);
        }

        static string ExePath()
        {
            string p = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "Sysnative", "LiveCaptions.exe");
            if (File.Exists(p)) return p;
            return Path.Combine(Environment.SystemDirectory, "LiveCaptions.exe");
        }

        // 라이브 캡션은 '본체(창 소유) + 보호된 보조 프로세스' 구조이고, 창을 닫아도 프로세스가 잠시 남는다.
        // 그래서 프로세스가 아니라 '창 핸들'이 살아 있는지로 판단하고, 창을 가진 프로세스를 정확히 잡는다.
        bool EnsureWindow()
        {
            if (window != null && hwnd != IntPtr.Zero && Native.IsWindow(hwnd)) return true;
            window = null; textEl = null; lastText = null; hwnd = IntPtr.Zero; proc = null;

            var w = FindLcWindow();
            if (w == null)
            {
                if (!File.Exists(ExePath()))
                {
                    Status("Windows 11 라이브 캡션(LiveCaptions.exe)을 찾을 수 없습니다. Windows 11 22H2 이상이 필요합니다.");
                    Thread.Sleep(3000);
                    return false;
                }
                Status("라이브 캡션 시작 중...");
                try { Process.Start(new ProcessStartInfo(ExePath()) { UseShellExecute = true }); }
                catch (Exception ex) { Status("라이브 캡션 실행 실패: " + ex.Message); return false; }
                for (int i = 0; i < 60 && w == null; i++) { Thread.Sleep(250); w = FindLcWindow(); }
                if (w == null) return false;
            }
            window = w;
            hwnd = new IntPtr(window.Current.NativeWindowHandle);
            try { proc = Process.GetProcessById(window.Current.ProcessId); } catch { proc = null; }
            autoShownForPrompt = false;
            if (Hidden) HideWindow();
            Status("");
            // 새 라이브 캡션 창 = 마이크 설정 초기화됨 → UI가 로드될 시간을 준 뒤 다시 적용
            ScheduleMicSync(1500);
            return true;
        }

        static UIA.AutomationElement FindLcWindow()
        {
            var ids = new System.Collections.Generic.HashSet<int>();
            foreach (var p in Process.GetProcessesByName("LiveCaptions")) ids.Add(p.Id);
            if (ids.Count == 0) return null;
            var all = UIA.AutomationElement.RootElement.FindAll(UIA.TreeScope.Children,
                new UIA.PropertyCondition(UIA.AutomationElement.ClassNameProperty, "LiveCaptionsDesktopWindow"));
            foreach (UIA.AutomationElement e in all)
            {
                try { if (ids.Contains(e.Current.ProcessId)) return e; } catch { }
            }
            return null;
        }
        // 라이브 캡션은 메뉴/알림 팝업이 떠 있는 동안 기본(Control) 뷰에서 본문 요소를 숨긴다.
        // 그러면 자막(CaptionsTextBlock)을 찾지 못하므로 Raw 뷰까지 뒤져서 찾는다.
        UIA.AutomationElement FindId(string id)
        {
            var e = window.FindFirst(UIA.TreeScope.Descendants,
                new UIA.PropertyCondition(UIA.AutomationElement.AutomationIdProperty, id));
            return e ?? FindRaw(window, id, 0);
        }

        static UIA.AutomationElement FindRaw(UIA.AutomationElement root, string id, int depth)
        {
            if (depth > 12) return null;
            var walker = UIA.TreeWalker.RawViewWalker;
            var ch = walker.GetFirstChild(root);
            while (ch != null)
            {
                try { if (ch.Current.AutomationId == id) return ch; } catch { }
                var r = FindRaw(ch, id, depth + 1);
                if (r != null) return r;
                ch = walker.GetNextSibling(ch);
            }
            return null;
        }

        // '캡션이 누락되고 있습니다' 같은 알림 팝업(확인 버튼)은 숨겨진 창에서 사용자가 닫을 수 없으므로 자동으로 닫는다
        void DismissNoticePopups()
        {
            if ((DateTime.Now - lastPopupCheck).TotalSeconds < 3) return;
            lastPopupCheck = DateTime.Now;
            if (!Hidden || autoShownForPrompt) return;   // 창을 보이게 한 경우/언어 모델 안내 중에는 사용자가 직접 처리
            var walker = UIA.TreeWalker.RawViewWalker;
            var ch = walker.GetFirstChild(window);
            while (ch != null)
            {
                try
                {
                    if (ch.Current.ClassName == "Xaml_WindowedPopupClass")
                    {
                        var grid = FindRaw(ch, "ContentRootGrid", 0);
                        var btn = grid != null ? FindRaw(grid, "CloseButton", 0) : null;
                        if (btn != null)
                            ((UIA.InvokePattern)btn.GetCurrentPattern(UIA.InvokePattern.Pattern)).Invoke();
                    }
                }
                catch { }
                ch = walker.GetNextSibling(ch);
            }
        }

        string ReadText()
        {
            // Raw 뷰 검색으로 자막 요소가 항상 잡힐 수 있으므로 언어 모델 안내 화면은 별도로 주기 확인(2초 간격)
            CheckLanguagePrompt();
            if (textEl == null)
            {
                if ((DateTime.Now - lastFind).TotalMilliseconds < 400) return null;
                lastFind = DateTime.Now;
                textEl = FindId("CaptionsTextBlock");
                if (textEl == null) { CheckLanguagePrompt(); return null; }
                if (autoShownForPrompt) { autoShownForPrompt = false; if (Hidden) HideWindow(); Status(""); }
            }
            try
            {
                string n = textEl.Current.Name;
                return n ?? "";
            }
            catch (UIA.ElementNotAvailableException) { textEl = null; return null; }
        }

        // 언어 팩이 없거나 언어 선택 화면이 떠 있으면 사용자가 처리할 수 있도록 라이브 캡션 창을 보여준다
        void CheckLanguagePrompt()
        {
            if ((DateTime.Now - lastPromptCheck).TotalSeconds < 2) return;
            lastPromptCheck = DateTime.Now;
            bool prompt = FindId("SpeechModelDropDown") != null || FindId("ContinueButton") != null;
            if (prompt && !autoShownForPrompt)
            {
                autoShownForPrompt = true;
                ShowWindowNative();
                Status("라이브 캡션 창에서 언어(음성 모델) 다운로드/선택 후 '계속'을 눌러주세요. 한국어 모델이 없으면 Windows 설정 > 시간 및 언어 > 언어에서 한국어 음성 기능을 설치하세요.");
            }
            else if (!prompt && autoShownForPrompt && FindId("ReadyToCaptionTextBlock") != null)
            {
                autoShownForPrompt = false;
                if (Hidden) HideWindow();
                Status("");
            }
        }

        void HideWindow()
        {
            if (hwnd == IntPtr.Zero) return;
            lastHide = DateTime.Now;
            int ex = Native.GetWindowLong(hwnd, Native.GWL_EXSTYLE);
            int nex = (ex | Native.WS_EX_TOOLWINDOW | Native.WS_EX_LAYERED | Native.WS_EX_TRANSPARENT) & ~Native.WS_EX_APPWINDOW;
            if (nex != ex) Native.SetWindowLong(hwnd, Native.GWL_EXSTYLE, nex);
            Native.SetLayeredWindowAttributes(hwnd, 0, 0, Native.LWA_ALPHA);
            try
            {
                var r = window.Current.BoundingRectangle;
                if (r.Left > HiddenPos + 500)
                    Native.SetWindowPos(hwnd, IntPtr.Zero, HiddenPos, HiddenPos, 0, 0, Native.SWP_NOSIZE | Native.SWP_NOZORDER | Native.SWP_NOACTIVATE);
            }
            catch { }
        }

        void ShowWindowNative()
        {
            if (hwnd == IntPtr.Zero) return;
            int ex = Native.GetWindowLong(hwnd, Native.GWL_EXSTYLE);
            int nex = (ex & ~(Native.WS_EX_TOOLWINDOW | Native.WS_EX_TRANSPARENT)) | Native.WS_EX_APPWINDOW;
            Native.SetWindowLong(hwnd, Native.GWL_EXSTYLE, nex);
            Native.SetLayeredWindowAttributes(hwnd, 0, 255, Native.LWA_ALPHA);
            Native.SetWindowPos(hwnd, IntPtr.Zero, origX, origY, 0, 0, Native.SWP_NOSIZE | Native.SWP_NOZORDER | Native.SWP_FRAMECHANGED);
            Native.ShowWindow(hwnd, 5);
            Native.SetForegroundWindow(hwnd);
        }

        public void SetVisible(bool visible)
        {
            Post(() =>
            {
                Hidden = !visible;
                if (!EnsureWindow()) return;
                if (visible) ShowWindowNative(); else HideWindow();
            });
        }

        // ---- 언어 전환: 레지스트리 CaptionLanguage를 바꾸고 라이브 캡션을 재시작 ----
        public void SetLanguage(string code)
        {
            Post(() =>
            {
                string cur = null;
                using (var k = Registry.CurrentUser.CreateSubKey(RegKey))
                {
                    cur = k.GetValue("CaptionLanguage") as string;
                    if (string.Equals(cur, code, StringComparison.OrdinalIgnoreCase)) return;
                    k.SetValue("CaptionLanguage", code);
                }
                bool wasRunning = Process.GetProcessesByName("LiveCaptions").Length > 0;
                if (wasRunning)
                {
                    Status("라이브 캡션 언어 전환 중...");
                    KillProcess();
                    // 종료 후 다시 기록했을 수 있으므로 언어값을 재확인
                    using (var k = Registry.CurrentUser.CreateSubKey(RegKey)) k.SetValue("CaptionLanguage", code);
                }
            });
        }

        void KillProcess()
        {
            foreach (var p in Process.GetProcessesByName("LiveCaptions"))
            {
                try { p.Kill(); p.WaitForExit(3000); } catch { }
            }
            window = null; textEl = null; proc = null; lastText = null; hwnd = IntPtr.Zero;
            RestoreRegistryPosition();
        }

        // ---- 마이크 오디오 포함 토글 (설정 > 기본 설정 > 마이크 오디오 포함) ----
        public void SetMic(bool on)
        {
            Post(() => { desiredMic = on; ScheduleMicSync(0); });
        }

        /// <summary>마이크 장치 변경 후 라이브 캡션을 재시작해 새 기본 장치로 다시 연결한다 (재시작 후 마이크 설정은 자동 재적용)</summary>
        public void RestartLiveCaptions()
        {
            Post(() =>
            {
                if (Process.GetProcessesByName("LiveCaptions").Length == 0) return;
                Status("새 마이크 장치로 라이브 캡션 재연결 중...");
                KillProcess();
            });
        }

        void ScheduleMicSync(int delayMs)
        {
            micSyncPending = true;
            micAttempts = 0;
            nextMicTry = DateTime.Now.AddMilliseconds(delayMs);
        }

        void SyncMic()
        {
            // 언어 모델 다운로드/선택 화면이 떠 있으면 그 처리가 끝날 때까지 대기
            if (autoShownForPrompt) { nextMicTry = DateTime.Now.AddSeconds(2); return; }
            micAttempts++;
            bool? actual = null;
            try { actual = ApplyMic(desiredMic); }
            catch (Exception) { actual = null; }

            if (actual.HasValue && actual.Value == desiredMic)
            {
                micSyncPending = false;
                var h = MicSynced; if (h != null) h(desiredMic, true);
                return;
            }
            if (micAttempts >= MicMaxAttempts)
            {
                micSyncPending = false;
                var h = MicSynced; if (h != null) h(desiredMic, false);
                Status("라이브 캡션의 '마이크 오디오 포함'을 " + (desiredMic ? "켜지" : "끄지") +
                       " 못했습니다. ⚙설정 > '라이브 캡션 창 보이기'에서 직접 설정하거나 마이크 버튼을 다시 눌러주세요.");
                return;
            }
            nextMicTry = DateTime.Now.AddMilliseconds(micAttempts < 4 ? 800 : 2000);
        }

        static bool IsOn(UIA.TogglePattern tp) { return tp.Current.ToggleState == UIA.ToggleState.On; }

        // 원하는 상태로 맞추고 실제 상태를 반환 (null = 메뉴/항목을 찾지 못함 → 재시도)
        // 토글하면 메뉴가 자동으로 닫힌다. 이미 원하는 상태면 메뉴를 닫기 위해 두 번 토글한다(ESC로는 닫히지 않음).
        bool? ApplyMic(bool desired)
        {
            var tp = OpenMicToggle();
            if (tp == null) return null;
            bool cur = IsOn(tp);
            tp.Toggle();
            Thread.Sleep(350);
            if (cur == desired)
            {
                var tp2 = OpenMicToggle();
                if (tp2 == null) return null;
                tp2.Toggle();
                Thread.Sleep(350);
                tp = tp2;
            }
            // 검증: 토글 후 남아 있는 요소에서 실제 상태를 읽는다
            try { return IsOn(tp); }
            catch (UIA.ElementNotAvailableException) { return null; }
        }

        // 메뉴가 이미 열려 있는 상태(이전 시도 중단 등)도 처리: 열린 단계부터 이어서 진행
        UIA.TogglePattern OpenMicToggle()
        {
            UIA.AutomationElement mi = FindId("MicrophoneMenuFlyoutItem");
            if (mi == null)
            {
                UIA.AutomationElement pb = FindId("PreferencesButton");
                if (pb == null)
                {
                    var sb = FindId("SettingsButton");
                    if (sb == null) return null;     // 라이브 캡션 UI가 아직 로드되지 않음
                    ((UIA.InvokePattern)sb.GetCurrentPattern(UIA.InvokePattern.Pattern)).Invoke();
                    for (int i = 0; i < 12 && pb == null; i++) { Thread.Sleep(120); pb = FindId("PreferencesButton"); }
                    if (pb == null) return null;
                }
                ((UIA.ExpandCollapsePattern)pb.GetCurrentPattern(UIA.ExpandCollapsePattern.Pattern)).Expand();
                for (int i = 0; i < 12 && mi == null; i++) { Thread.Sleep(120); mi = FindId("MicrophoneMenuFlyoutItem"); }
                if (mi == null) return null;
            }
            return (UIA.TogglePattern)mi.GetCurrentPattern(UIA.TogglePattern.Pattern);
        }
        void ReadOriginalPosition()
        {
            try
            {
                using (var k = Registry.CurrentUser.OpenSubKey(RegKey))
                {
                    if (k == null) return;
                    object x = k.GetValue("xPosition"), y = k.GetValue("yPosition");
                    if (x is int && (int)x > HiddenPos + 500) origX = (int)x;
                    if (y is int && (int)y > HiddenPos + 500) origY = (int)y;
                }
            }
            catch { }
        }

        void RestoreRegistryPosition()
        {
            try
            {
                using (var k = Registry.CurrentUser.CreateSubKey(RegKey))
                {
                    k.SetValue("xPosition", origX, RegistryValueKind.DWord);
                    k.SetValue("yPosition", origY, RegistryValueKind.DWord);
                }
            }
            catch { }
        }

        public void Shutdown(bool closeLiveCaptions)
        {
            running = false;
            try { if (thread != null) thread.Join(1500); } catch { }
            if (closeLiveCaptions) KillProcess();
            else
            {
                try
                {
                    if (window != null) ShowWindowNative();
                }
                catch { }
                RestoreRegistryPosition();
            }
        }
    }
}
