// Windows 녹음 장치(마이크) 조회/기본 장치 변경
// 라이브 캡션은 마이크 장치를 고를 수 없고 Windows '기본 녹음 장치'만 듣기 때문에,
// 스피커폰·헤드셋 등 여러 마이크가 연결된 PC에서는 말하는 장치를 기본 장치로 지정해야 인식된다.
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;

namespace LiveCaptionKE
{
    public class MicDevice
    {
        public string Id;
        public string Name;
        public bool IsDefault;      // 기본 장치(콘솔) = 라이브 캡션이 듣는 마이크
        public bool IsDefaultComm;  // 기본 통신 장치 = Teams 등 통화 앱 기본값
    }

    public static class AudioDevices
    {
        [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class MMDeviceEnumeratorCom { }
        [ComImport, Guid("870AF99C-171D-4F9E-AF0D-E63DF40C2BC9")] class PolicyConfigCom { }

        [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IMMDeviceEnumerator
        {
            [PreserveSig] int EnumAudioEndpoints(int dataFlow, int stateMask, out IMMDeviceCollection devices);
            [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice device);
        }

        [ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IMMDeviceCollection
        {
            [PreserveSig] int GetCount(out int count);
            [PreserveSig] int Item(int index, out IMMDevice device);
        }

        [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IMMDevice
        {
            [PreserveSig] int Activate(ref Guid iid, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object iface);
            [PreserveSig] int OpenPropertyStore(int access, out IPropertyStore store);
            [PreserveSig] int GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
            [PreserveSig] int GetState(out int state);
        }

        [ComImport, Guid("886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IPropertyStore
        {
            [PreserveSig] int GetCount(out int count);
            [PreserveSig] int GetAt(int index, out PropertyKey key);
            [PreserveSig] int GetValue(ref PropertyKey key, out PropVariant value);
        }

        // 비공개(그러나 Windows 7~11에서 널리 쓰이는) 기본 장치 변경 인터페이스
        [ComImport, Guid("F8679F50-850A-41CF-9C72-430F290290C8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IPolicyConfig
        {
            [PreserveSig] int GetMixFormat([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr fmt);
            [PreserveSig] int GetDeviceFormat([MarshalAs(UnmanagedType.LPWStr)] string id, int def, IntPtr fmt);
            [PreserveSig] int ResetDeviceFormat([MarshalAs(UnmanagedType.LPWStr)] string id);
            [PreserveSig] int SetDeviceFormat([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr ep, IntPtr mix);
            [PreserveSig] int GetProcessingPeriod([MarshalAs(UnmanagedType.LPWStr)] string id, int def, IntPtr a, IntPtr b);
            [PreserveSig] int SetProcessingPeriod([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr a);
            [PreserveSig] int GetShareMode([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr mode);
            [PreserveSig] int SetShareMode([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr mode);
            [PreserveSig] int GetPropertyValue([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr key, IntPtr val);
            [PreserveSig] int SetPropertyValue([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr key, IntPtr val);
            [PreserveSig] int SetDefaultEndpoint([MarshalAs(UnmanagedType.LPWStr)] string id, int role);
            [PreserveSig] int SetEndpointVisibility([MarshalAs(UnmanagedType.LPWStr)] string id, int visible);
        }

        [StructLayout(LayoutKind.Sequential)]
        struct PropertyKey { public Guid fmtid; public int pid; }

        [StructLayout(LayoutKind.Sequential)]
        struct PropVariant { public ushort vt; public ushort r1, r2, r3; public IntPtr p; public IntPtr p2; }

        [DllImport("ole32.dll")] static extern int PropVariantClear(ref PropVariant pv);

        const int eCapture = 1, eConsole = 0, eMultimedia = 1, eCommunications = 2, DEVICE_STATE_ACTIVE = 1;

        static string NameOf(IMMDevice dev)
        {
            try
            {
                IPropertyStore ps;
                if (dev.OpenPropertyStore(0, out ps) != 0 || ps == null) return null;
                var key = new PropertyKey { fmtid = new Guid("A45C254E-DF1C-4EFD-8020-67D146A850E0"), pid = 14 }; // PKEY_Device_FriendlyName
                PropVariant v;
                if (ps.GetValue(ref key, out v) != 0) return null;
                string s = v.vt == 31 ? Marshal.PtrToStringUni(v.p) : null;
                PropVariantClear(ref v);
                return s;
            }
            catch { return null; }
        }

        static string DefaultId(IMMDeviceEnumerator en, int role)
        {
            try
            {
                IMMDevice dev; string id;
                if (en.GetDefaultAudioEndpoint(eCapture, role, out dev) != 0 || dev == null) return null;
                dev.GetId(out id);
                return id;
            }
            catch { return null; }
        }

        /// <summary>사용 가능한(연결된) 녹음 장치 목록</summary>
        public static List<MicDevice> List()
        {
            var list = new List<MicDevice>();
            try
            {
                var en = (IMMDeviceEnumerator)new MMDeviceEnumeratorCom();
                string defId = DefaultId(en, eConsole), commId = DefaultId(en, eCommunications);
                IMMDeviceCollection col;
                if (en.EnumAudioEndpoints(eCapture, DEVICE_STATE_ACTIVE, out col) != 0 || col == null) return list;
                int n; col.GetCount(out n);
                for (int i = 0; i < n; i++)
                {
                    IMMDevice d; string id;
                    if (col.Item(i, out d) != 0 || d == null) continue;
                    d.GetId(out id);
                    list.Add(new MicDevice { Id = id, Name = NameOf(d) ?? id, IsDefault = id == defId, IsDefaultComm = id == commId });
                }
            }
            catch { }
            return list;
        }

        /// <summary>기본 녹음 장치 이름 (라이브 캡션이 사용하는 마이크)</summary>
        public static string DefaultMic()
        {
            foreach (var d in List()) if (d.IsDefault) return d.Name;
            return null;
        }

        /// <summary>지정한 장치를 Windows 기본 녹음 장치로 설정 (콘솔+멀티미디어, 선택 시 통신까지)</summary>
        public static bool SetDefault(string id, bool alsoCommunications)
        {
            try
            {
                var pc = (IPolicyConfig)new PolicyConfigCom();
                int hr = pc.SetDefaultEndpoint(id, eConsole);
                pc.SetDefaultEndpoint(id, eMultimedia);
                if (alsoCommunications) pc.SetDefaultEndpoint(id, eCommunications);
                return hr == 0;
            }
            catch { return false; }
        }
    }
}