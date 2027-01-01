import os
import re

BASE = '/home/user/adshield-build'
OUT = '/home/user/Doubao/chats/38460511822754562/净屏源码/src/main/assets/blocklist.txt'

domains = set()
exceptions = set()

HOSTS_RE = re.compile(r'^(?:0\.0\.0\.0|127\.0\.0\.1|::1|::)\s+(\S+)')
DOMAIN_RE = re.compile(r'^[a-z0-9]([a-z0-9\-_]*[a-z0-9])?(\.[a-z0-9]([a-z0-9\-_]*[a-z0-9])?)+$')


def norm(d):
    d = d.strip().lower().rstrip('.')
    if not d:
        return None
    if d.startswith('*.'):
        d = d[2:]
    if d.startswith('.'):
        d = d[1:]
    try:
        d = d.encode('idna').decode('ascii')
    except Exception:
        return None
    if len(d) > 253 or len(d) < 4:
        return None
    if d.count('.') < 1:
        return None
    if not DOMAIN_RE.match(d):
        return None
    if d.endswith('.local') or d.endswith('.lan') or d.endswith('.arpa'):
        return None
    return d


def add_hosts(path, stat):
    n = 0
    for line in open(path, encoding='utf-8', errors='ignore'):
        line = line.strip()
        if not line or line.startswith('#') or line.startswith('!'):
            continue
        m = HOSTS_RE.match(line)
        if m:
            d = norm(m.group(1))
            if d:
                domains.add(d)
                n += 1
    stat[os.path.basename(path)] = n


def add_plain(path, stat):
    n = 0
    for line in open(path, encoding='utf-8', errors='ignore'):
        line = line.strip()
        if not line or line.startswith('#') or line.startswith('!'):
            continue
        if ' ' in line or '/' in line:
            continue
        d = norm(line)
        if d:
            domains.add(d)
            n += 1
    stat[os.path.basename(path)] = n


def add_easylist(path, stat):
    n = 0
    for line in open(path, encoding='utf-8', errors='ignore'):
        line = line.strip()
        if not line or line.startswith('!') or line.startswith('['):
            continue
        if line.startswith('@@'):
            body = line[2:]
            if body.startswith('||') and '$' not in body:
                dd = norm(re.split(r'[\^/]', body[2:])[0])
                if dd:
                    exceptions.add(dd)
            continue
        if '##' in line or '#@#' in line or '#?#' in line:
            continue
        if line.startswith('||'):
            body = line[2:]
            if '$domain=' in body:
                continue
            dd = norm(re.split(r'[\^/$]', body)[0])
            if dd:
                domains.add(dd)
                n += 1
    stat[os.path.basename(path)] = n


stat = {}
for f in ['steven.txt', 'adaway.txt', 'antiad.txt', 'easylistcn.txt']:
    p = os.path.join(BASE, 'lists', f)
    if f.startswith(('steven', 'adaway')):
        add_hosts(p, stat)
    else:
        add_easylist(p, stat)

for f in ['adguard_cn.txt']:
    add_easylist(os.path.join(BASE, 'lists2', f), stat)
for f in ['adrules.txt', 'cname.txt', 'oisd.txt']:
    add_plain(os.path.join(BASE, 'lists2', f), stat)

print('各源贡献：')
for k, v in stat.items():
    print('  %-18s %8d' % (k, v))
print('累计去重前：', len(domains))

# 手动补充：主流广告 SDK 域名
EXTRA = """
doubleclick.net googlesyndication.com googleadservices.com googletagservices.com
googleads.g.doubleclick.net pagead2.googlesyndication.com adservice.google.com
tpc.googlesyndication.com securepubads.g.doubleclick.net pubads.g.doubleclick.net
pangolin-sdk-toutiao.com pglstatp-toutiao.com pangolin-sdk-toutiao-b.com
log-api.pangolin-sdk-toutiao.com pangle.io pangolin.io ads.pangle.io api.pangle.io
gdt.qq.com ad.qq.com adsmind.gdtimg.com pgdt.gtimg.cn pgdt.gtimg.com e.qq.com adtj.qq.com
adkwai.com kwaigdt.com kwaiad.com ad.kuaishou.com u.kuaishouzt.com
ad.toutiao.com ads.byteoversea.com api.ad.xiaomi.com
tanx.com alimama.com mmstat.com atanx.alicdn.com
pos.baidu.com cpro.baidu.com union.baidu.com mobads.baidu.com
ad.xiaomi.com ad.mi.com ad.huawei.com ads.huawei.com ad.oppo.com ads.oppomobile.com
ad.vivo.com.cn ads.vivo.com.cn
sigmob.com sigmob.cn
umeng.com umeng.co uyunad.com mob.com mobads.com
talkingdata.com tdstats.com
mintegral.com mtrtb.com adsmintegral.com
applovin.com applvn.com unityads.unity3d.com vungle.com ironxs.com ironsrc.com
chartboost.com tapjoy.com adcolony.com inmobi.com startapp.com smaato.com
amazon-adsystem.com ads.linkedin.com ads.tiktok.com analytics.tiktok.com
appsflyer.com adjust.com branch.io kochava.com
"""
for tok in EXTRA.split():
    if tok.startswith('#'):
        continue
    d = norm(tok)
    if d:
        domains.add(d)

# 关键业务域名：绝不拦截其本身
SAFE = """qq.com weixin.qq.com wechat.com alipay.com taobao.com tmall.com jd.com pinduoduo.com
bytedance.com snssdk.com douyin.com ixigua.com toutiao.com baidu.com bilibili.com hdslb.com
zhihu.com weibo.com sina.com.cn sinaimg.cn mi.com huawei.com hicloud.com oppo.com vivo.com
google.com googleapis.com gstatic.com googlevideo.com youtube.com apple.com icloud.com
microsoft.com live.com office.com github.com aliyun.com alicdn.com myqcloud.com tencent.com
gtimg.cn 12306.cn gov.cn edu.cn unionpay.com cmbchina.com meituan.com dianping.com
ele.me ctrip.com qunar.com amap.com
"""
for tok in SAFE.split():
    if tok.startswith('#'):
        continue
    d = norm(tok)
    if d:
        domains.discard(d)

final = sorted(domains - exceptions)
os.makedirs(os.path.dirname(OUT), exist_ok=True)
with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
    f.write('\n'.join(final) + '\n')

print('最终规则数：', len(final))
print('文件大小： %.1f MB' % (os.path.getsize(OUT) / 1024 / 1024))