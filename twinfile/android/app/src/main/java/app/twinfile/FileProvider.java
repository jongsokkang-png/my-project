package app.twinfile;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class FileProvider extends ContentProvider {
    private static final Map<String, File> shared = new ConcurrentHashMap();

    static Uri share(File file) {
        String uuid = UUID.randomUUID().toString();
        shared.put(uuid, file);
        return new Uri.Builder().scheme("content").authority("app.twinfile.xp.files").appendPath(uuid).appendPath(file.getName()).build();
    }

    private File file(Uri uri) throws FileNotFoundException {
        File file = uri.getPathSegments().isEmpty() ? null : shared.get(uri.getPathSegments().get(0));
        if (file == null) {
            throw new FileNotFoundException(uri.toString());
        }
        return file;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String str) throws FileNotFoundException {
        if ("r".equals(str)) {
            return ParcelFileDescriptor.open(file(uri), 268435456);
        }
        throw new SecurityException("read only");
    }

    @Override
    public Cursor query(Uri uri, String[] strArr, String str, String[] strArr2, String str2) {
        try {
            File file = file(uri);
            MatrixCursor matrixCursor = new MatrixCursor(new String[]{"_display_name", "_size"});
            matrixCursor.addRow(new Object[]{file.getName(), Long.valueOf(file.length())});
            return matrixCursor;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public String getType(Uri uri) {
        try {
            return MainActivity.mime(file(uri));
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues contentValues) {
        return null;
    }

    @Override
    public int delete(Uri uri, String str, String[] strArr) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues contentValues, String str, String[] strArr) {
        return 0;
    }
}
