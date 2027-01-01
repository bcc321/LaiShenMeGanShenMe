package com.jingping.clean;

/** 极简 DNS / IPv4 报文处理 */
final class Dns {

    static final int TYPE_A = 1;
    static final int TYPE_AAAA = 28;

    private Dns() {}

    /** 取出查询域名（小写），失败返回 null */
    static String qname(byte[] b, int len) {
        if (len < 13) return null;
        int qd = ((b[4] & 0xff) << 8) | (b[5] & 0xff);
        if (qd < 1) return null;
        StringBuilder sb = new StringBuilder(48);
        int off = 12, guard = 0;
        while (off < len) {
            int l = b[off] & 0xff;
            if (l == 0) break;
            if ((l & 0xC0) == 0xC0) {
                if (off + 1 >= len) return null;
                return sb.length() == 0 ? null : sb.toString().toLowerCase(java.util.Locale.US);
            }
            if (l > 63 || off + 1 + l > len) return null;
            if (sb.length() > 0) sb.append('.');
            for (int i = 0; i < l; i++) sb.append((char) (b[off + 1 + i] & 0xff));
            off += 1 + l;
            if (++guard > 127) return null;
        }
        if (sb.length() == 0) return null;
        return sb.toString().toLowerCase(java.util.Locale.US);
    }

    /** 问题段结束位置（含 qtype+qclass） */
    static int questionEnd(byte[] b, int len) {
        int off = 12, guard = 0;
        while (off < len) {
            int l = b[off] & 0xff;
            if (l == 0) { off++; break; }
            if ((l & 0xC0) == 0xC0) { off += 2; break; }
            off += 1 + l;
            if (++guard > 127) return -1;
        }
        if (off + 4 > len) return -1;
        return off + 4;
    }

    static int qtype(byte[] b, int qEnd) {
        if (qEnd < 16) return 0;
        return ((b[qEnd - 4] & 0xff) << 8) | (b[qEnd - 3] & 0xff);
    }

    /**
     * 构造「被拦截」应答：
     * A 记录 → 0.0.0.0（连接立即失败，SDK 快速放弃）
     * AAAA   → 空应答（不返回 IPv6，走 IPv4 继续被拦）
     * 其它   → NXDOMAIN
     */
    static byte[] blockedResponse(byte[] q, int len) {
        int qe = questionEnd(q, len);
        if (qe < 16 || qe > len) return null;
        int type = qtype(q, qe);
        int opcode = (q[2] >> 3) & 0x0F;
        int rd = q[2] & 0x01;

        boolean answerA = (type == TYPE_A);
        int rcode = (type == TYPE_A || type == TYPE_AAAA) ? 0 : 3;
        int anCount = answerA ? 1 : 0;

        int qlen = qe - 12;
        byte[] r = new byte[12 + qlen + (answerA ? 16 : 0)];
        r[0] = q[0];
        r[1] = q[1];
        int flags = 0x8000 | (opcode << 11) | (rd << 8) | 0x0400 | 0x0080 | rcode;
        r[2] = (byte) (flags >> 8);
        r[3] = (byte) flags;
        r[4] = 0; r[5] = 1;
        r[6] = (byte) (anCount >> 8); r[7] = (byte) anCount;
        r[8] = 0; r[9] = 0; r[10] = 0; r[11] = 0;
        System.arraycopy(q, 12, r, 12, qlen);

        if (answerA) {
            int o = r.length - 16;
            r[o] = (byte) 0xC0; r[o + 1] = 0x0C;          // 指向问题中的域名
            r[o + 2] = 0; r[o + 3] = (byte) TYPE_A;        // A
            r[o + 4] = 0; r[o + 5] = 1;                    // IN
            r[o + 6] = 0; r[o + 7] = 0; r[o + 8] = 0x0E; r[o + 9] = 0x10; // TTL 3600
            r[o + 10] = 0; r[o + 11] = 4;
            r[o + 12] = 0; r[o + 13] = 0; r[o + 14] = 0; r[o + 15] = 0;
        }
        return r;
    }

    /** 上游不可用时返回 SERVFAIL，避免 App 干等 */
    static byte[] failResponse(byte[] q, int len) {
        int qe = questionEnd(q, len);
        if (qe < 16 || qe > len) return null;
        int qlen = qe - 12;
        byte[] r = new byte[12 + qlen];
        r[0] = q[0]; r[1] = q[1];
        r[2] = (byte) (0x80 | (q[2] & 0x01));
        r[3] = 0x02;   // SERVFAIL
        r[4] = 0; r[5] = 1;
        r[6] = 0; r[7] = 0; r[8] = 0; r[9] = 0; r[10] = 0; r[11] = 0;
        System.arraycopy(q, 12, r, 12, qlen);
        return r;
    }

    /** 组装 IPv4 + UDP 报文，返回总长度 */
    static int buildUdp(byte[] out, byte[] srcIp, int srcPort, byte[] dstIp, int dstPort,
                        byte[] payload, int plen) {
        int total = 20 + 8 + plen;
        out[0] = 0x45;
        out[1] = 0;
        out[2] = (byte) (total >> 8);
        out[3] = (byte) total;
        out[4] = 0; out[5] = 0;
        out[6] = 0x40; out[7] = 0;   // DF
        out[8] = 64;
        out[9] = 17;                 // UDP
        out[10] = 0; out[11] = 0;
        System.arraycopy(srcIp, 0, out, 12, 4);
        System.arraycopy(dstIp, 0, out, 16, 4);

        int sum = 0;
        for (int i = 0; i < 20; i += 2) sum += ((out[i] & 0xff) << 8) | (out[i + 1] & 0xff);
        while ((sum >> 16) != 0) sum = (sum & 0xffff) + (sum >> 16);
        int csum = (~sum) & 0xffff;
        out[10] = (byte) (csum >> 8);
        out[11] = (byte) csum;

        out[20] = (byte) (srcPort >> 8); out[21] = (byte) srcPort;
        out[22] = (byte) (dstPort >> 8); out[23] = (byte) dstPort;
        int ulen = 8 + plen;
        out[24] = (byte) (ulen >> 8); out[25] = (byte) ulen;
        out[26] = 0; out[27] = 0;   // IPv4 允许 UDP 校验和为 0
        System.arraycopy(payload, 0, out, 28, plen);
        return total;
    }
}