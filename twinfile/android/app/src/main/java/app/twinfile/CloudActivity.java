package app.twinfile;

import android.R;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import app.twinfile.Cloud;
import java.io.File;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class CloudActivity extends Activity {
    ArrayAdapter<String> adapter;
    Cloud cloud;
    File dest;
    TextView head;
    ServerSocket server;
    String status;
    final List<String> ids = new ArrayList();
    final List<String> names = new ArrayList();
    List<Cloud.Item> items = new ArrayList();
    int generation = 0;
    final Handler ui = new Handler();

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        Keys.apply();
        boolean booleanExtra = getIntent().getBooleanExtra("google", true);
        this.dest = new File(getIntent().getStringExtra("dest"));
        final SharedPreferences sharedPreferences = getSharedPreferences("cloud", 0);
        this.cloud = new Cloud(booleanExtra, new Cloud.Store() {
            @Override
            public String get(String str) {
                return sharedPreferences.getString(str, null);
            }

            @Override
            public void put(String str, String str2) {
                sharedPreferences.edit().putString(str, str2).commit();
            }
        });
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(1);
        linearLayout.setBackgroundColor(-1);
        linearLayout.setFitsSystemWindows(true);
        this.head = new TextView(this);
        this.head.setPadding(32, 28, 32, 28);
        this.head.setBackgroundColor(-3343375);
        this.head.setTextColor(-15788246);
        linearLayout.addView(this.head, new LinearLayout.LayoutParams(-1, -2));
        ListView listView = new ListView(this);
        this.adapter = new ArrayAdapter<>(this, R.layout.simple_list_item_1);
        listView.setAdapter((ListAdapter) this.adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> adapterView, View view, int i, long j) {
                Cloud.Item item = CloudActivity.this.items.get(i);
                if (!item.folder) {
                    CloudActivity.this.fetch(item, 0);
                    return;
                }
                CloudActivity.this.ids.add(item.id);
                CloudActivity.this.names.add(item.name);
                CloudActivity.this.load();
            }
        });
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> adapterView, View view, int i, long j) {
                final Cloud.Item item = CloudActivity.this.items.get(i);
                if (item.folder) {
                    return false;
                }
                new AlertDialog.Builder(CloudActivity.this).setTitle(item.name).setItems(new String[]{"연결 프로그램 선택", "폰에 저장 (" + CloudActivity.this.dest.getName() + ")"}, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialogInterface, int i2) {
                        CloudActivity.this.fetch(item, i2 + 1);
                    }
                }).show();
                return true;
            }
        });
        linearLayout.addView(listView, new LinearLayout.LayoutParams(-1, 0, 1.0f));
        LinearLayout linearLayout2 = new LinearLayout(this);
        String[] strArr = {"로그인", "키 설정", "새로고침", "로그아웃"};
        for (int n = 0; n < 4; n++) {
            final int i = n;
            Button button = new Button(this);
            button.setText(strArr[i]);
            button.setTextSize(12.0f);
            button.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (i != 0) {
                        if (i != 1) {
                            if (i != 2) {
                                CloudActivity.this.cloud.signOut();
                                CloudActivity.this.ids.clear();
                                CloudActivity.this.names.clear();
                                CloudActivity.this.load();
                                return;
                            }
                            CloudActivity.this.load();
                            return;
                        }
                        CloudActivity.this.keys();
                        return;
                    }
                    CloudActivity.this.login();
                }
            });
            if (i != 1) {
                linearLayout2.addView(button, new LinearLayout.LayoutParams(0, -2, 1.0f));
            }
        }
        linearLayout.addView(linearLayout2);
        setContentView(linearLayout);
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (this.cloud.signedIn()) {
            toMain();
        }
    }

    void toMain() {
        MainActivity.pendingExpand = this.cloud.p + "#root";
        finish();
    }

    void toast(String str) {
        Toast.makeText(this, str, 1).show();
    }

    void load() {
        String str2;
        final int i = this.generation + 1;
        this.generation = i;
        this.items = new ArrayList();
        this.adapter.clear();
        String title = this.cloud.title();
        for (String n : this.names) title += " / " + n;
        final String str = title;
        if (!this.cloud.signedIn()) {
            TextView textView = this.head;
            StringBuilder append = new StringBuilder().append(str).append("\n");
            if (this.status != null) {
                str2 = this.status;
            } else {
                str2 = this.cloud.val("id").length() == 0 ? "처음 한 번: '키 설정'에 클라이언트 ID를 넣은 뒤 '로그인'" : "'로그인'을 눌러주세요";
            }
            textView.setText(append.append(str2).toString());
            return;
        }
        this.head.setText(str + "\n불러오는 중...");
        final String str3 = this.ids.isEmpty() ? null : this.ids.get(this.ids.size() - 1);
        new Thread() {
            @Override
            public void run() {
                List<Cloud.Item> got = null;
                String err = null;
                try {
                    synchronized (cloud) {
                        got = cloud.list(str3);
                    }
                } catch (Exception e) {
                    err = String.valueOf(e.getMessage());
                }
                final List<Cloud.Item> list = got;
                final String error = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (i != generation) return;
                        if (error != null) {
                            head.setText(str + "\n오류: " + error);
                            return;
                        }
                        items = list;
                        head.setText(str + "   (" + list.size() + "개)");
                        for (Cloud.Item item : list) adapter.add((item.folder ? "📁 " : "📄 ") + item.name);
                    }
                });
            }
        }.start();
    }

    void fetch(final Cloud.Item item, final int i) {
        final ProgressDialog show = ProgressDialog.show(this, null, "내려받는 중...", true, false);
        final File file = i == 2 ? this.dest : new File(getExternalCacheDir(), "cloud");
        new Thread() {
            @Override
            public void run() {
                File got = null;
                String err = null;
                try {
                    synchronized (cloud) {
                        got = cloud.download(item, file);
                    }
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                }
                final File out = got;
                final String error = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            show.dismiss();
                        } catch (Exception e) {
                        }
                        if (isFinishing() || isDestroyed()) return;
                        if (error != null) toast("오류: " + error);
                        else if (i == 2) toast("저장 완료: " + out.getPath());
                        else if (i == 1) Opener.choose(CloudActivity.this, out, null);
                        else Opener.open(CloudActivity.this, out, null);
                    }
                });
            }
        }.start();
    }

    void login() {
        if (this.cloud.val("id").length() != 0) {
            closeServer();
            try {
                this.server = new ServerSocket(0, 5, InetAddress.getByAddress(new byte[]{Byte.MAX_VALUE, 0, 0, 1}));
                final ServerSocket serverSocket = this.server;
                String authUrl = this.cloud.authUrl(serverSocket.getLocalPort());
                new Thread() {
                    @Override
                    public void run() {
                        String err = null;
                        try {
                            CloudActivity.this.cloud.awaitLogin(serverSocket);
                        } catch (Exception e) {
                            err = String.valueOf(e.getMessage());
                        }
                        final String str = err;
                        CloudActivity.this.ui.post(new Runnable() {
                            @Override
                            public void run() {
                                if (serverSocket == CloudActivity.this.server && !CloudActivity.this.isDestroyed()) {
                                    CloudActivity.this.closeServer();
                                    CloudActivity.this.status = str == null ? null : "로그인 실패 (이 화면을 캡처해 주세요)\n" + str;
                                    if (str != null) {
                                        CloudActivity.this.load();
                                    } else {
                                        CloudActivity.this.toast("로그인 완료");
                                        CloudActivity.this.toMain();
                                    }
                                }
                            }
                        });
                    }
                }.start();
                this.status = "로그인 진행 중... 브라우저에서 허용한 뒤 이 화면에서 기다려 주세요";
                load();
                startActivity(new Intent("android.intent.action.VIEW", Uri.parse(authUrl)));
                return;
            } catch (Exception e) {
                this.status = "로그인 시작 실패: " + e;
                load();
                return;
            }
        }
        keys();
    }

    void closeServer() {
        if (this.server != null) {
            try {
                this.server.close();
            } catch (Exception e) {
            }
        }
        this.server = null;
    }

    @Override
    protected void onDestroy() {
        closeServer();
        super.onDestroy();
    }

    void keys() {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setOrientation(1);
        linearLayout.setPadding(40, 10, 40, 0);
        final EditText editText = new EditText(this);
        editText.setHint("클라이언트 ID");
        editText.setSingleLine();
        editText.setText(this.cloud.val("id"));
        linearLayout.addView(editText);
        final EditText editText2 = new EditText(this);
        if (this.cloud.google) {
            editText2.setHint("클라이언트 보안 비밀번호");
            editText2.setSingleLine();
            editText2.setInputType(129);
            editText2.setText(this.cloud.val("secret"));
            linearLayout.addView(editText2);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        if (this.cloud.google) {
            builder.setNeutralButton("JSON 파일 불러오기", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialogInterface, int i) {
                    Intent intent = new Intent("android.intent.action.OPEN_DOCUMENT");
                    intent.addCategory("android.intent.category.OPENABLE");
                    intent.setType("*/*");
                    try {
                        CloudActivity.this.startActivityForResult(intent, 1);
                    } catch (Exception e) {
                        CloudActivity.this.toast("파일 선택창을 열 수 없습니다");
                    }
                }
            });
        }
        builder.setTitle(this.cloud.title() + " 키 설정").setView(linearLayout).setPositiveButton("저장", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialogInterface, int i) {
                CloudActivity.this.cloud.st.put(CloudActivity.this.cloud.p + "id", editText.getText().toString().trim());
                if (CloudActivity.this.cloud.google) {
                    CloudActivity.this.cloud.st.put(CloudActivity.this.cloud.p + "secret", editText2.getText().toString().trim());
                }
                CloudActivity.this.load();
            }
        }).setNegativeButton("취소", (DialogInterface.OnClickListener) null).show();
    }

    @Override
    protected void onActivityResult(int i, int i2, Intent intent) {
        if (i == 1 && i2 == -1 && intent != null && intent.getData() != null) {
            try {
                this.cloud.importKeyJson(Cloud.text(getContentResolver().openInputStream(intent.getData())));
                toast("키를 불러왔습니다. 로그인을 진행합니다");
                load();
                login();
            } catch (Exception e) {
                toast("오류: " + e.getMessage());
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (!this.ids.isEmpty()) {
            this.ids.remove(this.ids.size() - 1);
            this.names.remove(this.names.size() - 1);
            load();
            return;
        }
        super.onBackPressed();
    }
}
