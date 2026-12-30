package app.twinfile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;

final class Opener {
    static final String INTERNAL = "internal";

    Opener() {
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("apps", 0);
    }

    static String kind(File file) {
        String ext = MainActivity.ext(file);
        String mime = MainActivity.mime(file);
        if (ext.equals("zip")) {
            return "zip";
        }
        if (mime.startsWith("image/") && !ext.equals("svg")) {
            return "image";
        }
        if (mime.startsWith("audio/") || mime.startsWith("video/")) {
            return "media";
        }
        if (mime.startsWith("text/") || Arrays.asList("txt", "md", "log", "json", "xml", "csv", "ini", "java", "py", "js", "yml", "yaml").contains(ext)) {
            return "text";
        }
        return null;
    }

    static Intent view(File file) {
        String mime = MainActivity.mime(file);
        Intent intent = new Intent("android.intent.action.VIEW");
        Uri share = FileProvider.share(file);
        if (mime.equals("application/octet-stream")) {
            mime = "*/*";
        }
        intent.setDataAndType(share, mime);
        intent.addFlags(1);
        return intent;
    }

    static void open(Activity activity, File file, Runnable runnable) {
        String string = prefs(activity).getString(MainActivity.ext(file), null);
        if (string != null && !string.equals(INTERNAL)) {
            try {
                activity.startActivity(view(file).setComponent(ComponentName.unflattenFromString(string)));
                return;
            } catch (Exception e) {
                prefs(activity).edit().remove(MainActivity.ext(file)).apply();
            }
        }
        internal(activity, file, runnable);
    }

    static void internal(Activity activity, File file, Runnable runnable) {
        String kind = kind(file);
        try {
            if ("zip".equals(kind) && runnable != null) {
                runnable.run();
            } else if (kind == null || kind.equals("zip")) {
                activity.startActivity(view(file));
            } else {
                activity.startActivity(new Intent(activity, (Class<?>) ViewerActivity.class).putExtra("path", file.getPath()).putExtra("kind", kind));
            }
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, "이 파일을 열 수 있는 앱이 없습니다", 1).show();
        }
    }

    static void choose(final Activity activity, final File file, final Runnable runnable) {
        final String ext = MainActivity.ext(file);
        PackageManager packageManager = activity.getPackageManager();
        final ArrayList arrayList = new ArrayList();
        ArrayList arrayList2 = new ArrayList();
        String kind = kind(file);
        if (kind != null && (!kind.equals("zip") || runnable != null)) {
            arrayList.add(INTERNAL);
            arrayList2.add(kind.equals("zip") ? "TwinFile 압축 풀기" : "TwinFile 뷰어");
        }
        for (ResolveInfo resolveInfo : packageManager.queryIntentActivities(view(file), 0)) {
            if (!resolveInfo.activityInfo.packageName.equals(activity.getPackageName()) && resolveInfo.activityInfo.exported) {
                arrayList.add(new ComponentName(resolveInfo.activityInfo.packageName, resolveInfo.activityInfo.name).flattenToString());
                arrayList2.add(resolveInfo.loadLabel(packageManager).toString());
            }
        }
        if (!arrayList.isEmpty()) {
            final int[] iArr = {Math.max(0, arrayList.indexOf(prefs(activity).getString(ext, null)))};
            DialogInterface.OnClickListener onClickListener = new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialogInterface, int i) {
                    String str = (String) arrayList.get(iArr[0]);
                    if (i == -3) {
                        Opener.prefs(activity).edit().remove(ext).apply();
                        Toast.makeText(activity, "기본 앱 설정을 해제했습니다", 0).show();
                        return;
                    }
                    if (i == -1) {
                        Opener.prefs(activity).edit().putString(ext, str).apply();
                    }
                    try {
                        if (str.equals(Opener.INTERNAL)) {
                            Opener.internal(activity, file, runnable);
                        } else {
                            activity.startActivity(Opener.view(file).setComponent(ComponentName.unflattenFromString(str)));
                        }
                    } catch (Exception e) {
                        Toast.makeText(activity, "열기 실패: " + e, 1).show();
                    }
                }
            };
            AlertDialog.Builder negativeButton = new AlertDialog.Builder(activity).setTitle("연결 프로그램" + (ext.length() > 0 ? " (." + ext + ")" : "")).setSingleChoiceItems((CharSequence[]) arrayList2.toArray(new String[0]), iArr[0], new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialogInterface, int i) {
                    iArr[0] = i;
                }
            }).setNegativeButton("한 번만", onClickListener);
            if (ext.length() > 0) {
                negativeButton.setPositiveButton("항상", onClickListener);
            }
            if (prefs(activity).contains(ext)) {
                negativeButton.setNeutralButton("기본 해제", onClickListener);
            }
            negativeButton.show();
            return;
        }
        Toast.makeText(activity, "이 파일을 열 수 있는 앱이 없습니다", 1).show();
    }
}
