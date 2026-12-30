package app.twinfile;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 클라우드 → 클라우드 복사. 파일을 하나씩 임시 폴더에 받아 올린 뒤 바로 지운다. */
final class CloudCopy {
    interface Progress {
        void step(int done, String name);
        boolean cancelled();
    }

    private interface Call<T> { T run() throws IOException; }

    final Cloud dst;
    final String dstId;
    final File tmp;
    final Progress progress;
    final List<String> errs = new ArrayList<String>();
    /** 이번에 새로 만든 폴더. 원본 안으로 복사할 때 끝없이 반복되는 것을 막는다. */
    private final Set<String> made = new HashSet<String>();
    private Set<String> names;
    int files, folders;
    boolean stopped;
    long gap = 3000;

    CloudCopy(Cloud dst, String dstId, File tmp, Progress progress) {
        this.dst = dst;
        this.dstId = dstId;
        this.tmp = tmp;
        this.progress = progress;
    }

    void copy(Cloud src, Cloud.Item item) throws IOException {
        if (names == null) {
            names = new HashSet<String>();
            // OneDrive는 같은 이름을 스스로 바꿔 주지만 Google Drive는 그대로 겹쳐 만든다
            if (dst.google) for (Cloud.Item i : list(dst, dstId)) names.add(i.name);
        }
        go(src, item, dstId, 0);
    }

    private void go(final Cloud src, final Cloud.Item it, final String parent, int depth) {
        if (stopped || (src == dst && made.contains(it.id))) return;
        if (progress.cancelled()) {
            stopped = true;
            return;
        }
        progress.step(files, it.name);
        File dir = null;
        try {
            if (it.folder) {
                if (depth > 40) throw new IOException("폴더가 너무 깊습니다");
                List<Cloud.Item> kids = list(src, it.id);
                final String name = pick(it.name, depth);
                String id = retry(new Call<String>() {
                    @Override public String run() throws IOException {
                        synchronized (dst) { return dst.mkdir(parent, name); }
                    }
                });
                made.add(id);
                folders++;
                for (Cloud.Item k : kids) go(src, k, id, depth + 1);
                return;
            }
            if (src.google && dst.google) {
                // 구글 문서 형식을 유지한 채 서버에서 바로 복사
                final String name = pick(it.name, depth);
                retry(new Call<Object>() {
                    @Override public Object run() throws IOException {
                        synchronized (dst) {
                            Cloud.text(dst.postJson(dst.api + "/files/" + it.id + "/copy?fields=id",
                                    "{\"name\":" + Cloud.q(name) + ",\"parents\":[" + Cloud.q(parent == null ? "root" : parent) + "]}").getInputStream());
                        }
                        return null;
                    }
                });
                files++;
                return;
            }
            dir = new File(tmp, "f");
            wipe(dir);
            final File to = dir;
            File got = retry(new Call<File>() {
                @Override public File run() throws IOException {
                    synchronized (src) { return src.download(it, to); }
                }
            });
            String name = pick(got.getName(), depth);
            if (!name.equals(got.getName())) {
                File r = new File(dir, name);
                if (!got.renameTo(r)) throw new IOException("임시 파일 이름 변경 실패");
                got = r;
            }
            if (progress.cancelled()) {
                stopped = true;
                return;
            }
            if (dst.google && got.length() > Integer.MAX_VALUE) throw new IOException("2GB가 넘는 파일은 올릴 수 없습니다");
            final File up = got;
            retry(new Call<Object>() {
                @Override public Object run() throws IOException {
                    synchronized (dst) { dst.uploadFile(up, parent); }
                    return null;
                }
            });
            files++;
        } catch (Exception e) {
            errs.add(it.name + " (" + (e.getMessage() == null ? e.toString() : e.getMessage()) + ")");
            // 로그인이 풀리면 나머지도 모두 실패하므로 멈춘다
            if (!src.signedIn() || !dst.signedIn()) stopped = true;
        } finally {
            if (dir != null) wipe(dir);
        }
    }

    private List<Cloud.Item> list(final Cloud c, final String id) throws IOException {
        return retry(new Call<List<Cloud.Item>>() {
            @Override public List<Cloud.Item> run() throws IOException {
                synchronized (c) { return c.list(id); }
            }
        });
    }

    /** 받는 쪽에서 쓸 수 있는 이름. 맨 위 단계에서는 겹치지 않게 " (1)"을 붙인다. */
    private String pick(String raw, int depth) {
        String n = raw;
        if (!dst.google) {
            n = n.replaceAll("[\"*:<>?/\\\\|]", "_").replaceAll("[. ]+$", "").replaceAll("^ +", "");
            if (n.length() == 0) n = "_";
        }
        if (depth > 0 || !dst.google) return n;
        int dot = n.lastIndexOf('.');
        String a = dot > 0 ? n.substring(0, dot) : n, b = dot > 0 ? n.substring(dot) : "";
        String r = n;
        for (int i = 1; !names.add(r); i++) r = a + " (" + i + ")" + b;
        return r;
    }

    /** 서버가 "요청이 너무 많다"며 거절한 경우에만 잠시 쉬고 다시 시도한다. */
    private <T> T retry(Call<T> c) throws IOException {
        for (int i = 1; ; i++) {
            try {
                return c.run();
            } catch (IOException e) {
                String m = String.valueOf(e.getMessage());
                if (i >= 4 || progress.cancelled() || !(m.contains("(429)") || m.contains("ateLimitExceeded"))) throw e;
                try {
                    Thread.sleep(gap * i);
                } catch (InterruptedException x) {
                    throw e;
                }
            }
        }
    }

    static void wipe(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File x : k) wipe(x);
        f.delete();
    }

    String result() {
        StringBuilder s = new StringBuilder(stopped ? "중단됨: " : errs.isEmpty() ? "복사 완료: " : "일부 실패: ");
        s.append("파일 ").append(files).append("개");
        if (folders > 0) s.append(", 폴더 ").append(folders).append("개");
        if (!errs.isEmpty()) {
            s.append("\n\n실패 ").append(errs.size()).append("개");
            for (int i = 0; i < errs.size() && i < 10; i++) s.append("\n• ").append(errs.get(i));
            if (errs.size() > 10) s.append("\n• 외 ").append(errs.size() - 10).append("개");
        }
        return s.toString();
    }
}
