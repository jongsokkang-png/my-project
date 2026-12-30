package app.twinfile;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

public final class Cloud {
    public static String builtInId;
    public static String builtInMsId;
    public static String builtInSecret;
    String access;
    public String api;
    public String authBase;
    long expires;
    public final boolean google;
    final String p;
    String redirect;
    final Store st;
    String state;
    public String tokenUrl;
    String verifier;
    public String upload = "https://www.googleapis.com/upload/drive/v3";
    long retryMillis = 120000;
    long retryGap = 2000;

    public static final class Item {
        public long created;
        public boolean folder;
        public String id;
        public String mime;
        public long modified;
        public String name;
        public long size;
    }

    public interface Store {
        String get(String str);

        void put(String str, String str2);
    }

    public Cloud(boolean z, Store store) {
        this.google = z;
        this.st = store;
        this.p = z ? "g." : "m.";
        if (z) {
            this.authBase = "https://accounts.google.com/o/oauth2/v2/auth";
            this.tokenUrl = "https://oauth2.googleapis.com/token";
            this.api = "https://www.googleapis.com/drive/v3";
        } else {
            this.authBase = "https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize";
            this.tokenUrl = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
            this.api = "https://graph.microsoft.com/v1.0";
        }
    }

    public void importKeyJson(String str) throws IOException {
        Object obj;
        Object obj2 = null;
        try {
            Map map = (Map) ((Map) Json.parse(str.replace("\ufeff", ""))).get("installed");
            Object obj3 = map.get("client_id");
            try {
                obj2 = map.get("client_secret");
                obj = obj3;
            } catch (RuntimeException e) {
                obj = obj3;
            }
        } catch (RuntimeException e2) {
            obj = null;
        }
        if (!(obj instanceof String) || !(obj2 instanceof String)) {
            throw new IOException("'데스크톱 앱' 유형의 Google 키 JSON 파일이 아닙니다");
        }
        if (!obj.equals(val("id"))) {
            signOut();
        }
        this.st.put(this.p + "id", (String) obj);
        this.st.put(this.p + "secret", (String) obj2);
    }

    public String title() {
        return this.google ? "Google Drive" : "OneDrive";
    }

    String val(String str) {
        if (this.google && builtInId != null) {
            if (str.equals("id")) {
                return builtInId;
            }
            if (str.equals("secret")) {
                return builtInSecret;
            }
        }
        if (!this.google && builtInMsId != null && str.equals("id")) {
            return builtInMsId;
        }
        String str2 = this.st.get(this.p + str);
        return str2 == null ? "" : str2;
    }

    public boolean signedIn() {
        return val("refresh").length() > 0;
    }

    public void signOut() {
        this.st.put(this.p + "refresh", "");
        this.st.put(this.p + "rw", "");
        this.access = null;
    }

    public boolean canWrite() {
        return signedIn() && val("rw").equals("1");
    }

    static String enc(String str) throws IOException {
        return URLEncoder.encode(str, "UTF-8");
    }

    static String rand() {
        byte[] bArr = new byte[32];
        new SecureRandom().nextBytes(bArr);
        return b64(bArr);
    }

    static String b64(byte[] bArr) {
        StringBuilder sb = new StringBuilder();
        int length = bArr.length;
        int i = 0;
        int i2 = 0;
        int i3 = 0;
        while (i < length) {
            i3 = (i3 << 8) | (bArr[i] & 255);
            int i4 = i2 + 8;
            while (i4 >= 6) {
                i4 -= 6;
                sb.append("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".charAt((i3 >> i4) & 63));
            }
            i++;
            i2 = i4;
        }
        if (i2 > 0) {
            sb.append("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".charAt((i3 << (6 - i2)) & 63));
        }
        return sb.toString();
    }

    public String authUrl(int i) throws Exception {
        this.verifier = rand();
        this.state = rand();
        this.redirect = "http://" + (this.google ? "127.0.0.1" : "localhost") + ":" + i;
        return this.authBase + "?client_id=" + enc(val("id")) + "&response_type=code&redirect_uri=" + enc(this.redirect) + "&scope=" + enc(this.google ? "https://www.googleapis.com/auth/drive" : "offline_access Files.ReadWrite") + "&state=" + this.state + "&code_challenge=" + b64(MessageDigest.getInstance("SHA-256").digest(this.verifier.getBytes("US-ASCII"))) + "&code_challenge_method=S256" + (this.google ? "&access_type=offline&prompt=consent" : "&prompt=select_account");
    }

    public void awaitLogin(ServerSocket serverSocket) throws IOException {
        HashMap hashMap;
        boolean equals;
        long currentTimeMillis = System.currentTimeMillis() + 300000;
        while (true) {
            long currentTimeMillis2 = currentTimeMillis - System.currentTimeMillis();
            if (currentTimeMillis2 <= 0) {
                throw new IOException("로그인 시간 초과");
            }
            serverSocket.setSoTimeout((int) currentTimeMillis2);
            Socket accept = serverSocket.accept();
            try {
                accept.setSoTimeout(5000);
                try {
                    String readLine = new BufferedReader(new InputStreamReader(accept.getInputStream(), StandardCharsets.UTF_8)).readLine();
                    hashMap = new HashMap();
                    int indexOf = readLine == null ? -1 : readLine.indexOf(63);
                    int lastIndexOf = readLine == null ? -1 : readLine.lastIndexOf(32);
                    if (indexOf >= 0 && lastIndexOf > indexOf) {
                        String[] split = readLine.substring(indexOf + 1, lastIndexOf).split("&");
                        for (String str : split) {
                            int indexOf2 = str.indexOf(61);
                            if (indexOf2 > 0) {
                                hashMap.put(str.substring(0, indexOf2), URLDecoder.decode(str.substring(indexOf2 + 1), "UTF-8"));
                            }
                        }
                    }
                    equals = this.state.equals(hashMap.get("state"));
                    accept.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nConnection: close\r\n\r\n" + ("<meta charset=utf-8><h2>" + (equals ? "TwinFile 앱으로 돌아가세요" : "잘못된 요청") + "</h2>")).getBytes(StandardCharsets.UTF_8));
                    accept.getOutputStream().flush();
                } catch (SocketTimeoutException e) {
                    continue; // 빈 연결은 버리고 다시 기다린다 (소켓은 finally에서 닫힘)
                }
                if (equals) {
                    if (hashMap.get("code") == null) {
                        throw new IOException("로그인 거부됨: " + ((String) hashMap.get("error")));
                    }
                    exchange("grant_type=authorization_code&code=" + enc((String) hashMap.get("code")) + "&redirect_uri=" + enc(this.redirect) + "&code_verifier=" + this.verifier);
                    if (!signedIn()) {
                        throw new IOException("갱신 토큰을 받지 못했습니다");
                    }
                    this.st.put(this.p + "rw", "1");
                    return;
                }
            } finally {
                accept.close();
            }
        }
    }

    void exchange(String str) throws IOException {
        long currentTimeMillis = System.currentTimeMillis() + this.retryMillis;
        while (true) {
            try {
                token(str);
                return;
            } catch (IOException e) {
                if (String.valueOf(e.getMessage()).startsWith("인증 실패")) {
                    throw e;
                }
                if (System.currentTimeMillis() > currentTimeMillis) {
                    throw new IOException("Google/MS 서버 연결 실패: " + e);
                }
                try {
                    Thread.sleep(this.retryGap);
                } catch (InterruptedException e2) {
                    throw e;
                }
            }
        }
    }

    void token(String str) throws IOException {
        String str2 = str + "&client_id=" + enc(val("id"));
        if (this.google && val("secret").length() > 0) {
            str2 = str2 + "&client_secret=" + enc(val("secret"));
        }
        HttpURLConnection conn = conn(this.tokenUrl);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        OutputStream outputStream = conn.getOutputStream();
        outputStream.write(str2.getBytes(StandardCharsets.UTF_8));
        outputStream.close();
        int responseCode = conn.getResponseCode();
        if (responseCode != 200) {
            String text = text(conn.getErrorStream());
            if (text.contains("invalid_grant")) {
                signOut();
            }
            throw new IOException("인증 실패 (" + responseCode + "): " + text);
        }
        Map map = (Map) Json.parse(text(conn.getInputStream()));
        this.access = (String) map.get("access_token");
        Object obj = map.get("expires_in");
        this.expires = ((obj == null ? 3000L : ((long) Double.parseDouble(obj.toString())) - 60) * 1000) + System.currentTimeMillis();
        if (map.get("refresh_token") != null) {
            this.st.put(this.p + "refresh", (String) map.get("refresh_token"));
        }
    }

    static HttpURLConnection conn(String str) throws IOException {
        HttpURLConnection httpURLConnection = (HttpURLConnection) new URL(str).openConnection();
        httpURLConnection.setConnectTimeout(15000);
        httpURLConnection.setReadTimeout(30000);
        return httpURLConnection;
    }

    static String text(InputStream inputStream) throws IOException {
        if (inputStream == null) {
            return "";
        }
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        try {
            FileOps.stream(inputStream, byteArrayOutputStream);
            inputStream.close();
            return byteArrayOutputStream.toString("UTF-8");
        } catch (Throwable th) {
            inputStream.close();
            throw th;
        }
    }

    HttpURLConnection get(String str) throws IOException {
        if (this.access == null || System.currentTimeMillis() > this.expires) {
            token("grant_type=refresh_token&refresh_token=" + enc(val("refresh")));
        }
        HttpURLConnection conn = conn(str);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Authorization", "Bearer " + this.access);
        int responseCode = conn.getResponseCode();
        if (responseCode >= 300 && responseCode < 400) {
            conn = conn(conn.getHeaderField("Location"));
            responseCode = conn.getResponseCode();
        }
        if (responseCode != 200) {
            throw new IOException(title() + " 오류 (" + responseCode + "): " + text(conn.getErrorStream()));
        }
        return conn;
    }

    public List<Item> list(String str) throws IOException {
        String str2;
        String str3;
        String str4;
        ArrayList arrayList = new ArrayList();
        if (this.google) {
            StringBuilder append = new StringBuilder().append(this.api).append("/files?pageSize=1000&orderBy=").append(enc("folder,name")).append("&fields=").append(enc("nextPageToken,files(id,name,mimeType,size,createdTime,modifiedTime)")).append("&q=");
            StringBuilder append2 = new StringBuilder().append("'");
            if (str == null) {
                str = "root";
            }
            String sb = append.append(enc(append2.append(str).append("' in parents and trashed=false").toString())).toString();
            str2 = sb;
            str3 = sb;
        } else {
            str2 = null;
            str3 = this.api + "/me/drive/" + (str == null ? "root" : "items/" + str) + "/children?$top=200";
        }
        while (str3 != null) {
            Map map = (Map) Json.parse(text(get(str3).getInputStream()));
            for (Map map2 : (List<Map>) map.get(this.google ? "files" : "value")) {
                Item item = new Item();
                item.id = (String) map2.get("id");
                item.name = (String) map2.get("name");
                if (this.google) {
                    item.mime = (String) map2.get("mimeType");
                    item.folder = "application/vnd.google-apps.folder".equals(item.mime);
                } else {
                    item.folder = map2.get("folder") != null;
                }
                Object obj = map2.get("size");
                if (obj != null) {
                    item.size = (long) Double.parseDouble(obj.toString());
                }
                item.created = time(map2.get(this.google ? "createdTime" : "createdDateTime"));
                item.modified = time(map2.get(this.google ? "modifiedTime" : "lastModifiedDateTime"));
                arrayList.add(item);
            }
            if (this.google) {
                Object obj2 = map.get("nextPageToken");
                str4 = obj2 == null ? null : str2 + "&pageToken=" + enc(obj2.toString());
            } else {
                str4 = (String) map.get("@odata.nextLink");
            }
            str3 = str4;
        }
        return arrayList;
    }

    static long time(Object obj) {
        if (obj == null || obj.toString().length() < 19) {
            return 0L;
        }
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
        simpleDateFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        try {
            return simpleDateFormat.parse(obj.toString().substring(0, 19)).getTime();
        } catch (ParseException e) {
            return 0L;
        }
    }

    static String q(String str) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : str.toCharArray()) {
            if (c == '\"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c < ' ') {
                sb.append(String.format("\\u%04x", Integer.valueOf(c)));
            } else {
                sb.append(c);
            }
        }
        return sb.append('\"').toString();
    }

    HttpURLConnection postJson(String str, String str2) throws IOException {
        if (this.access == null || System.currentTimeMillis() > this.expires) {
            token("grant_type=refresh_token&refresh_token=" + enc(val("refresh")));
        }
        HttpURLConnection conn = conn(str);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Authorization", "Bearer " + this.access);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setDoOutput(true);
        OutputStream outputStream = conn.getOutputStream();
        outputStream.write(str2.getBytes(StandardCharsets.UTF_8));
        outputStream.close();
        int responseCode = conn.getResponseCode();
        if (responseCode == 200 || responseCode == 201) {
            return conn;
        }
        throw new IOException(title() + " 오류 (" + responseCode + "): " + text(conn.getErrorStream()));
    }

    public String mkdir(String str, String str2) throws IOException {
        HttpURLConnection postJson;
        if (this.google) {
            String str3 = this.api + "/files?fields=id";
            StringBuilder append = new StringBuilder().append("{\"name\":").append(q(str2)).append(",\"mimeType\":\"application/vnd.google-apps.folder\",\"parents\":[");
            if (str == null) {
                str = "root";
            }
            postJson = postJson(str3, append.append(q(str)).append("]}").toString());
        } else {
            postJson = postJson(this.api + "/me/drive/" + (str == null ? "root" : "items/" + str) + "/children", "{\"name\":" + q(str2) + ",\"folder\":{},\"@microsoft.graph.conflictBehavior\":\"rename\"}");
        }
        return (String) ((Map) Json.parse(text(postJson.getInputStream()))).get("id");
    }

    void uploadFile(File file, String str) throws IOException {
        String str2;
        long length = file.length();
        if (this.google) {
            String str3 = this.upload + "/files?uploadType=resumable";
            StringBuilder append = new StringBuilder().append("{\"name\":").append(q(file.getName())).append(",\"parents\":[");
            if (str == null) {
                str = "root";
            }
            str2 = postJson(str3, append.append(q(str)).append("]}").toString()).getHeaderField("Location");
        } else {
            String str4 = this.api + "/me/drive/" + (str == null ? "root" : "items/" + str) + ":/" + enc(file.getName()).replace("+", "%20") + ":/";
            if (length == 0) {
                if (this.access == null || System.currentTimeMillis() > this.expires) {
                    token("grant_type=refresh_token&refresh_token=" + enc(val("refresh")));
                }
                HttpURLConnection conn = conn(str4 + "content?@microsoft.graph.conflictBehavior=rename");
                conn.setRequestMethod("PUT");
                conn.setRequestProperty("Authorization", "Bearer " + this.access);
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(0);
                conn.getOutputStream().close();
                if (conn.getResponseCode() / 100 != 2) {
                    throw new IOException(title() + " 오류 (" + conn.getResponseCode() + ")");
                }
                return;
            }
            str2 = (String) ((Map) Json.parse(text(postJson(str4 + "createUploadSession", "{\"item\":{\"@microsoft.graph.conflictBehavior\":\"rename\"}}").getInputStream()))).get("uploadUrl");
        }
        if (str2 == null) {
            throw new IOException("업로드 주소를 받지 못했습니다");
        }
        long max = this.google ? Math.max(length, 1L) : 5242880L;
        long j = 0;
        FileInputStream fileInputStream = new FileInputStream(file);
        try {
            byte[] bArr = new byte[65536];
            do {
                long j2 = j;
                long min = Math.min(max, length - j2);
                HttpURLConnection conn2 = conn(str2);
                conn2.setReadTimeout(120000);
                conn2.setRequestMethod("PUT");
                conn2.setDoOutput(true);
                conn2.setFixedLengthStreamingMode((int) min);
                if (!this.google) {
                    conn2.setRequestProperty("Content-Range", "bytes " + j2 + "-" + ((j2 + min) - 1) + "/" + length);
                }
                OutputStream outputStream = conn2.getOutputStream();
                long j3 = min;
                while (j3 > 0) {
                    int read = fileInputStream.read(bArr, 0, (int) Math.min(bArr.length, j3));
                    if (read < 0) {
                        throw new IOException("올리는 중 파일이 변경되었습니다");
                    }
                    outputStream.write(bArr, 0, read);
                    j3 -= read;
                }
                outputStream.close();
                int responseCode = conn2.getResponseCode();
                if (responseCode / 100 != 2) {
                    throw new IOException(title() + " 업로드 오류 (" + responseCode + "): " + text(conn2.getErrorStream()));
                }
                j = j2 + min;
            } while (j < length);
        } finally {
            fileInputStream.close();
        }
    }

    public int uploadTree(File file, String str, List<String> list) {
        return up(file, str, list, 0);
    }

    int up(File file, String str, List<String> list, int i) {
        try {
            if (!file.isDirectory()) {
                if (file.length() > 2147483647L && this.google) {
                    throw new IOException("2GB가 넘는 파일은 올릴 수 없습니다");
                }
                uploadFile(file, str);
                return 1;
            }
            if (i > 40) {
                throw new IOException("폴더가 너무 깊습니다");
            }
            if (!file.getCanonicalPath().equals(new File(file.getParentFile().getCanonicalFile(), file.getName()).getPath())) {
                throw new IOException("링크 폴더는 건너뜀");
            }
            File[] listFiles = file.listFiles();
            if (listFiles == null) {
                throw new IOException("폴더를 읽을 수 없습니다");
            }
            String mkdir = mkdir(str, file.getName());
            int i2 = 0;
            for (File file2 : listFiles) {
                i2 += up(file2, mkdir, list, i + 1);
            }
            return i2;
        } catch (IOException e) {
            list.add(file.getName() + " (" + e.getMessage() + ")");
            return 0;
        }
    }

    public int downloadTree(Item item, File file, List<String> list) {
        return tree(item, file, list, 0);
    }

    int tree(Item item, File file, List<String> list, int i) {
        try {
            if (!item.folder) {
                download(item, file);
                return 1;
            }
            if (i > 40) {
                throw new IOException("폴더가 너무 깊습니다");
            }
            List<Item> list2 = list(item.id);
            String replace = item.name.replace('/', '_').replace('\\', '_');
            if (replace.equals(".") || replace.equals("..") || replace.length() == 0) {
                replace = "folder";
            }
            file.mkdirs();
            File unique = FileOps.unique(file, replace);
            if (!unique.mkdir()) {
                throw new IOException("폴더를 만들 수 없습니다");
            }
            Iterator<Item> it = list2.iterator();
            int i2 = 0;
            while (it.hasNext()) {
                i2 += tree(it.next(), unique, list, i + 1);
            }
            return i2;
        } catch (IOException e) {
            list.add(item.name + " (" + e.getMessage() + ")");
            return 0;
        }
    }

    public File download(Item item, File file) throws IOException {
        String str;
        String str2;
        String str3;
        String str4;
        String replace = item.name.replace('/', '_').replace('\\', '_');
        if (replace.equals(".") || replace.equals("..") || replace.length() == 0) {
            replace = "file";
        }
        if (!this.google) {
            str = this.api + "/me/drive/items/" + item.id + "/content";
            str2 = replace;
        } else if (item.mime != null && item.mime.startsWith("application/vnd.google-apps.")) {
            String substring = item.mime.substring(28);
            if (substring.equals("document")) {
                str3 = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
                str4 = ".docx";
            } else if (substring.equals("spreadsheet")) {
                str3 = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                str4 = ".xlsx";
            } else if (substring.equals("presentation")) {
                str3 = "application/vnd.openxmlformats-officedocument.presentationml.presentation";
                str4 = ".pptx";
            } else {
                if (!substring.equals("drawing")) {
                    throw new IOException("이 형식(" + substring + ")은 내려받을 수 없습니다");
                }
                str3 = "application/pdf";
                str4 = ".pdf";
            }
            String str5 = replace + str4;
            str = this.api + "/files/" + item.id + "/export?mimeType=" + enc(str3);
            str2 = str5;
        } else {
            str = this.api + "/files/" + item.id + "?alt=media";
            str2 = replace;
        }
        HttpURLConnection httpURLConnection = get(str);
        file.mkdirs();
        File unique = FileOps.unique(file, str2);
        InputStream inputStream = httpURLConnection.getInputStream();
        try {
            FileOutputStream fileOutputStream = new FileOutputStream(unique);
            try {
                FileOps.stream(inputStream, fileOutputStream);
                inputStream.close();
                return unique;
            } finally {
                fileOutputStream.close();
            }
        } catch (Throwable th) {
            inputStream.close();
            if (0 == 0) {
                unique.delete();
            }
            throw th;
        }
    }
}
