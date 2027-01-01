package com.jingping.clean;

import android.content.Context;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 域名匹配器。
 * 内置 18 万+ 条规则，采用「整块字节数组 + 二分查找」的结构，
 * 冷启动只需把 asset 一次性读进内存（约 3.7MB），无需构建巨型 HashMap，低端机也不卡。
 */
public final class DomainMatcher {

    private static volatile DomainMatcher sInstance;

    private byte[] data;
    private int[] starts;
    private int count;

    private volatile String[] allowRules = new String[0];
    private volatile String[] blockRules = new String[0];
    private volatile java.util.HashSet<String> extra = new java.util.HashSet<String>();

    public static DomainMatcher get(Context ctx) {
        DomainMatcher m = sInstance;
        if (m == null) {
            synchronized (DomainMatcher.class) {
                m = sInstance;
                if (m == null) {
                    m = new DomainMatcher();
                    m.load(ctx.getApplicationContext());
                    sInstance = m;
                }
            }
        }
        return m;
    }

    /** 已加载完成的实例；尚未就绪时返回 null，不阻塞调用线程 */
    public static DomainMatcher peek() {
        return sInstance;
    }

    private void load(Context ctx) {
        byte[] buf = null;
        Exception loadErr = null;
        try {
            InputStream in = ctx.getAssets().open("blocklist.txt");
            // 按已知长度一次性分配，避免 ByteArrayOutputStream 扩容造成的双倍内存占用（15MB 规则库这点很关键）
            int size = Math.max(1024, in.available());
            byte[] b = new byte[size];
            int off = 0;
            while (off < size) {
                int n = in.read(b, off, size - off);
                if (n <= 0) break;
                off += n;
            }
            in.close();
            if (off != size) {
                byte[] t = new byte[off];
                System.arraycopy(b, 0, t, 0, off);
                b = t;
            }
            buf = b;
        } catch (Exception e) {
            loadErr = e;
            buf = new byte[0];
        }
        data = buf;

        // 统计行数与起始位置
        int lines = 0;
        for (byte b : buf) if (b == '\n') lines++;
        if (buf.length > 0 && buf[buf.length - 1] != '\n') lines++;
        int[] st = new int[lines + 1];
        int idx = 0;
        st[0] = 0;
        for (int i = 0; i < buf.length; i++) {
            if (buf[i] == '\n') st[++idx] = i + 1;
        }
        if (idx < lines) idx++;
        starts = st;
        count = idx;

        refreshUserRules(ctx);
        readExtra(ctx);
        if (loadErr != null) {
            LogBook.add(ctx, "rules", "读取 blocklist.txt 失败: " + loadErr);
        } else if (count < 1000) {
            LogBook.add(ctx, "rules", "规则库异常偏小: 内置 " + count + " 条，补充 " + extra.size() + " 条");
        } else {
            LogBook.add(ctx, "rules", "规则库加载完成: 共 " + (count + extra.size())
                    + " 条（内置 " + count + " + 补充 " + extra.size() + "）");
        }
    }

    // 补充规则：几百条定向域名，单独用 HashSet 存放，不影响主规则库结构
    private void readExtra(Context ctx) {
        java.util.HashSet<String> set = new java.util.HashSet<String>(1024);
        try {
            InputStream in = ctx.getAssets().open("extra.txt");
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.length() == 0) continue;
                if (line.charAt(0) == '#') continue;
                set.add(line.toLowerCase(java.util.Locale.US));
            }
            r.close();
        } catch (Throwable t) {
            LogBook.add(ctx, "rules", "读取 extra.txt 失败: " + t);
        }
        extra = set;
    }

    public void refreshUserRules(Context ctx) {
        allowRules = Prefs.userAllow(ctx).toArray(new String[0]);
        blockRules = Prefs.userBlock(ctx).toArray(new String[0]);
    }

    public int size() {
        return count + extra.size();
    }

    /** 判断一个域名是否应当被拦截 */
    public boolean isBlocked(String host) {
        if (host == null || host.length() == 0) return false;
        String h = host.toLowerCase(java.util.Locale.US);
        while (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (h.length() < 3) return false;

        // 1. 用户放行优先（含子域）
        for (String a : allowRules) {
            if (h.equals(a) || h.endsWith("." + a)) return false;
        }
        // 2. 用户自定义拦截
        for (String b : blockRules) {
            if (h.equals(b) || h.endsWith("." + b)) return true;
        }
        // 3. 补充规则（广告 SDK 定向清单）
        java.util.HashSet<String> ex = extra;
        if (ex != null && !ex.isEmpty()) {
            String s = h;
            while (true) {
                if (ex.contains(s)) return true;
                int dot = s.indexOf('.');
                if (dot < 0) break;
                s = s.substring(dot + 1);
            }
        }
        // 4. 内置规则：逐级后缀二分查找
        byte[] key = h.getBytes(StandardCharsets.US_ASCII);
        int off = 0;
        while (off < key.length) {
            if (exists(key, off, key.length - off)) return true;
            int dot = indexOf(key, (byte) '.', off);
            if (dot < 0) break;
            off = dot + 1;
        }
        return false;
    }

    private static int indexOf(byte[] a, byte t, int from) {
        for (int i = from; i < a.length; i++) if (a[i] == t) return i;
        return -1;
    }

    private boolean exists(byte[] key, int koff, int klen) {
        int lo = 0, hi = count - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int c = compare(mid, key, koff, klen);
            if (c == 0) return true;
            if (c < 0) lo = mid + 1; else hi = mid - 1;
        }
        return false;
    }

    private int compare(int line, byte[] key, int koff, int klen) {
        int s = starts[line];
        int e = (line + 1 < starts.length) ? starts[line + 1] - 1 : data.length;
        if (e > data.length) e = data.length;
        // 去掉行尾 \r
        while (e > s && (data[e - 1] == '\r' || data[e - 1] == 0)) e--;
        int len = e - s;
        int n = Math.min(len, klen);
        for (int i = 0; i < n; i++) {
            int a = data[s + i] & 0xff;
            int b = key[koff + i] & 0xff;
            if (a != b) return a < b ? -1 : 1;
        }
        if (len == klen) return 0;
        return len < klen ? -1 : 1;
    }
}