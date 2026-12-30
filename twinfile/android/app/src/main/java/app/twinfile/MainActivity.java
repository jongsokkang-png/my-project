package app.twinfile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Parcelable;
import android.os.StatFs;
import android.os.StrictMode;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.MimeTypeMap;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** X-plore 방식 화면: 어두운 2분할 트리 + 가운데 세로 버튼 막대. */
public class MainActivity extends Activity {
    static final int REQ_EXPORT = 10, REQ_IMPORT = 11;
    static final String[] SORTS = {"이름순 (가→하)", "이름순 (하→가)", "수정시간 최신순", "수정시간 오래된순", "생성시간 최신순", "생성시간 오래된순"};

    // 색
    static final int BG = 0xFF24282B, BAR = 0xFF1B1F22, TOOL = 0xFF30383D, ROOT_BG = 0xFF2D3337, CUR_BG = 0xFF34474F, CHECK_BG = 0xFF4A4526;
    static final int HEAD_ON = 0xFF1F6E8C, HEAD_OFF = 0xFF30383D, TXT = 0xFFECEFF1, DIM = 0xFF9FAEB6, LINE = 0xFF5E6E77, ACCENT = 0xFFFFCA4B, DIV = 0xFF353C40;

    // 동작 번호
    static final int A_COPY = 0, A_MOVE = 1, A_DELETE = 2, A_RENAME = 3, A_MKDIR = 4, A_ZIP = 5, A_SEARCH = 6, A_SORT = 7, A_MORE = 8,
            A_SWAP = 9, A_SHARE = 10, A_SELECT = 11, A_INFO = 12, A_REFRESH = 13, A_OPEN = 14;

    static String pendingExpand;

    File exportSrc, importDir;
    final Pane[] panes = new Pane[2];
    int active = 0;
    boolean showHidden = false, busy = false;
    final Handler ui = new Handler();
    volatile boolean resetAfter = false;
    int sortMode = 0;
    final Cloud[] clouds = new Cloud[2];
    final Map<String, List<Cloud.Item>> cloudKids = new HashMap<String, List<Cloud.Item>>();
    final Map<String, String> cloudErr = new HashMap<String, String>();
    final Set<String> cloudLoading = new HashSet<String>();
    int cloudGen = 0;

    Split split;
    TextView title, subtitle;
    final ExecutorService bg = Executors.newFixedThreadPool(2);
    final LruCache<String, Object> cache = new LruCache<String, Object>(400);
    final Set<String> loading = new HashSet<String>();
    final Map<Integer, Drawable> iconCache = new HashMap<Integer, Drawable>();
    static final Object NONE = new Object();

    interface Input { void ok(String s); }
    interface Job { String run() throws Exception; }

    // ───────────────────────── 화면 구성 ─────────────────────────

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Keys.apply();
        initClouds();
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        sortMode = getSharedPreferences("ui", 0).getInt("sort", 0);
        showHidden = getSharedPreferences("ui", 0).getBoolean("hidden", false);
        getWindow().setStatusBarColor(BAR);
        getWindow().setNavigationBarColor(BAR);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(BAR);
        page.setFitsSystemWindows(true);
        page.addView(toolbar(), new LinearLayout.LayoutParams(-1, dp(52)));

        File home = Environment.getExternalStorageDirectory();
        for (int i = 0; i < 2; i++) panes[i] = new Pane(i, home);
        split = new Split(this, dp(58), new Split.Listener() {
            @Override public void onPane(int i) { activate(i); }
        });
        split.addView(panes[0].view);
        split.addView(buttonBar());
        split.addView(panes[1].view);
        page.addView(split, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(page);
        activate(0);
        askPermission();
    }

    View toolbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(TOOL);
        bar.setPadding(dp(12), 0, dp(4), 0);
        ImageView logo = new ImageView(this);
        logo.setImageDrawable(Ic.file(Ic.FOLDER_OPEN));
        bar.addView(logo, new LinearLayout.LayoutParams(dp(28), dp(28)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, dp(4), 0);
        title = text(17, TXT);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        subtitle = text(11, DIM);
        subtitle.setSingleLine();
        texts.addView(title);
        texts.addView(subtitle);
        bar.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        int[][] items = {{Ic.SEARCH, A_SEARCH}, {Ic.SORT, A_SORT}, {Ic.REFRESH, A_REFRESH}, {Ic.MORE, A_MORE}};
        String[] names = {"검색", "정렬", "새로고침", "더보기"};
        for (int i = 0; i < items.length; i++) {
            ImageView b = new ImageView(this);
            b.setImageDrawable(new Ic(items[i][0], TXT));
            b.setPadding(dp(11), dp(12), dp(11), dp(12));
            b.setBackground(ripple(0));
            b.setContentDescription(names[i]);
            final int a = items[i][1];
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { action(a); }
            });
            bar.addView(b, new LinearLayout.LayoutParams(dp(46), dp(48)));
        }
        return bar;
    }

    View buttonBar() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BAR);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int[][] items = {{Ic.SWAP, A_SWAP}, {Ic.COPY, A_COPY}, {Ic.MOVE, A_MOVE}, {Ic.DELETE, A_DELETE}, {Ic.RENAME, A_RENAME},
                {Ic.NEWDIR, A_MKDIR}, {Ic.PACK, A_ZIP}, {Ic.SHARE, A_SHARE}, {Ic.SELECT, A_SELECT}, {Ic.INFO, A_INFO}};
        String[] names = {"창 전환", "복사", "이동", "삭제", "이름변경", "새 폴더", "압축", "공유", "모두선택", "정보"};
        for (int i = 0; i < items.length; i++) {
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setBackground(ripple(0));
            b.setContentDescription(names[i]);
            ImageView im = new ImageView(this);
            im.setImageDrawable(new Ic(items[i][0], i == 0 ? ACCENT : TXT));
            b.addView(im, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView t = text(10, i == 0 ? ACCENT : DIM);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine();
            t.setPadding(0, dp(3), 0, 0);
            b.addView(t);
            final int a = items[i][1];
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { action(a); }
            });
            col.addView(b, new LinearLayout.LayoutParams(-1, dp(56)));
        }
        sv.addView(col);
        return sv;
    }

    TextView text(float size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    Drawable ripple(int color) {
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), color == 0 ? null : new ColorDrawable(color), new ColorDrawable(0xFFFFFFFF));
    }

    Drawable icon(int type) {
        Drawable d = iconCache.get(type);
        if (d == null) iconCache.put(type, d = type == Ic.CLOUD ? new Ic(type, 0xFF4FC3F7) : Ic.file(type));
        return d;
    }

    int dp(int i) { return Math.round(i * getResources().getDisplayMetrics().density); }

    void askPermission() {
        if (Build.VERSION.SDK_INT >= 30) {
            boolean ok = false;
            try { ok = Environment.isExternalStorageManager(); } catch (Exception e) { }
            if (ok) return;
            new AlertDialog.Builder(this).setTitle("파일 접근 권한")
                    .setMessage("폰의 파일을 보려면 다음 화면에서 '모든 파일 관리 허용'을 켜주세요.")
                    .setPositiveButton("설정 열기", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int i) {
                            try {
                                startActivity(new Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", Uri.parse("package:" + getPackageName())));
                            } catch (Exception e) {
                                startActivity(new Intent("android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"));
                            }
                        }
                    }).setNegativeButton("나중에", null).show();
            return;
        }
        if (checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, 1);
    }

    @Override protected void onResume() {
        super.onResume();
        if (pendingExpand != null) {
            panes[active].expanded.add(pendingExpand);
            pendingExpand = null;
        }
        resetClouds();
        refresh();
    }

    @Override protected void onDestroy() {
        bg.shutdownNow();
        super.onDestroy();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { refresh(); }

    void refresh() {
        for (Pane p : panes) p.rebuild();
    }

    void activate(int i) {
        active = i;
        split.show(i, true);
        for (Pane p : panes) p.header();
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ───────────────────────── 작업 실행 ─────────────────────────

    /** 상위 폴더가 함께 선택된 항목은 제외한다. */
    static List<File> prune(Iterable<File> in) {
        Set<File> all = new LinkedHashSet<File>();
        for (File f : in) all.add(f);
        List<File> out = new ArrayList<File>();
        for (File f : all) {
            boolean covered = false;
            for (File p = f.getParentFile(); p != null && !covered; p = p.getParentFile()) covered = all.contains(p);
            if (!covered) out.add(f);
        }
        return out;
    }

    static List<Node> pruneCloud(Map<String, Node> checked) {
        List<Node> out = new ArrayList<Node>();
        for (Node n : checked.values()) {
            boolean covered = false;
            for (Node p = n.parent; p != null && !covered; p = p.parent) covered = checked.containsKey(p.key());
            if (!covered) out.add(n);
        }
        return out;
    }

    void run(Job job) { run(job, false); }

    volatile boolean cancel;
    ProgressDialog progress;

    /** stoppable이면 진행 창에 '중지' 버튼을 보여주고, 누르면 cancel이 켜진다. */
    void run(final Job job, boolean stoppable) {
        if (busy) return;
        busy = true;
        cancel = false;
        final ProgressDialog pd = new ProgressDialog(this);
        pd.setMessage("작업 중...");
        pd.setCancelable(false);
        if (stoppable) pd.setButton(DialogInterface.BUTTON_NEGATIVE, "중지", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                cancel = true;
                toast("진행 중인 파일까지만 처리하고 중지합니다");
            }
        });
        pd.show();
        progress = pd;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread() {
            @Override public void run() {
                String r;
                try {
                    r = job.run();
                } catch (Throwable t) {
                    r = "오류: " + (t.getMessage() == null ? t.toString() : t.getMessage());
                }
                final String msg = r;
                ui.post(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        try { pd.dismiss(); } catch (Exception e) { }
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        clearChecks();
                        if (resetAfter) {
                            resetAfter = false;
                            resetClouds();
                        }
                        progress = null;
                        refresh();
                        if (msg.indexOf('\n') < 0) toast(msg);
                        else if (!isFinishing() && !isDestroyed())
                            new AlertDialog.Builder(MainActivity.this).setMessage(msg).setPositiveButton("닫기", null).show();
                    }
                });
            }
        }.start();
    }

    void clearChecks() {
        for (Pane p : panes) {
            p.checked.clear();
            p.cloudChecked.clear();
        }
    }

    void prompt(String t, String initial, final Input input) {
        final EditText e = new EditText(this);
        e.setSingleLine();
        e.setText(initial);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this).setTitle(t).setView(box).setPositiveButton("확인", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) { input.ok(e.getText().toString().trim()); }
        }).setNegativeButton("취소", null).show();
    }

    void confirm(String t, String msg, final Runnable r) {
        new AlertDialog.Builder(this).setTitle(t).setMessage(msg).setPositiveButton("확인", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) { r.run(); }
        }).setNegativeButton("취소", null).show();
    }

    void action(int a) {
        Pane p = panes[active];
        action(a, prune(p.checked), pruneCloud(p.cloudChecked));
    }

    void action(final int a, final List<File> targets, final List<Node> cloudItems) {
        switch (a) {
            case A_SWAP: activate(1 - active); return;
            case A_SEARCH: askSearch(); return;
            case A_SORT: sortMenu(); return;
            case A_MORE: more(targets); return;
            case A_REFRESH: resetClouds(); cache.evictAll(); refresh(); return;
            case A_SELECT: panes[active].selectAll(); return;
            case A_MKDIR: mkdir(); return;
            case A_SHARE: share(targets); return;
            case A_INFO: info(targets, cloudItems); return;
        }
        // 복사, 이동, 삭제, 이름변경, 압축
        final File dest = panes[1 - active].cur;
        final Node cloudDest = panes[1 - active].cloudCur;
        if (cloudDest != null && cloudItems.isEmpty() && !targets.isEmpty() && (a == A_COPY || a == A_MOVE || a == A_ZIP)) {
            if (a == A_COPY) upload(targets, cloudDest);
            else toast("웹하드로는 '복사'(올리기)만 됩니다");
            return;
        }
        if (cloudDest != null && !cloudItems.isEmpty() && targets.isEmpty() && a == A_COPY) {
            cloudToCloud(cloudItems, cloudDest);
            return;
        }
        if (!cloudItems.isEmpty()) {
            if (a == A_COPY && targets.isEmpty()) download(cloudItems, dest);
            else toast("웹하드 항목은 '복사'만 됩니다. 로컬 항목과 따로 선택하세요");
            return;
        }
        if (targets.isEmpty()) {
            toast("먼저 항목 오른쪽의 체크 칸을 선택하세요");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < targets.size() && i < 6; i++) sb.append("\n• ").append(targets.get(i).getName());
        if (targets.size() > 6) sb.append("\n• 외 ").append(targets.size() - 6).append("개");
        final String list = sb.toString();
        switch (a) {
            case A_COPY:
            case A_MOVE:
                final boolean mv = a == A_MOVE;
                confirm(mv ? "이동" : "복사", targets.size() + "개 항목" + list + "\n\n받는 폴더:\n" + pretty(dest), new Runnable() {
                    @Override public void run() {
                        MainActivity.this.run(new Job() {
                            @Override public String run() throws Exception {
                                for (File f : targets) {
                                    if (mv) FileOps.move(f, dest);
                                    else FileOps.copy(f, dest);
                                }
                                return targets.size() + "개 " + (mv ? "이동" : "복사") + " 완료";
                            }
                        });
                    }
                });
                break;
            case A_DELETE:
                confirm("영구 삭제", "휴지통 없이 바로 지워지며 되돌릴 수 없습니다." + list, new Runnable() {
                    @Override public void run() {
                        MainActivity.this.run(new Job() {
                            @Override public String run() throws Exception {
                                for (File f : targets) FileOps.delete(f);
                                return targets.size() + "개 삭제 완료";
                            }
                        });
                    }
                });
                break;
            case A_RENAME:
                if (targets.size() != 1) {
                    toast("하나만 선택하세요");
                    break;
                }
                prompt("이름 변경", targets.get(0).getName(), new Input() {
                    @Override public void ok(final String s) {
                        MainActivity.this.run(new Job() {
                            @Override public String run() throws Exception {
                                FileOps.rename(targets.get(0), s);
                                return "이름 변경 완료";
                            }
                        });
                    }
                });
                break;
            case A_ZIP:
                prompt("ZIP 이름 (반대편 폴더에 생성)", targets.get(0).getName() + ".zip", new Input() {
                    @Override public void ok(final String s) {
                        MainActivity.this.run(new Job() {
                            @Override public String run() throws Exception { return "생성: " + FileOps.zip(targets, dest, s).getName(); }
                        });
                    }
                });
                break;
        }
    }

    static String cloudPath(Node n) { return n.cloud.title() + " · " + (n.item == null ? "최상위" : n.item.name); }

    void mkdir() {
        final Node cc = panes[active].cloudCur;
        final File cur = panes[active].cur;
        if (cc != null && needWrite(cc.cloud)) return;
        prompt("새 폴더 (" + (cc != null ? cloudPath(cc) : pretty(cur)) + " 안에)", "", new Input() {
            @Override public void ok(final String s) {
                if (cc != null && s.length() == 0) return;
                MainActivity.this.run(new Job() {
                    @Override public String run() throws Exception {
                        if (cc != null) {
                            synchronized (cc.cloud) { cc.cloud.mkdir(cc.item == null ? null : cc.item.id, s); }
                            resetAfter = true;
                        } else FileOps.mkdir(cur, s);
                        return "폴더 생성 완료";
                    }
                });
            }
        });
    }

    void upload(final List<File> targets, final Node to) {
        if (needWrite(to.cloud)) return;
        confirm("웹하드로 올리기", targets.size() + "개 항목 (폴더는 하위 포함)\n\n받는 폴더:\n" + cloudPath(to), new Runnable() {
            @Override public void run() {
                MainActivity.this.run(new Job() {
                    @Override public String run() throws Exception {
                        List<String> errs = new ArrayList<String>();
                        int n = 0;
                        synchronized (to.cloud) {
                            for (File f : targets) n += to.cloud.uploadTree(f, to.item == null ? null : to.item.id, errs);
                        }
                        resetAfter = true;
                        return errs.isEmpty() ? "파일 " + n + "개 올리기 완료" : "파일 " + n + "개 올림, " + errs.size() + "개 실패\n" + errs.get(0);
                    }
                });
            }
        });
    }

    void cloudToCloud(final List<Node> items, final Node to) {
        if (needWrite(to.cloud)) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size() && i < 6; i++) sb.append("\n• ").append(items.get(i).item.name);
        if (items.size() > 6) sb.append("\n• 외 ").append(items.size() - 6).append("개");
        confirm("클라우드로 복사", items.size() + "개 항목 (폴더는 하위 포함)" + sb + "\n\n받는 폴더:\n" + cloudPath(to)
                + "\n\n휴대폰을 거쳐 전송되므로 데이터가 사용됩니다. 끝날 때까지 이 화면을 켜 두세요.", new Runnable() {
            @Override public void run() {
                MainActivity.this.run(new Job() {
                    @Override public String run() throws Exception {
                        File tmp = new File(getCacheDir(), "xfer");
                        CloudCopy.wipe(tmp);
                        CloudCopy c = new CloudCopy(to.cloud, to.item == null ? null : to.item.id, tmp, new CloudCopy.Progress() {
                            @Override public void step(final int done, final String name) {
                                ui.post(new Runnable() {
                                    @Override public void run() {
                                        if (progress != null) progress.setMessage("파일 " + done + "개 완료\n" + name);
                                    }
                                });
                            }
                            @Override public boolean cancelled() { return cancel; }
                        });
                        resetAfter = true;
                        try {
                            for (Node n : items) c.copy(n.cloud, n.item);
                        } finally {
                            CloudCopy.wipe(tmp);
                        }
                        return c.result();
                    }
                }, true);
            }
        });
    }

    void download(final List<Node> items, final File dest) {
        confirm("폰으로 복사", items.size() + "개 항목 (폴더는 하위 포함)\n\n받는 폴더:\n" + pretty(dest), new Runnable() {
            @Override public void run() {
                MainActivity.this.run(new Job() {
                    @Override public String run() throws Exception {
                        List<String> errs = new ArrayList<String>();
                        int n = 0;
                        for (Node x : items) synchronized (x.cloud) { n += x.cloud.downloadTree(x.item, dest, errs); }
                        return errs.isEmpty() ? "파일 " + n + "개 복사 완료" : "파일 " + n + "개 복사, " + errs.size() + "개 실패\n" + errs.get(0);
                    }
                });
            }
        });
    }

    void share(List<File> list) {
        ArrayList<Parcelable> uris = new ArrayList<Parcelable>();
        for (File f : list) if (f.isFile()) uris.add(FileProvider.share(f));
        if (uris.isEmpty()) {
            toast("공유할 파일을 선택하세요");
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
        i.setType("*/*");
        i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        ClipData cd = ClipData.newRawUri("", (Uri) uris.get(0));
        for (int k = 1; k < uris.size(); k++) cd.addItem(new ClipData.Item((Uri) uris.get(k)));
        i.setClipData(cd);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "공유"));
    }

    void info(final List<File> files, List<Node> cloudItems) {
        final SimpleDateFormat df = new SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.KOREA);
        if (files.isEmpty() && cloudItems.size() == 1) {
            Cloud.Item it = cloudItems.get(0).item;
            new AlertDialog.Builder(this).setTitle(it.name).setMessage("위치: " + cloudItems.get(0).cloud.title()
                    + (it.folder || it.size <= 0 ? "" : "\n크기: " + size(it.size))
                    + (it.modified > 0 ? "\n수정: " + df.format(new Date(it.modified)) : "")
                    + (it.created > 0 ? "\n생성: " + df.format(new Date(it.created)) : "")).setPositiveButton("닫기", null).show();
            return;
        }
        final List<File> list = files.isEmpty() && cloudItems.isEmpty() && panes[active].cloudCur == null
                ? Collections.singletonList(panes[active].cur) : files;
        if (list.isEmpty()) {
            toast("먼저 항목 오른쪽의 체크 칸을 선택하세요");
            return;
        }
        final File one = list.size() == 1 ? list.get(0) : null;
        final String base = one == null ? "" : "위치: " + pretty(one.getParentFile() == null ? one : one.getParentFile())
                + "\n수정: " + df.format(new Date(one.lastModified())) + "\n생성: " + df.format(new Date(created(one))) + "\n";
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(one == null ? list.size() + "개 항목" : name(one))
                .setMessage(base + "크기: 계산 중...").setPositiveButton("닫기", null).show();
        new Thread() {
            @Override public void run() {
                final long[] n = new long[3];
                for (File f : list) {
                    if (!d.isShowing()) return;
                    measure(f, n, d);
                }
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (!d.isShowing()) return;
                        String s = base + "크기: " + size(n[0]) + String.format(Locale.ROOT, " (%,d 바이트)", n[0]);
                        if (one == null || one.isDirectory()) s += "\n포함: 폴더 " + n[2] + "개, 파일 " + n[1] + "개";
                        d.setMessage(s);
                    }
                });
            }
        }.start();
    }

    /** n = {바이트, 파일 수, 하위 폴더 수} */
    static void measure(File f, long[] n, AlertDialog d) {
        if (Files.isSymbolicLink(f.toPath())) return;
        if (!f.isDirectory()) {
            n[0] += f.length();
            n[1]++;
            return;
        }
        File[] kids = f.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (d != null && !d.isShowing()) return;
            if (k.isDirectory()) n[2]++;
            measure(k, n, d);
        }
    }

    void sortMenu() {
        new AlertDialog.Builder(this).setTitle("정렬 (폴더 먼저)").setSingleChoiceItems(SORTS, sortMode, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                sortMode = i;
                getSharedPreferences("ui", 0).edit().putInt("sort", i).apply();
                d.dismiss();
                refresh();
            }
        }).show();
    }

    boolean needWrite(final Cloud cloud) {
        if (cloud.canWrite()) return false;
        confirm(cloud.title() + (cloud.signedIn() ? " 다시 로그인" : " 로그인"), "올리기를 쓰려면 읽기·쓰기 권한으로 한 번 더 로그인해야 합니다. 지금 로그인할까요?", new Runnable() {
            @Override public void run() {
                signOut(cloud);
                openCloudScreen(cloud);
            }
        });
        return true;
    }

    void signOut(Cloud cloud) {
        cloud.signOut();
        for (Pane p : panes) {
            p.cloudChecked.clear();
            p.cloudCur = null;
        }
    }

    void askSearch() {
        final File dir = panes[active].cur;
        prompt("검색 (" + name(dir) + " 아래)", "", new Input() {
            @Override public void ok(String s) { if (s.length() > 0) search(dir, s); }
        });
    }

    void search(final File dir, final String q) {
        final ProgressDialog pd = ProgressDialog.show(this, null, "검색 중...", true, false);
        new Thread() {
            @Override public void run() {
                final List<File> found = new ArrayList<File>();
                FileOps.search(dir, q, found, 500);
                ui.post(new Runnable() {
                    @Override public void run() {
                        try { pd.dismiss(); } catch (Exception e) { }
                        if (isFinishing() || isDestroyed()) return;
                        if (found.isEmpty()) {
                            toast("검색 결과 없음");
                            return;
                        }
                        String[] names = new String[found.size()];
                        for (int i = 0; i < names.length; i++) names[i] = found.get(i).getName() + "\n  " + pretty(found.get(i).getParentFile());
                        new AlertDialog.Builder(MainActivity.this).setTitle(names.length + "개 찾음").setItems(names, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int i) {
                                File f = found.get(i);
                                panes[active].go(f.isDirectory() ? f : f.getParentFile());
                                panes[active].reveal(f);
                                if (!f.isDirectory()) MainActivity.this.open(f);
                            }
                        }).setNegativeButton("닫기", null).show();
                    }
                });
            }
        }.start();
    }

    void more(final List<File> list) {
        String[] items = {"클라우드/다른 위치로 저장 (파일 1개)", "클라우드/다른 위치에서 가져오기", "공유 (파일)",
                showHidden ? "숨김 파일 감추기" : "숨김 파일 보기", "모두 접기", "선택 해제"};
        int[] icons = {Ic.UPLOAD, Ic.DOWNLOAD, Ic.SHARE, Ic.EYE, Ic.SORT, Ic.CHECK_OFF};
        menu(null, items, icons, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                try {
                    if (i == 0) {
                        if (list.size() != 1 || !list.get(0).isFile()) {
                            toast("파일 1개를 선택하세요");
                            return;
                        }
                        exportSrc = list.get(0);
                        Intent in = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        in.addCategory(Intent.CATEGORY_OPENABLE);
                        in.setType(mime(exportSrc));
                        in.putExtra(Intent.EXTRA_TITLE, exportSrc.getName());
                        startActivityForResult(in, REQ_EXPORT);
                    } else if (i == 1) {
                        importDir = panes[active].cur;
                        Intent in = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        in.addCategory(Intent.CATEGORY_OPENABLE);
                        in.setType("*/*");
                        in.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        startActivityForResult(in, REQ_IMPORT);
                    } else if (i == 2) {
                        share(list);
                    } else if (i == 3) {
                        showHidden = !showHidden;
                        getSharedPreferences("ui", 0).edit().putBoolean("hidden", showHidden).apply();
                        cache.evictAll();
                        refresh();
                    } else if (i == 4) {
                        panes[active].collapseAll();
                    } else {
                        clearChecks();
                        refresh();
                    }
                } catch (Exception e) {
                    toast("오류: " + e);
                }
            }
        });
    }

    /** 아이콘이 달린 메뉴 */
    void menu(String t, final String[] items, final int[] icons, DialogInterface.OnClickListener l) {
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return items.length; }
            @Override public Object getItem(int i) { return items[i]; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup g) {
                TextView tv = v instanceof TextView ? (TextView) v : text(15, TXT);
                tv.setText(items[i]);
                tv.setGravity(Gravity.CENTER_VERTICAL);
                tv.setMinHeight(dp(48));
                tv.setPadding(dp(20), dp(6), dp(16), dp(6));
                Drawable d = new Ic(icons[i], TXT);
                d.setBounds(0, 0, dp(24), dp(24));
                tv.setCompoundDrawables(d, null, null, null);
                tv.setCompoundDrawablePadding(dp(18));
                return tv;
            }
        };
        AlertDialog.Builder b = new AlertDialog.Builder(this).setAdapter(ad, l);
        if (t != null) b.setTitle(t);
        b.show();
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (exportSrc != null) b.putString("export", exportSrc.getPath());
        if (importDir != null) b.putString("import", importDir.getPath());
    }

    @Override protected void onRestoreInstanceState(Bundle b) {
        super.onRestoreInstanceState(b);
        if (b.getString("export") != null) exportSrc = new File(b.getString("export"));
        if (b.getString("import") != null) importDir = new File(b.getString("import"));
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_EXPORT && exportSrc != null) {
            final Uri to = data.getData();
            final File src = exportSrc;
            run(new Job() {
                @Override public String run() throws Exception {
                    try (InputStream in = new FileInputStream(src); OutputStream out = getContentResolver().openOutputStream(to)) {
                        FileOps.stream(in, out);
                    }
                    return "저장 완료: " + src.getName();
                }
            });
        } else if (req == REQ_IMPORT && importDir != null) {
            final List<Uri> uris = new ArrayList<Uri>();
            ClipData cd = data.getClipData();
            if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            final File dir = importDir;
            run(new Job() {
                @Override public String run() throws Exception {
                    for (Uri u : uris) importOne(u, dir);
                    return uris.size() + "개 가져오기 완료";
                }
            });
        }
    }

    void importOne(Uri u, File dir) throws Exception {
        String n = null;
        Cursor c = getContentResolver().query(u, new String[]{"_display_name"}, null, null, null);
        if (c != null) {
            if (c.moveToFirst()) n = c.getString(0);
            c.close();
        }
        n = n == null ? "" : n.replace('/', '_').replace('\\', '_');
        if (n.equals(".") || n.equals("..") || n.length() == 0) n = "가져온 파일";
        File out = FileOps.unique(dir, n);
        boolean done = false;
        try (InputStream in = getContentResolver().openInputStream(u); OutputStream os = new FileOutputStream(out)) {
            FileOps.stream(in, os);
            done = true;
        } finally {
            if (!done) out.delete();
        }
    }

    // ───────────────────────── 파일 정보 ─────────────────────────

    static String ext(File f) {
        String n = f.getName();
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static String mime(File f) {
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext(f));
        return m == null ? "application/octet-stream" : m;
    }

    static String pretty(File f) {
        String home = Environment.getExternalStorageDirectory().getPath(), p = f.getPath();
        return p.equals(home) ? "내장 저장소" : p.startsWith(home + "/") ? "내장 저장소" + p.substring(home.length()) : p;
    }

    static String name(File f) {
        return f.equals(Environment.getExternalStorageDirectory()) ? "내장 저장소" : f.getName();
    }

    static String size(long j) {
        return j < 1024 ? j + " B" : j < 1048576 ? (j / 1024) + " KB"
                : j < 1073741824 ? String.format(Locale.ROOT, "%.1f MB", j / 1048576.0) : String.format(Locale.ROOT, "%.2f GB", j / 1073741824.0);
    }

    static String gb(long j) { return String.format(Locale.ROOT, "%.1f GB", j / 1.0E9); }

    static long created(File f) {
        try {
            long t = Files.readAttributes(f.toPath(), BasicFileAttributes.class).creationTime().toMillis();
            if (t > 0) return t;
        } catch (Exception e) { }
        return f.lastModified();
    }

    static int iconType(String fileName) {
        File f = new File(fileName);
        String e = ext(f), m = mime(f);
        if (e.equals("apk") || e.equals("apks") || e.equals("xapk")) return Ic.APK;
        if (e.equals("pdf")) return Ic.PDF;
        if (Arrays.asList("zip", "7z", "rar", "tar", "gz", "tgz").contains(e)) return Ic.ZIP;
        if (m.startsWith("image/")) return Ic.IMAGE;
        if (m.startsWith("audio/")) return Ic.AUDIO;
        if (m.startsWith("video/")) return Ic.VIDEO;
        if (m.startsWith("text/") || Arrays.asList("txt", "md", "log", "json", "xml", "csv", "ini", "doc", "docx", "hwp", "hwpx", "xls", "xlsx", "ppt", "pptx").contains(e)) return Ic.TEXT;
        return Ic.FILE;
    }

    void openZip(final File f) {
        final File here = f.getParentFile(), there = panes[1 - active].cur;
        new AlertDialog.Builder(this).setTitle(f.getName()).setItems(new String[]{"여기에 압축 풀기", "반대편 폴더에 압축 풀기"}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, final int i) {
                MainActivity.this.run(new Job() {
                    @Override public String run() throws Exception { return "압축 해제: " + FileOps.unzip(f, i == 0 ? here : there).getName(); }
                });
            }
        }).show();
    }

    Runnable zipAction(final File f) {
        return new Runnable() {
            @Override public void run() { openZip(f); }
        };
    }

    void open(File f) { Opener.open(this, f, zipAction(f)); }

    @Override public void onBackPressed() {
        Pane p = panes[active];
        if (p.cloudCur != null) {
            p.cloudCur = null;
            p.rebuild();
            return;
        }
        File up = p.cur.getParentFile();
        if (p.isRoot(p.cur) || up == null) super.onBackPressed();
        else p.go(up);
    }

    static class Node {
        Cloud cloud;
        int depth;
        File f;
        Cloud.Item item;
        String label, note = "";
        boolean root;
        /** 같은 단계에서 마지막 항목인지 (연결선 모양) */
        boolean last;
        Node parent;

        String key() {
            if (cloud == null) return f.getPath();
            return cloud.p + (item == null ? "#root" : item.id);
        }

        boolean folder() { return cloud == null ? f.isDirectory() : item == null || item.folder; }
    }

    // ───────────────────────── 클라우드 ─────────────────────────

    void initClouds() {
        final SharedPreferences sp = getSharedPreferences("cloud", 0);
        Cloud.Store store = new Cloud.Store() {
            @Override public String get(String k) { return sp.getString(k, null); }
            @Override public void put(String k, String v) { sp.edit().putString(k, v).commit(); }
        };
        clouds[0] = new Cloud(true, store);
        clouds[1] = new Cloud(false, store);
    }

    List<File> localRoots() {
        List<File> out = new ArrayList<File>();
        out.add(Environment.getExternalStorageDirectory());
        for (File f : getExternalFilesDirs(null)) {
            if (f == null) continue;
            int i = f.getPath().indexOf("/Android/");
            if (i <= 0) continue;
            File r = new File(f.getPath().substring(0, i));
            if (!out.contains(r)) out.add(r);
        }
        return out;
    }

    void loadCloud(final Cloud cloud, Node node) {
        final String key = node.key();
        if (cloudKids.containsKey(key) || cloudErr.containsKey(key) || !cloudLoading.add(key)) return;
        final String id = node.item == null ? null : node.item.id;
        final int gen = cloudGen;
        new Thread() {
            @Override public void run() {
                List<Cloud.Item> list = null;
                String err = null;
                try {
                    synchronized (cloud) { list = cloud.list(id); }
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                }
                final List<Cloud.Item> l = list;
                final String e = err;
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (gen != cloudGen) return;
                        cloudLoading.remove(key);
                        if (e != null) cloudErr.put(key, e);
                        else cloudKids.put(key, l);
                        refresh();
                    }
                });
            }
        }.start();
    }

    void resetClouds() {
        cloudGen++;
        cloudKids.clear();
        cloudErr.clear();
        cloudLoading.clear();
    }

    void openCloudScreen(Cloud c) {
        startActivity(new Intent(this, CloudActivity.class).putExtra("google", c.google).putExtra("dest", panes[active].cur.getPath()));
    }

    void cloudMenu(final Cloud c) {
        if (!c.signedIn()) {
            openCloudScreen(c);
            return;
        }
        menu(c.title(), new String[]{"새로고침", "로그아웃"}, new int[]{Ic.REFRESH, Ic.OPEN}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                if (i == 1) signOut(c);
                resetClouds();
                refresh();
            }
        });
    }

    void fetchCloud(final Node node, final boolean choose) {
        if (busy) return;
        busy = true;
        final ProgressDialog pd = ProgressDialog.show(this, null, "내려받는 중...", true, false);
        new Thread() {
            @Override public void run() {
                File got = null;
                String err = null;
                try {
                    synchronized (node.cloud) { got = node.cloud.download(node.item, new File(getExternalCacheDir(), "cloud")); }
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                }
                final File f = got;
                final String e = err;
                ui.post(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        try { pd.dismiss(); } catch (Exception x) { }
                        if (isFinishing() || isDestroyed()) return;
                        if (e != null) toast("오류: " + e);
                        else if (choose) Opener.choose(MainActivity.this, f, null);
                        else Opener.open(MainActivity.this, f, null);
                    }
                });
            }
        }.start();
    }

    // ───────────────────────── 미리보기 / 폴더 개수 (백그라운드) ─────────────────────────

    /** 캐시된 값(없으면 null)을 돌려주고, 아직 없으면 뒤에서 계산한 뒤 목록을 갱신한다. */
    Object lazy(final Node n, final int type) {
        final String key = n.f.getPath() + "|" + n.f.lastModified() + "|" + showHidden;
        Object o = cache.get(key);
        if (o != null) return o == NONE ? null : o;
        if (!loading.add(key) || bg.isShutdown()) return null;
        final File f = n.f;
        final boolean hidden = showHidden;
        bg.execute(new Runnable() {
            @Override public void run() {
                Object r = null;
                try {
                    r = type == Ic.FOLDER ? count(f, hidden) : thumb(f, type);
                } catch (Throwable t) { }
                final Object v = r;
                ui.post(new Runnable() {
                    @Override public void run() {
                        loading.remove(key);
                        cache.put(key, v == null ? NONE : v);
                        if (v != null) for (Pane p : panes) p.notifyDataSetChanged();
                    }
                });
            }
        });
        return null;
    }

    static Object count(File dir, boolean hidden) {
        String[] k = dir.list();
        if (k == null) return null;
        int n = 0;
        for (String s : k) if (hidden || !s.startsWith(".")) n++;
        return n;
    }

    Object thumb(File f, int type) throws Exception {
        int px = dp(34);
        if (type == Ic.APK) {
            PackageManager pm = getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(f.getPath(), 0);
            if (pi == null) return null;
            pi.applicationInfo.sourceDir = pi.applicationInfo.publicSourceDir = f.getPath();
            return pi.applicationInfo.loadIcon(pm);
        }
        Bitmap b;
        if (type == Ic.VIDEO) {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(f.getPath());
                b = r.getFrameAtTime();
            } finally {
                r.release();
            }
        } else {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0) return null;
            o.inSampleSize = 1;
            while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= px) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            b = BitmapFactory.decodeFile(f.getPath(), o);
        }
        if (b == null) return null;
        int s = Math.min(b.getWidth(), b.getHeight());
        Bitmap sq = Bitmap.createBitmap(b, (b.getWidth() - s) / 2, (b.getHeight() - s) / 2, s, s);
        return new BitmapDrawable(getResources(), Bitmap.createScaledBitmap(sq, px, px, true));
    }

    // ───────────────────────── 트리 ─────────────────────────

    /** 들여쓰기 + 연결선 + 펼침(+/-) 표시 */
    final class Tree extends View {
        Node n;
        boolean open, folder;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Tree() { super(MainActivity.this); }

        void set(Node n, boolean folder, boolean open) {
            this.n = n;
            this.folder = folder;
            this.open = open;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (n == null) return;
            float step = step(), h = getHeight(), mid = h / 2;
            int d = Math.min(n.depth, MAX_DEPTH);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dp(1)));
            p.setColor(LINE);
            float x = (d - 0.5f) * step;
            if (d > 0) {
                c.drawLine(x, 0, x, n.last ? mid : h, p);
                c.drawLine(x, mid, d * step + step / 2, mid, p);
                Node a = n.parent;
                for (int i = d - 1; i > 0 && a != null; i--, a = a.parent) if (!a.last) c.drawLine((i - 0.5f) * step, 0, (i - 0.5f) * step, h, p);
            }
            float cx = (d + 0.5f) * step;
            if (folder) {
                if (open) c.drawLine(cx, mid, cx, h, p);
                float r = dp(6);
                p.setStyle(Paint.Style.FILL);
                p.setColor(BG);
                c.drawRect(cx - r, mid - r, cx + r, mid + r, p);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(DIM);
                c.drawRect(cx - r, mid - r, cx + r, mid + r, p);
                p.setColor(ACCENT);
                p.setStrokeWidth(dp(1) * 1.6f);
                float q = r * 0.55f;
                c.drawLine(cx - q, mid, cx + q, mid, p);
                if (!open) c.drawLine(cx, mid - q, cx, mid + q, p);
            }
        }
    }

    static final int MAX_DEPTH = 9;
    int step() { return dp(16); }

    /** 저장소 사용량 막대 */
    final class Usage extends View {
        float part;
        final Paint p = new Paint();
        Usage() { super(MainActivity.this); }
        @Override protected void onDraw(Canvas c) {
            p.setColor(0xFF4B565C);
            c.drawRect(0, 0, getWidth(), getHeight(), p);
            p.setColor(part > 0.9f ? 0xFFE57373 : 0xFF4FA8C7);
            c.drawRect(0, 0, getWidth() * part, getHeight(), p);
        }
    }

    final class Row {
        LinearLayout view;
        Tree tree;
        ImageView icon, check;
        TextView name, left, right;
        Usage usage;
        Node node;
    }

    class Pane extends BaseAdapter {
        Node cloudCur;
        File cur;
        final int idx;
        final LinearLayout view, headBox;
        final ImageView headIcon;
        final TextView head, headCount;
        final ListView list;
        final Set<String> expanded = new HashSet<String>();
        final Set<File> checked = new LinkedHashSet<File>();
        final Map<String, Node> cloudChecked = new LinkedHashMap<String, Node>();
        final List<Node> nodes = new ArrayList<Node>();
        final SimpleDateFormat df = new SimpleDateFormat("yy.MM.dd HH:mm", Locale.KOREA);
        final Collator col = Collator.getInstance(Locale.KOREA);

        Pane(int i, File home) {
            idx = i;
            cur = home;
            expanded.add(home.getPath());
            view = new LinearLayout(MainActivity.this);
            view.setOrientation(LinearLayout.VERTICAL);
            view.setBackgroundColor(BG);
            headBox = new LinearLayout(MainActivity.this);
            headBox.setGravity(Gravity.CENTER_VERTICAL);
            headBox.setPadding(dp(8), 0, dp(8), 0);
            headIcon = new ImageView(MainActivity.this);
            headBox.addView(headIcon, new LinearLayout.LayoutParams(dp(20), dp(20)));
            head = text(13, TXT);
            head.setSingleLine();
            head.setEllipsize(TextUtils.TruncateAt.START);
            head.setPadding(dp(8), 0, dp(6), 0);
            headBox.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
            headCount = text(12, BAR);
            headCount.setTypeface(Typeface.DEFAULT_BOLD);
            headCount.setBackgroundColor(ACCENT);
            headCount.setPadding(dp(7), dp(3), dp(7), dp(3));
            headBox.addView(headCount);
            headBox.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    activate(idx);
                    reveal(cur);
                }
            });
            view.addView(headBox, new LinearLayout.LayoutParams(-1, dp(36)));
            list = new ListView(MainActivity.this);
            list.setDivider(new ColorDrawable(DIV));
            list.setDividerHeight(1);
            list.setCacheColorHint(0);
            list.setFastScrollEnabled(true);
            list.setSelector(new ColorDrawable(0));
            list.setAdapter(this);
            view.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        }

        boolean isRoot(File f) { return localRoots().contains(f); }

        void go(File f) {
            cur = f;
            cloudCur = null;
            List<File> roots = localRoots();
            for (File x = f; x != null; x = x.getParentFile()) {
                expanded.add(x.getPath());
                if (roots.contains(x)) break;
            }
            rebuild();
        }

        /** 해당 파일이 보이도록 스크롤 */
        void reveal(File f) {
            for (int i = 0; i < nodes.size(); i++) {
                Node n = nodes.get(i);
                if (n.cloud == null && f.equals(n.f)) {
                    list.setSelectionFromTop(i, dp(60));
                    return;
                }
            }
        }

        void collapseAll() {
            expanded.clear();
            cloudCur = null;
            for (File r : localRoots()) if (cur.equals(r) || cur.getPath().startsWith(r.getPath() + "/")) {
                cur = r;
                break;
            }
            rebuild();
        }

        /** 현재 폴더의 항목을 모두 선택하거나, 이미 모두 선택돼 있으면 해제 */
        void selectAll() {
            List<Node> kids = new ArrayList<Node>();
            for (Node n : nodes) {
                if (n.root || n.parent == null) continue;
                if (cloudCur != null ? n.cloud != null && n.parent.key().equals(cloudCur.key()) : n.cloud == null && cur.equals(n.f.getParentFile())) kids.add(n);
            }
            if (kids.isEmpty()) {
                toast("선택할 항목이 없습니다. 폴더를 먼저 펼쳐 주세요");
                return;
            }
            boolean all = true;
            for (Node n : kids) all &= isChecked(n);
            for (Node n : kids) setChecked(n, !all);
            notifyDataSetChanged();
            header();
        }

        boolean isChecked(Node n) { return !n.root && (n.cloud == null ? checked.contains(n.f) : cloudChecked.containsKey(n.key())); }

        void setChecked(Node n, boolean on) {
            if (n.cloud == null) {
                if (on) checked.add(n.f); else checked.remove(n.f);
            } else if (on) cloudChecked.put(n.key(), n);
            else cloudChecked.remove(n.key());
        }

        void header() {
            boolean on = idx == active;
            String path = cloudCur != null ? cloudCur.cloud.title() + (cloudCur.item == null ? "" : " / " + cloudCur.item.name) : pretty(cur);
            head.setText(path);
            head.setTextColor(on ? 0xFFFFFFFF : DIM);
            headIcon.setImageDrawable(new Ic(cloudCur != null ? Ic.CLOUD : isRoot(cur) ? Ic.PHONE : Ic.FOLDER, 0xFF4FC3F7)); // 목록과 크기가 달라 따로 만든다
            headBox.setBackground(ripple(on ? HEAD_ON : HEAD_OFF));
            int n = checked.size() + cloudChecked.size();
            headCount.setText(String.valueOf(n));
            headCount.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
            if (on) {
                title.setText(cloudCur == null ? name(cur) : cloudCur.item == null ? cloudCur.cloud.title() : cloudCur.item.name);
                subtitle.setText((idx == 0 ? "왼쪽 창" : "오른쪽 창") + (n > 0 ? " · " + n + "개 선택" : ""));
            }
        }

        void rebuild() {
            while (!cur.isDirectory() && !isRoot(cur) && cur.getParentFile() != null) cur = cur.getParentFile();
            for (Iterator<File> it = checked.iterator(); it.hasNext(); ) if (!it.next().exists()) it.remove();
            nodes.clear();
            List<File> roots = localRoots();
            for (int i = 0; i < roots.size(); i++) {
                Node n = new Node();
                n.f = roots.get(i);
                n.root = true;
                n.label = i == 0 ? "내장 저장소" : "SD 카드 / USB (" + n.f.getName() + ")";
                nodes.add(n);
                if (expanded.contains(n.key())) walk(n, 1);
            }
            for (Cloud c : clouds) {
                Node n = new Node();
                n.cloud = c;
                n.root = true;
                n.label = c.title();
                n.note = c.signedIn() ? "연결됨 · 길게 눌러 설정" : "눌러서 연결";
                nodes.add(n);
                if (c.signedIn() && expanded.contains(n.key())) walkCloud(n, 1);
            }
            notifyDataSetChanged();
            header();
        }

        void walkCloud(Node parent, int depth) {
            List<Cloud.Item> got = cloudKids.get(parent.key());
            if (got == null) {
                String err = cloudErr.get(parent.key());
                Node n = new Node();
                n.depth = depth;
                n.cloud = parent.cloud;
                n.parent = parent;
                n.root = true;
                n.last = true;
                n.label = err == null ? "불러오는 중..." : "오류 (위쪽 새로고침을 누르세요)";
                n.note = err == null ? "" : err;
                nodes.add(n);
                loadCloud(parent.cloud, parent);
                return;
            }
            List<Cloud.Item> l = new ArrayList<Cloud.Item>(got);
            Collections.sort(l, new Comparator<Cloud.Item>() {
                @Override public int compare(Cloud.Item a, Cloud.Item b) {
                    return order(a.folder, a.name, a.modified, a.created, b.folder, b.name, b.modified, b.created);
                }
            });
            for (int i = 0; i < l.size(); i++) {
                Node n = new Node();
                n.depth = depth;
                n.cloud = parent.cloud;
                n.parent = parent;
                n.item = l.get(i);
                n.last = i == l.size() - 1;
                nodes.add(n);
                if (n.item.folder && expanded.contains(n.key())) walkCloud(n, depth + 1);
            }
        }

        int order(boolean d1, String n1, long m1, long c1, boolean d2, String n2, long m2, long c2) {
            if (d1 != d2) return d1 ? -1 : 1;
            int r = 0;
            switch (sortMode) {
                case 1: return col.compare(n2, n1);
                case 2: r = Long.compare(m2, m1); break;
                case 3: r = Long.compare(m1, m2); break;
                case 4: r = Long.compare(c2, c1); break;
                case 5: r = Long.compare(c1, c2); break;
            }
            return r == 0 ? col.compare(n1, n2) : r;
        }

        void walk(Node parent, int depth) {
            File[] all = parent.f.listFiles();
            if (all == null) return;
            List<File> kids = new ArrayList<File>();
            final Map<File, long[]> t = new HashMap<File, long[]>();
            for (File f : all) {
                if (!showHidden && f.getName().startsWith(".")) continue;
                kids.add(f);
                t.put(f, new long[]{f.lastModified(), sortMode >= 4 ? created(f) : 0, f.isDirectory() ? 1 : 0});
            }
            Collections.sort(kids, new Comparator<File>() {
                @Override public int compare(File a, File b) {
                    long[] x = t.get(a), y = t.get(b);
                    return order(x[2] == 1, a.getName(), x[0], x[1], y[2] == 1, b.getName(), y[0], y[1]);
                }
            });
            for (int i = 0; i < kids.size(); i++) {
                Node n = new Node();
                n.f = kids.get(i);
                n.depth = depth;
                n.parent = parent;
                n.last = i == kids.size() - 1;
                nodes.add(n);
                if (t.get(n.f)[2] == 1 && expanded.contains(n.key())) walk(n, depth + 1);
            }
        }

        @Override public int getCount() { return nodes.size(); }
        @Override public Object getItem(int i) { return nodes.get(i); }
        @Override public long getItemId(int i) { return i; }

        Row create() {
            final Row r = new Row();
            r.view = new LinearLayout(MainActivity.this);
            r.view.setGravity(Gravity.CENTER_VERTICAL);
            r.view.setMinimumHeight(dp(50));
            r.tree = new Tree();
            r.view.addView(r.tree, new LinearLayout.LayoutParams(0, -1));
            r.icon = new ImageView(MainActivity.this);
            r.view.addView(r.icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
            LinearLayout mid = new LinearLayout(MainActivity.this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(dp(9), dp(6), dp(4), dp(6));
            r.name = text(15, TXT);
            r.name.setMaxLines(2);
            r.name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            mid.addView(r.name);
            r.usage = new Usage();
            LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-1, dp(5));
            ul.topMargin = dp(5);
            mid.addView(r.usage, ul);
            LinearLayout sub = new LinearLayout(MainActivity.this);
            r.left = text(11, DIM);
            r.left.setMaxLines(2);
            r.right = text(11, DIM);
            r.right.setSingleLine();
            sub.addView(r.left, new LinearLayout.LayoutParams(0, -2, 1f));
            sub.addView(r.right);
            sub.setPadding(0, dp(4), 0, 0);
            mid.addView(sub);
            r.view.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            r.check = new ImageView(MainActivity.this);
            r.check.setPadding(dp(10), dp(14), dp(10), dp(14));
            r.view.addView(r.check, new LinearLayout.LayoutParams(dp(42), dp(50)));
            r.check.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    setChecked(r.node, !isChecked(r.node));
                    activate(idx);
                    notifyDataSetChanged();
                }
            });
            r.view.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { click(r.node); }
            });
            r.view.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { return longClick(r.node); }
            });
            r.view.setTag(r);
            return r;
        }

        @Override public View getView(int i, View old, ViewGroup g) {
            Row r = old == null ? create() : (Row) old.getTag();
            Node n = nodes.get(i);
            r.node = n;
            boolean placeholder = n.root && n.depth > 0, folder = !placeholder && n.folder();
            boolean open = folder && expanded.contains(n.key()), on = isChecked(n);
            boolean current = cloudCur != null ? n.cloud != null && !placeholder && n.key().equals(cloudCur.key()) : n.cloud == null && n.f.equals(cur);

            r.view.setBackground(ripple(on ? CHECK_BG : current ? CUR_BG : n.root && n.depth == 0 ? ROOT_BG : BG));
            r.tree.getLayoutParams().width = (Math.min(n.depth, MAX_DEPTH) + 1) * step() + dp(3);
            r.tree.requestLayout();
            r.tree.set(n, folder, open);

            String left = n.note, right = "";
            Drawable d;
            r.usage.setVisibility(View.GONE);
            if (n.root) {
                r.name.setText(n.label);
                int type = placeholder ? (n.note.length() > 0 ? Ic.WARN : Ic.REFRESH) : n.cloud != null ? Ic.CLOUD : i == 0 ? Ic.PHONE : Ic.SD;
                d = icon(type);
                if (n.cloud == null) {
                    try {
                        StatFs s = new StatFs(n.f.getPath());
                        long total = s.getTotalBytes(), free = s.getAvailableBytes();
                        if (total > 0) {
                            left = "여유 " + gb(free);
                            right = "전체 " + gb(total);
                            r.usage.part = (total - free) / (float) total;
                            r.usage.invalidate();
                            r.usage.setVisibility(View.VISIBLE);
                        }
                    } catch (RuntimeException e) { }
                }
            } else {
                String nm = n.cloud == null ? n.f.getName() : n.item.name;
                r.name.setText(nm);
                long mod = n.cloud == null ? n.f.lastModified() : n.item.modified;
                boolean byCreated = sortMode >= 4;
                long when = !byCreated ? mod : n.cloud == null ? created(n.f) : n.item.created;
                left = when > 0 ? (byCreated ? "생성 " : "") + df.format(new Date(when)) : "";
                int type = folder ? (open ? Ic.FOLDER_OPEN : Ic.FOLDER) : iconType(nm);
                d = icon(type);
                if (folder) {
                    if (n.cloud == null) {
                        Object c = lazy(n, Ic.FOLDER);
                        if (c != null) right = c + "개";
                    }
                } else {
                    long len = n.cloud == null ? n.f.length() : n.item.size;
                    if (n.cloud == null || len > 0) right = size(len);
                    if (n.cloud == null && (type == Ic.IMAGE || type == Ic.VIDEO || type == Ic.APK)) {
                        Object t = lazy(n, type);
                        if (t instanceof Drawable) d = (Drawable) t;
                    }
                }
            }
            r.view.setPadding(0, 0, n.root ? dp(14) : 0, 0);
            r.name.setTypeface(n.root && !placeholder ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            r.icon.setImageDrawable(d);
            r.left.setText(left);
            r.right.setText(right);
            ((View) r.left.getParent()).setVisibility(left.length() + right.length() == 0 ? View.GONE : View.VISIBLE);
            r.check.setVisibility(n.root ? View.GONE : View.VISIBLE);
            r.check.setImageDrawable(on ? checkOn : checkOff);
            r.check.setContentDescription((on ? "선택 해제 " : "선택 ") + r.name.getText());
            return r.view;
        }

        void click(Node n) {
            activate(idx);
            if (n.root && n.depth > 0) return;
            if (n.cloud != null) {
                if (!n.cloud.signedIn()) {
                    openCloudScreen(n.cloud);
                } else if (n.folder()) {
                    cloudCur = n;
                    if (!expanded.remove(n.key())) expanded.add(n.key());
                    rebuild();
                } else fetchCloud(n, false);
                return;
            }
            cloudCur = null;
            if (n.f.isDirectory()) {
                if (expanded.remove(n.key())) cur = n.root ? n.f : n.f.getParentFile();
                else {
                    expanded.add(n.key());
                    cur = n.f;
                }
                rebuild();
                return;
            }
            cur = n.f.getParentFile();
            rebuild();
            MainActivity.this.open(n.f);
        }

        boolean longClick(final Node n) {
            activate(idx);
            if (n.root) {
                if (n.depth > 0) return true;
                if (n.cloud != null) cloudMenu(n.cloud);
                else info(Collections.singletonList(n.f), new ArrayList<Node>());
                return true;
            }
            // 선택된 항목 위에서 누르면 선택 전체, 아니면 그 항목 하나가 대상
            final boolean many = isChecked(n) && checked.size() + cloudChecked.size() > 1;
            final List<File> files = new ArrayList<File>();
            final List<Node> cl = new ArrayList<Node>();
            if (many) {
                files.addAll(prune(checked));
                cl.addAll(pruneCloud(cloudChecked));
            } else if (n.cloud == null) files.add(n.f);
            else cl.add(n);

            List<String> names = new ArrayList<String>();
            List<Integer> icons = new ArrayList<Integer>();
            final List<Integer> acts = new ArrayList<Integer>();
            if (!many && !n.folder()) add(names, icons, acts, "연결 프로그램으로 열기", Ic.OPEN, A_OPEN);
            add(names, icons, acts, "반대편 창으로 복사", Ic.COPY, A_COPY);
            if (n.cloud == null) {
                add(names, icons, acts, "반대편 창으로 이동", Ic.MOVE, A_MOVE);
                add(names, icons, acts, "삭제", Ic.DELETE, A_DELETE);
                if (!many) add(names, icons, acts, "이름 변경", Ic.RENAME, A_RENAME);
                add(names, icons, acts, "ZIP으로 압축", Ic.PACK, A_ZIP);
                if (many || !n.folder()) add(names, icons, acts, "공유", Ic.SHARE, A_SHARE);
            }
            if (!many || cl.isEmpty()) add(names, icons, acts, "정보", Ic.INFO, A_INFO);
            int[] ic = new int[icons.size()];
            for (int i = 0; i < ic.length; i++) ic[i] = icons.get(i);
            menu(many ? (checked.size() + cloudChecked.size()) + "개 선택됨" : n.cloud == null ? n.f.getName() : n.item.name, names.toArray(new String[0]), ic, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int i) {
                    int a = acts.get(i);
                    if (a != A_OPEN) action(a, files, cl);
                    else if (n.cloud == null) Opener.choose(MainActivity.this, n.f, zipAction(n.f));
                    else fetchCloud(n, true);
                }
            });
            return true;
        }

        private void add(List<String> n, List<Integer> ic, List<Integer> ac, String s, int icon, int act) {
            n.add(s);
            ic.add(icon);
            ac.add(act);
        }
    }

    final Drawable checkOn = new Ic(Ic.CHECK_ON, ACCENT), checkOff = new Ic(Ic.CHECK_OFF, 0xFF6C7B83);
}
