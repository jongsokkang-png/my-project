package app.twinfile;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class FileOps {
    private FileOps() {
    }

    public static File unique(File file, String str) {
        File file2 = new File(file, str);
        if (file2.exists()) {
            int lastIndexOf = str.lastIndexOf(46);
            String substring = lastIndexOf > 0 ? str.substring(0, lastIndexOf) : str;
            String substring2 = lastIndexOf > 0 ? str.substring(lastIndexOf) : "";
            int i = 1;
            while (true) {
                File file3 = new File(file, substring + " (" + i + ")" + substring2);
                if (!file3.exists()) {
                    return file3;
                }
                i++;
            }
        } else {
            return file2;
        }
    }

    static boolean isLink(File file) throws IOException {
        File parentFile = file.getAbsoluteFile().getParentFile();
        if (parentFile != null) {
            file = new File(parentFile.getCanonicalFile(), file.getName());
        }
        return !file.getCanonicalFile().equals(file.getAbsoluteFile());
    }

    public static boolean inside(File file, File file2) throws IOException {
        String canonicalPath = file.getCanonicalPath();
        String canonicalPath2 = file2.getCanonicalPath();
        return canonicalPath.equals(canonicalPath2) || canonicalPath.startsWith(new StringBuilder().append(canonicalPath2).append(File.separator).toString());
    }

    public static void stream(InputStream inputStream, OutputStream outputStream) throws IOException {
        byte[] bArr = new byte[131072];
        while (true) {
            int read = inputStream.read(bArr);
            if (read <= 0) {
                return;
            } else {
                outputStream.write(bArr, 0, read);
            }
        }
    }

    public static File copy(File file, File file2) throws IOException {
        if (file.isDirectory() && inside(file2, file)) {
            throw new IOException("폴더를 자기 자신 안으로 복사할 수 없습니다: " + file.getName());
        }
        File unique = unique(file2, file.getName());
        try {
            copyTo(file, unique);
            return unique;
        } catch (IOException e) {
            delete(unique);
            throw e;
        }
    }

    private static void copyTo(File file, File file2) throws IOException {
        if (isLink(file)) {
            throw new IOException("링크는 복사하지 않습니다: " + file.getName());
        }
        if (file.isDirectory()) {
            if (!file2.mkdir()) {
                throw new IOException("폴더 생성 실패: " + file2);
            }
            File[] listFiles = file.listFiles();
            if (listFiles == null) {
                throw new IOException("폴더를 읽을 수 없음: " + file);
            }
            for (File file3 : listFiles) {
                copyTo(file3, new File(file2, file3.getName()));
            }
        } else {
            FileInputStream fileInputStream = new FileInputStream(file);
            try {
                FileOutputStream fileOutputStream = new FileOutputStream(file2);
                try {
                    stream(fileInputStream, fileOutputStream);
                    fileInputStream.close();
                    if (file2.length() != file.length()) {
                        throw new IOException("복사 크기 불일치: " + file.getName());
                    }
                } finally {
                    fileOutputStream.close();
                }
            } catch (Throwable th) {
                fileInputStream.close();
                throw th;
            }
        }
        file2.setLastModified(file.lastModified());
    }

    public static File move(File file, File file2) throws IOException {
        if (!file.getAbsoluteFile().getParentFile().getCanonicalFile().equals(file2.getCanonicalFile())) {
            if (file.isDirectory() && inside(file2, file)) {
                throw new IOException("폴더를 자기 자신 안으로 이동할 수 없습니다: " + file.getName());
            }
            File unique = unique(file2, file.getName());
            if (file.renameTo(unique)) {
                return unique;
            }
            File copy = copy(file, file2);
            delete(file);
            return copy;
        }
        return file;
    }

    public static void delete(File file) throws IOException {
        if (!isLink(file) && file.isDirectory()) {
            File[] listFiles = file.listFiles();
            if (listFiles == null) {
                throw new IOException("폴더를 읽을 수 없음: " + file);
            }
            for (File file2 : listFiles) {
                delete(file2);
            }
        }
        if (!file.delete() && file.exists()) {
            throw new IOException("삭제 실패: " + file);
        }
    }

    public static File rename(File file, String str) throws IOException {
        checkName(str);
        File file2 = new File(file.getParentFile(), str);
        if (file2.exists()) {
            throw new IOException("같은 이름이 이미 있습니다");
        }
        if (file.renameTo(file2)) {
            return file2;
        }
        throw new IOException("이름 변경 실패");
    }

    public static File mkdir(File file, String str) throws IOException {
        checkName(str);
        File file2 = new File(file, str);
        if (file2.exists()) {
            throw new IOException("같은 이름이 이미 있습니다");
        }
        if (file2.mkdir()) {
            return file2;
        }
        throw new IOException("폴더 생성 실패");
    }

    static void checkName(String str) throws IOException {
        if (str.length() == 0 || str.equals(".") || str.equals("..") || str.indexOf(47) >= 0 || str.indexOf(92) >= 0) {
            throw new IOException("사용할 수 없는 이름입니다");
        }
    }

    public static File zip(List<File> list, File file, String str) throws IOException {
        checkName(str);
        File unique = unique(file, str);
        for (File file2 : list) {
            if (file2.isDirectory() && inside(file, file2)) {
                throw new IOException("압축 파일을 압축 대상 폴더 안에 만들 수 없습니다");
            }
        }
        ZipOutputStream zipOutputStream = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(unique)));
        try {
            for (File file3 : list) {
                add(zipOutputStream, file3, file3.getName());
            }
            zipOutputStream.close();
            return unique;
        } catch (Throwable th) {
            try {
                zipOutputStream.close();
            } catch (IOException e) {
            }
            unique.delete();
            throw th;
        }
    }

    private static void add(ZipOutputStream zipOutputStream, File file, String str) throws IOException {
        if (!isLink(file)) {
            if (file.isDirectory()) {
                zipOutputStream.putNextEntry(new ZipEntry(str + "/"));
                zipOutputStream.closeEntry();
                File[] listFiles = file.listFiles();
                if (listFiles == null) {
                    throw new IOException("폴더를 읽을 수 없음: " + file);
                }
                for (File file2 : listFiles) {
                    add(zipOutputStream, file2, str + "/" + file2.getName());
                }
                return;
            }
            zipOutputStream.putNextEntry(new ZipEntry(str));
            FileInputStream fileInputStream = new FileInputStream(file);
            try {
                stream(fileInputStream, zipOutputStream);
                fileInputStream.close();
                zipOutputStream.closeEntry();
            } catch (Throwable th) {
                fileInputStream.close();
                throw th;
            }
        }
    }

    public static File unzip(File file, File file2) throws IOException {
        try {
            return unzip(file, file2, Charset.forName("UTF-8"));
        } catch (BadNames e) {
            return unzip(file, file2, Charset.forName("MS949"));
        }
    }

    static class BadNames extends IOException {
        BadNames() {
        }
    }

    private static File unzip(File file, File file2, Charset charset) throws IOException {
        String name = file.getName();
        int lastIndexOf = name.lastIndexOf(46);
        boolean equals = charset.name().equals("UTF-8");
        try {
            ZipFile open = open(file, charset);
            File file3 = null;
            try {
                ArrayList<ZipEntry> list = new ArrayList<ZipEntry>(Collections.list(open.entries()));
                if (equals) {
                    Iterator it = list.iterator();
                    while (it.hasNext()) {
                        if (((ZipEntry) it.next()).getName().indexOf(65533) >= 0) {
                            throw new BadNames();
                        }
                    }
                }
                file3 = unique(file2, lastIndexOf > 0 ? name.substring(0, lastIndexOf) : name + "_unzip");
                if (!file3.mkdir()) {
                    throw new IOException("폴더 생성 실패: " + file3);
                }
                for (ZipEntry zipEntry : list) {
                    File file4 = new File(file3, zipEntry.getName());
                    if (!inside(file4, file3)) {
                        throw new IOException("위험한 경로가 포함된 압축 파일: " + zipEntry.getName());
                    }
                    if (zipEntry.isDirectory()) {
                        file4.mkdirs();
                    } else {
                        file4.getParentFile().mkdirs();
                        try (InputStream in = open.getInputStream(zipEntry); OutputStream out = new FileOutputStream(file4)) {
                            stream(in, out);
                        }
                    }
                }
                open.close();
                return file3;
            } catch (Throwable th) {
                open.close();
                if (file3 != null) {
                    delete(file3);
                }
                throw th;
            }
        } catch (IllegalArgumentException e) {
            if (equals) {
                throw new BadNames();
            }
            throw e;
        } catch (ZipException e2) {
            if (equals && String.valueOf(e2.getMessage()).contains("bad entry name")) {
                throw new BadNames();
            }
            throw e2;
        }
    }

    private static ZipFile open(File file, Charset charset) throws IOException {
        if (charset.name().equals("UTF-8")) {
            return new ZipFile(file);
        }
        try {
            return (ZipFile) ZipFile.class.getConstructor(File.class, Charset.class).newInstance(file, charset);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof IOException) {
                throw ((IOException) e.getCause());
            }
            throw new IOException(e.getCause());
        } catch (Exception e2) {
            throw new IOException(e2);
        }
    }

    public static void search(File file, String str, List<File> list, int i) {
        File[] listFiles = file.listFiles();
        if (listFiles != null) {
            for (File file2 : listFiles) {
                if (list.size() < i) {
                    if (file2.getName().toLowerCase().contains(str.toLowerCase())) {
                        list.add(file2);
                    }
                    try {
                        if (file2.isDirectory() && !isLink(file2)) {
                            search(file2, str, list, i);
                        }
                    } catch (IOException e) {
                    }
                } else {
                    return;
                }
            }
        }
    }
}
