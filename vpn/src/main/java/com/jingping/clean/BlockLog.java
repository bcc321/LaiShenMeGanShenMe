package com.jingping.clean;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 最近解析记录（内存环形缓存，最多 300 条域名，按最新排序） */
public final class BlockLog {

    public static final class Rec {
        public final String domain;
        public int hits;
        public boolean blocked;
        public long time;

        Rec(String d, boolean b) {
            domain = d; blocked = b; time = System.currentTimeMillis(); hits = 1;
        }
    }

    private static final int MAX = 300;
    private static final LinkedHashMap<String, Rec> MAP =
            new LinkedHashMap<String, Rec>(64, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, Rec> eldest) {
                    return size() > MAX;
                }
            };

    private static volatile int sVersion = 0;

    /** 每次记录或清空都会变化，界面据此判断是否需要重绘 */
    public static int version() { return sVersion; }

    private BlockLog() {}

    public static synchronized void record(String domain, boolean blocked) {
        Rec e = MAP.get(domain);
        if (e == null) {
            MAP.put(domain, new Rec(domain, blocked));
        } else {
            e.hits++;
            e.time = System.currentTimeMillis();
            e.blocked = blocked;
        }
        sVersion++;
    }

    /** 最新在前 */
    public static synchronized List<Rec> snapshot(boolean onlyBlocked) {
        List<Rec> list = new ArrayList<>(MAP.values());
        if (onlyBlocked) {
            List<Rec> out = new ArrayList<>();
            for (Rec e : list) if (e.blocked) out.add(e);
            list = out;
        }
        java.util.Collections.sort(list, new java.util.Comparator<Rec>() {
            @Override public int compare(Rec a, Rec b) {
                return Long.compare(b.time, a.time);
            }
        });
        return list;
    }

    public static synchronized void clear() {
        MAP.clear();
        sVersion++;
    }
}