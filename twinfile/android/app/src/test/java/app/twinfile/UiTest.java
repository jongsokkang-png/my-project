package app.twinfile;

import static org.junit.Assert.*;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class UiTest {
    File home; MainActivity a; org.robolectric.android.controller.ActivityController<MainActivity> ctl;
    static File w(File f, int n) throws Exception { f.getParentFile().mkdirs(); try (FileOutputStream o = new FileOutputStream(f)) { o.write(new byte[n]); } return f; }

    @Before public void up() throws Exception {
        ShadowMimeTypeMap m = Shadows.shadowOf(android.webkit.MimeTypeMap.getSingleton()); String[] mm = {"png", "image/png", "mp3", "audio/mpeg", "mp4", "video/mp4", "txt", "text/plain", "zip", "application/zip", "pdf", "application/pdf"}; for (int i = 0; i < mm.length; i += 2) m.addExtensionMimeTypeMapping(mm[i], mm[i + 1]);
        home = Environment.getExternalStorageDirectory();
        ShadowStatFs.registerStats(home, 60000000, 21000000, 21000000);
        for (String d : new String[]{"Android", "DCIM/Camera", "Download/업무자료/계약서", "Movies", "Music", "Pictures/여행"}) new File(home, d).mkdirs();
        w(new File(home, "Download/TwinFile_9.apk"), 53728); w(new File(home, "Download/주간보고_52주차.pdf"), 2400000);
        w(new File(home, "Download/backup.zip"), 18000000); w(new File(home, "Download/메모.txt"), 812);
        w(new File(home, "Download/업무자료/2027 터미널 운영계획 최종본 (수정3).pptx"), 7300000); w(new File(home, "Download/업무자료/견적.xlsx"), 45000);
        w(new File(home, "Music/노래.mp3"), 5200000); w(new File(home, "Movies/영상.mp4"), 1000); w(new File(home, ".hidden"), 5);
        Bitmap b = Bitmap.createBitmap(200, 150, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.drawColor(0xFF3F88C5); Paint p = new Paint(); p.setColor(0xFFFFE066); c.drawCircle(100, 70, 45, p);
        try (FileOutputStream o = new FileOutputStream(new File(home, "DCIM/Camera/20261229_101500.png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
    }
    void start() throws Exception {
        ctl = Robolectric.buildActivity(MainActivity.class);
        ctl.get().setTheme(android.R.style.Theme_Material_NoActionBar);
        a = ctl.setup().get(); settle();
    }
    void settle() throws Exception { for (int i = 0; i < 12; i++) { Thread.sleep(25); Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); } }
    void waitJob() throws Exception { for (int i = 0; i < 100 && a.busy; i++) settle(); assertFalse(a.busy); }
    void shot(View v, String n) throws Exception {
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888); v.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(System.getProperty("shots") + "/" + n + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
    }
    MainActivity.Node node(int pane, String path) { for (MainActivity.Node n : a.panes[pane].nodes) if (n.cloud == null && n.f.equals(path.isEmpty() ? home : new File(home, path))) return n; throw new AssertionError("no row " + path); }
    void click(int pane, String path) throws Exception { a.panes[pane].click(node(pane, path)); settle(); }
    void check(int pane, String path) { a.panes[pane].setChecked(node(pane, path), true); a.panes[pane].notifyDataSetChanged(); a.activate(pane); }
    void ok() throws Exception { AlertDialog d = ShadowAlertDialog.getLatestAlertDialog(); assertTrue(d.isShowing()); d.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); settle(); waitJob(); }

    @Test @Config(qualifiers = "w360dp-h740dp-port-xxhdpi") public void portrait() throws Exception {
        start(); click(0, "Download"); click(0, "Download/업무자료"); click(0, "Download/업무자료"); click(0, "Download/업무자료");
        shot(a.getWindow().getDecorView(), "1_portrait");
        assertFalse(a.split.isWide());
        check(0, "Download/메모.txt"); check(0, "Download/backup.zip"); settle(); shot(a.getWindow().getDecorView(), "2_selected");
        a.panes[0].longClick(node(0, "Download/주간보고_52주차.pdf")); settle(); shot(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "3_menu");
        ShadowDialog.getLatestDialog().dismiss();
        a.action(MainActivity.A_SWAP); settle(); assertEquals(1, a.active);
        a.panes[1].click(node(1, "DCIM")); settle(); click(1, "DCIM/Camera"); settle(); boolean thumb = false; for (Object o : a.cache.snapshot().values()) thumb |= o instanceof android.graphics.drawable.BitmapDrawable; assertTrue(thumb); click(1, "Music"); click(1, "Movies"); shot(a.getWindow().getDecorView(), "4_right_pane");
        // 손가락으로 오른쪽으로 밀면 왼쪽 창으로 돌아온다
        long t = SystemClock.uptimeMillis(); View root = a.split; int W = root.getWidth();
        root.dispatchTouchEvent(MotionEvent.obtain(t, t, 0, W * .4f, 900, 0));
        for (int i = 1; i <= 10; i++) root.dispatchTouchEvent(MotionEvent.obtain(t, t + i * 20, 2, W * (.4f + .055f * i), 900, 0));
        root.dispatchTouchEvent(MotionEvent.obtain(t, t + 220, 1, W * .95f, 900, 0)); settle();
        assertEquals(0, a.active); assertEquals(0, root.getScrollX());
    }

    @Test @Config(qualifiers = "w740dp-h360dp-land-xxhdpi") public void landscape() throws Exception {
        start(); click(0, "Download"); click(1, "DCIM"); click(1, "DCIM/Camera"); settle();
        assertTrue(a.split.isWide()); shot(a.getWindow().getDecorView(), "5_landscape");
    }

    @Test @Config(qualifiers = "w360dp-h740dp-port-xxhdpi") public void operations() throws Exception {
        start(); click(0, "Download"); click(1, "Music");
        check(0, "Download/메모.txt"); a.action(MainActivity.A_COPY); ok();
        assertTrue(new File(home, "Music/메모.txt").exists()); assertTrue(new File(home, "Download/메모.txt").exists()); assertTrue(a.panes[0].checked.isEmpty());
        check(0, "Download/주간보고_52주차.pdf"); a.action(MainActivity.A_MOVE); ok();
        assertEquals(2400000, new File(home, "Music/주간보고_52주차.pdf").length()); assertFalse(new File(home, "Download/주간보고_52주차.pdf").exists());
        check(0, "Download/업무자료"); a.action(MainActivity.A_ZIP); ok();
        File zip = new File(home, "Music/업무자료.zip"); assertTrue(zip.length() > 0);
        a.activate(1); a.openZip(zip); AlertDialog d = ShadowAlertDialog.getLatestAlertDialog(); d.getListView().performItemClick(null, 0, 0); settle(); waitJob();
        assertTrue(new File(home, "Music/업무자료/업무자료/견적.xlsx").exists());
        check(1, "Music/노래.mp3"); a.action(MainActivity.A_DELETE);
        assertTrue(new File(home, "Music/노래.mp3").exists()); ok(); assertFalse(new File(home, "Music/노래.mp3").exists());
        // 이름 변경, 새 폴더
        check(1, "Music/메모.txt"); a.action(MainActivity.A_RENAME); type("새메모.txt"); ok(); assertTrue(new File(home, "Music/새메모.txt").exists());
        a.action(MainActivity.A_MKDIR); type("신규"); ok(); assertTrue(new File(home, "Music/신규").isDirectory());
        // 롱클릭 대상은 그 항목 하나뿐 (다른 선택에 영향 없음)
        check(1, "Music/신규"); a.action(MainActivity.A_DELETE, MainActivity.prune(Collections.singletonList(new File(home, "Music/새메모.txt"))), new ArrayList<MainActivity.Node>()); ok();
        assertTrue(new File(home, "Music/신규").exists()); assertFalse(new File(home, "Music/새메모.txt").exists());
        // 전체 선택 토글, 숨김, 정렬
        a.panes[1].checked.clear(); a.action(MainActivity.A_SELECT); assertEquals(4, a.panes[1].checked.size()); a.action(MainActivity.A_SELECT); assertEquals(0, a.panes[1].checked.size());
        for (int i = 0; i < 6; i++) { a.sortMode = i; a.refresh(); settle(); }
        for (int i = 0; i < a.panes[0].getCount(); i++) a.panes[0].getView(i, null, null);
        a.action(MainActivity.A_INFO); settle(); shot(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "6_info"); ShadowDialog.getLatestDialog().dismiss();
        a.action(MainActivity.A_MORE); settle(); ShadowDialog.getLatestDialog().dismiss();
        a.search(home, "견적"); settle(); AlertDialog s = ShadowAlertDialog.getLatestAlertDialog(); assertEquals(3 - 1, s.getListView().getCount()); s.dismiss();
        a.onBackPressed(); assertEquals(home, a.panes[1].cur);
        // 선택 없이 복사: 안내만
        a.clearChecks(); a.action(MainActivity.A_COPY); assertTrue(ShadowToast.getTextOfLatestToast().contains("체크"));
    }
    void type(String s) { AlertDialog d = ShadowAlertDialog.getLatestAlertDialog(); find(d.getWindow().getDecorView()).setText(s); }
    EditText find(View v) { if (v instanceof EditText) return (EditText) v; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { EditText e = find(((ViewGroup) v).getChildAt(i)); if (e != null) return e; } return null; }

    @Test @Config(qualifiers = "w360dp-h740dp-port-xxhdpi") public void cloudSignedOutAndPrune() throws Exception {
        start(); MainActivity.Node g = a.panes[0].nodes.get(a.panes[0].nodes.size() - 2); assertEquals("Google Drive", g.label);
        a.panes[0].click(g); assertEquals("app.twinfile.CloudActivity", Shadows.shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        File x = new File("/a/b"), y = new File("/a/b/c"), z = new File("/a/bc");
        assertEquals(Arrays.asList(x, z), MainActivity.prune(Arrays.asList(y, x, z)));
    }

    // 로그인된 웹하드: 목록·오류 화면, 받기/올리기 규칙
    @Test @Config(qualifiers = "w360dp-h740dp-port-xxhdpi") public void cloudSignedIn() throws Exception {
        start(); Cloud c = a.clouds[0]; c.st.put(c.p + "refresh", "x"); c.st.put(c.p + "rw", "1"); assertTrue(c.canWrite());
        List<Cloud.Item> l = new ArrayList<>();
        String[] names = {"사진 모음", "계약서.pdf", "회의록.docx"};
        for (int i = 0; i < 3; i++) { Cloud.Item it = new Cloud.Item(); it.id = "id" + i; it.name = names[i]; it.folder = i == 0; it.size = i * 90000; it.modified = 1798500000000L; l.add(it); }
        a.cloudKids.put(c.p + "#root", l); a.panes[1].expanded.add(c.p + "#root"); a.refresh(); a.activate(1); settle(); shot(a.getWindow().getDecorView(), "7_cloud");
        MainActivity.Node n = null, root = null; for (MainActivity.Node k : a.panes[1].nodes) { if (k.item == l.get(1)) n = k; if (k.cloud == c && k.item == null) root = k; }
        a.panes[1].setChecked(n, true); a.action(MainActivity.A_MOVE); assertTrue(ShadowToast.getTextOfLatestToast().contains("복사"));
        a.action(MainActivity.A_COPY); assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing()); ShadowAlertDialog.getLatestAlertDialog().dismiss();
        a.clearChecks(); a.panes[1].cloudCur = root; a.activate(0); click(0, "Download"); check(0, "Download/메모.txt");
        a.action(MainActivity.A_ZIP); assertTrue(ShadowToast.getTextOfLatestToast().contains("올리기"));
        a.action(MainActivity.A_COPY); assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());
    }

    /** 두 클라우드를 흉내 내는 서버. 실제 앱의 전송 코드가 HTTP로 접속한다. */
    static class Fake {
        com.sun.net.httpserver.HttpServer s; String base; Map<String, String[]> items = Collections.synchronizedMap(new LinkedHashMap<>()); Map<String, byte[]> data = new HashMap<>(); int seq = 0, throttle = 0; List<String> bad = new ArrayList<>();
        // items: id -> {parent, name, folder?"1":"", mime}
        String put(String parent, String name, byte[] d, String mime) { String id = "n" + (++seq); items.put(id, new String[]{parent, name, d == null ? "1" : "", mime}); if (d != null) data.put(id, d); return id; }
        String js(String id, boolean g) { String[] x = items.get(id); return "{\"id\":\"" + id + "\",\"name\":" + Cloud.q(x[1]) + (g ? ",\"mimeType\":\"" + (x[2].equals("1") ? "application/vnd.google-apps.folder" : x[3]) + "\"" : x[2].equals("1") ? ",\"folder\":{}" : "") + ",\"size\":\"" + (data.containsKey(id) ? data.get(id).length : 0) + "\"}"; }
        String kids(String p, boolean g) { StringBuilder b = new StringBuilder(); for (String id : new ArrayList<>(items.keySet())) if (items.get(id)[0].equals(p)) b.append(b.length() > 0 ? "," : "").append(js(id, g)); return "[" + b + "]"; }
        String path(String id) { String r = ""; while (!id.equals("root")) { r = "/" + items.get(id)[1] + r; id = items.get(id)[0]; } return r; }
        Set<String> paths() { Set<String> r = new TreeSet<>(); for (String id : items.keySet()) r.add(path(id)); return r; }
        byte[] at(String p) { for (String id : items.keySet()) if (path(id).equals(p)) return data.get(id); return null; }
        Fake(final boolean g) throws Exception {
            s = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0); base = "http://127.0.0.1:" + s.getAddress().getPort();
            s.createContext("/", x -> { try {
                String u = x.getRequestURI().getPath(), q = String.valueOf(x.getRequestURI().getQuery()).replace('+', ' '), m = x.getRequestMethod(); ByteArrayOutputStream bo = new ByteArrayOutputStream(); x.getRequestBody().transferTo(bo); byte[] body = bo.toByteArray(); String t = new String(body, "UTF-8"); byte[] out = null; int code = 200;
                if (throttle > 0) { throttle--; code = 429; out = "slow".getBytes(); }
                else if (g && m.equals("GET") && u.equals("/files")) out = ("{\"files\":" + kids(q.replaceAll(".*q='([^']+)' in.*", "$1"), true) + "}").getBytes("UTF-8");
                else if (g && m.equals("GET")) { String id = u.split("/")[2]; if (bad.contains(id)) { code = 500; out = "x".getBytes(); } else out = data.get(id); }
                else if (g && u.endsWith("/copy")) { Map<?, ?> j = (Map<?, ?>) Json.parse(t); String o = u.split("/")[2]; String id = put((String) ((List<?>) j.get("parents")).get(0), (String) j.get("name"), data.get(o), items.get(o)[3]); out = ("{\"id\":\"" + id + "\"}").getBytes(); }
                else if (g && m.equals("POST")) { Map<?, ?> j = (Map<?, ?>) Json.parse(t); boolean f = u.equals("/files"); String id = put((String) ((List<?>) j.get("parents")).get(0), (String) j.get("name"), f ? null : new byte[0], "x/y"); x.getResponseHeaders().add("Location", base + "/put/" + id); out = ("{\"id\":\"" + id + "\"}").getBytes(); }
                else if (m.equals("PUT") && u.startsWith("/put/")) { String id = u.substring(5); ByteArrayOutputStream a = new ByteArrayOutputStream(); a.write(data.get(id)); a.write(body); data.put(id, a.toByteArray()); out = "{}".getBytes(); }
                else if (m.equals("GET") && u.endsWith("/children")) { String[] a = u.split("/"); out = ("{\"value\":" + kids(a[3].equals("root") ? "root" : a[4], false) + "}").getBytes("UTF-8"); }
                else if (m.equals("GET")) { String id = u.split("/")[4]; if (bad.contains(id)) { code = 500; out = "x".getBytes(); } else out = data.get(id); }
                else if (u.endsWith("/children")) { String[] a = u.split("/"); String id = put(a[3].equals("root") ? "root" : a[4], (String) ((Map<?, ?>) Json.parse(t)).get("name"), null, ""); out = ("{\"id\":\"" + id + "\"}").getBytes(); }
                else { String[] a = u.split(":/"); String[] h = a[0].split("/"); String id = put(h[3].equals("root") ? "root" : h[4], a[1], body.length > 0 && m.equals("PUT") ? body : new byte[0], ""); out = ("{\"id\":\"" + id + "\",\"uploadUrl\":\"" + base + "/put/" + id + "\"}").getBytes(); }
                x.sendResponseHeaders(code, out.length == 0 ? -1 : out.length); if (out.length > 0) x.getResponseBody().write(out); x.close();
            } catch (Throwable e) { e.printStackTrace(); x.close(); } }); s.start();
        }
        void wire(Cloud c) { c.api = base; c.upload = base + "/up"; c.access = "t"; c.expires = Long.MAX_VALUE; c.st.put(c.p + "refresh", "x"); c.st.put(c.p + "rw", "1"); }
    }
    static byte[] rnd(int n) { byte[] b = new byte[n]; new Random(n).nextBytes(b); return b; }
    static final CloudCopy.Progress GO = new CloudCopy.Progress() { public void step(int d, String n) { } public boolean cancelled() { return false; } };
    MainActivity.Node cnode(int pane, String name) { for (MainActivity.Node n : a.panes[pane].nodes) if (n.item != null && n.item.name.equals(name)) return n; throw new AssertionError("no " + name); }

    // 스크린샷과 같은 상황: OneDrive의 UTIL → Google Drive 최상위(이미 UTIL 있음), 화면 버튼으로 실행
    @Test @Config(qualifiers = "w700dp-h780dp-xhdpi") public void cloudToCloudFromScreen() throws Exception {
        start(); Fake one = new Fake(false), goo = new Fake(true); goo.wire(a.clouds[0]); one.wire(a.clouds[1]);
        String util = one.put("root", "UTIL", null, ""), sub = one.put(util, "하위 폴더", null, ""); one.put(util, "도구.zip", rnd(6000000), ""); one.put(sub, "읽기 #1.txt", rnd(10), ""); one.put(sub, "빈파일.txt", new byte[0], ""); one.put(util, "빈 폴더", null, "");
        goo.put("root", "UTIL", null, "");
        a.panes[0].click(a.panes[0].nodes.get(a.panes[0].nodes.size() - 1)); a.panes[1].click(a.panes[1].nodes.get(a.panes[1].nodes.size() - 2));
        for (int i = 0; i < 8; i++) settle();
        a.panes[0].setChecked(cnode(0, "UTIL"), true); a.activate(0); a.action(MainActivity.A_COPY); settle();
        shot(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "8_confirm"); ok();
        System.out.println(ShadowToast.getTextOfLatestToast());
        assertEquals(new TreeSet<>(Arrays.asList("/UTIL", "/UTIL (1)", "/UTIL (1)/도구.zip", "/UTIL (1)/빈 폴더", "/UTIL (1)/하위 폴더", "/UTIL (1)/하위 폴더/빈파일.txt", "/UTIL (1)/하위 폴더/읽기 #1.txt")), goo.paths());
        assertArrayEquals(rnd(6000000), goo.at("/UTIL (1)/도구.zip")); assertEquals(6, one.items.size());
        assertTrue(ShadowToast.getTextOfLatestToast().contains("파일 3개, 폴더 3개")); assertFalse(new File(a.getCacheDir(), "xfer").exists());
        for (int i = 0; i < 8; i++) settle(); cnode(1, "UTIL (1)"); shot(a.getWindow().getDecorView(), "9_done");
    }
    @Test public void cloudToCloudOtherCases() throws Exception {
        start(); Fake one = new Fake(false), goo = new Fake(true); Cloud g = a.clouds[0], o = a.clouds[1]; goo.wire(g); one.wire(o); File tmp = new File(a.getCacheDir(), "xfer");
        // 구글 → 원드라이브: 쓸 수 없는 글자 변환, 12MB 분할 전송, 일부 실패해도 계속, 요청 제한 시 재시도
        String f = goo.put("root", "자료: 2026?", null, ""); goo.put(f, "큰파일.bin", rnd(12000000), "x/y"); String b = goo.put(f, "고장.pdf", rnd(5), "x/y"); goo.put(f, "정상.pdf", rnd(7), "x/y"); goo.bad.add(b);
        Cloud.Item it = g.list(null).get(0); CloudCopy c = new CloudCopy(o, null, tmp, GO); c.gap = 5; one.throttle = 2; goo.throttle = 1; c.copy(g, it);
        assertEquals(new TreeSet<>(Arrays.asList("/자료_ 2026_", "/자료_ 2026_/정상.pdf", "/자료_ 2026_/큰파일.bin")), one.paths()); assertArrayEquals(rnd(12000000), one.at("/자료_ 2026_/큰파일.bin"));
        assertEquals(1, c.errs.size()); assertEquals(2, c.files); assertTrue(c.result().startsWith("일부 실패"));
        // 같은 구글 안: 자기 하위 폴더로 복사해도 끝없이 반복되지 않음
        String in = goo.put(f, "안쪽", null, ""); goo.bad.clear(); c = new CloudCopy(g, in, tmp, GO); c.copy(g, it);
        assertTrue(c.errs.isEmpty()); assertTrue(goo.paths().contains("/자료: 2026?/안쪽/자료: 2026?/정상.pdf")); assertFalse(goo.paths().contains("/자료: 2026?/안쪽/자료: 2026?/안쪽/자료: 2026?"));
        // 중지
        final int[] n = {0}; int before = one.items.size(); c = new CloudCopy(o, null, tmp, new CloudCopy.Progress() { public void step(int d, String s) { n[0]++; } public boolean cancelled() { return n[0] >= 1; } }); c.copy(g, it);
        assertTrue(c.stopped); assertEquals(before + 1, one.items.size()); assertTrue(c.result().startsWith("중단됨"));
        // 상위 폴더와 하위 항목을 함께 선택하면 한 번만
        MainActivity.Node p = new MainActivity.Node(), k = new MainActivity.Node(); p.cloud = k.cloud = g; p.item = it; k.parent = p; k.item = g.list(it.id).get(0); Map<String, MainActivity.Node> m = new LinkedHashMap<>(); m.put(k.key(), k); m.put(p.key(), p); assertEquals(Arrays.asList(p), MainActivity.pruneCloud(m));
    }

    @Test public void loginFlow() throws Exception {
        final String[] body = {null};
        com.sun.net.httpserver.HttpServer t = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        t.createContext("/", x -> { ByteArrayOutputStream b = new ByteArrayOutputStream(); x.getRequestBody().transferTo(b); body[0] = b.toString("UTF-8"); byte[] o = "{\"access_token\":\"A\",\"refresh_token\":\"R\",\"expires_in\":3600}".getBytes(); x.sendResponseHeaders(200, o.length); x.getResponseBody().write(o); x.close(); }); t.start();
        final Map<String, String> m = new HashMap<>();
        Cloud c = new Cloud(false, new Cloud.Store() { public String get(String k) { return m.get(k); } public void put(String k, String v) { m.put(k, v); } });
        c.tokenUrl = "http://127.0.0.1:" + t.getAddress().getPort() + "/token";
        java.net.ServerSocket ss = new java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1")); int port = ss.getLocalPort(); c.authUrl(port);
        Thread th = new Thread(() -> { try { for (String q : new String[]{"state=bad&code=X", "state=" + c.state + "&code=OK%2F1"}) { java.net.Socket k = new java.net.Socket("127.0.0.1", port); k.getOutputStream().write(("GET /?" + q + " HTTP/1.1\r\n\r\n").getBytes()); k.getInputStream().read(); k.close(); } } catch (Exception e) { e.printStackTrace(); } }); th.start();
        c.awaitLogin(ss); th.join(); ss.close(); t.stop(0);
        assertTrue(c.canWrite()); assertTrue(body[0].contains("code=OK%2F1"));
    }
}
