"""把一个 1024 方图做成完整的 App 图标资源（含自适应图标）"""
import sys
import os
from PIL import Image, ImageDraw

RES = '/home/user/Doubao/chats/38460511822754562/净屏源码/src/main/res'


def build(src_path):
    src = Image.open(src_path).convert('RGB')
    w, h = src.size
    px = src.load()

    def not_white(p):
        r, g, b = p
        return not (r > 242 and g > 242 and b > 242)

    left, top, right, bottom = w, h, 0, 0
    for y in range(0, h, 4):
        for x in range(0, w, 4):
            if not_white(px[x, y]):
                left = min(left, x); right = max(right, x)
                top = min(top, y); bottom = max(bottom, y)

    pad = 2
    box = (max(0, left + pad), max(0, top + pad), min(w, right - pad), min(h, bottom - pad))
    icon = src.crop(box).resize((1024, 1024), Image.LANCZOS).convert('RGBA')

    mask = Image.new('L', (1024, 1024), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, 1023, 1023], radius=int(1024 * 0.225), fill=255)
    icon.putalpha(mask)

    # 传统图标（Android 5~7 以及各家启动器兜底）
    for name, size in {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96,
                       'xxhdpi': 144, 'xxxhdpi': 192}.items():
        d = os.path.join(RES, 'mipmap-' + name)
        os.makedirs(d, exist_ok=True)
        icon.resize((size, size), Image.LANCZOS).save(
            os.path.join(d, 'ic_launcher.png'), 'PNG', optimize=True)

    # 自适应图标前景：内容放在 108dp 画布的中央 72dp 安全区
    canvas = Image.new('RGBA', (432, 432), (0, 0, 0, 0))
    fg = icon.resize((300, 300), Image.LANCZOS)
    canvas.paste(fg, ((432 - 300) // 2, (432 - 300) // 2), fg)
    nodpi = os.path.join(RES, 'drawable-nodpi')
    os.makedirs(nodpi, exist_ok=True)
    canvas.save(os.path.join(nodpi, 'ic_fg.png'), 'PNG', optimize=True)

    # 自适应图标背景：整块方形底图（不带圆角），外圈被遮罩裁掉即可
    bgimg = icon.resize((432, 432), Image.LANCZOS).convert('RGB')
    bgimg.save(os.path.join(nodpi, 'ic_bg.png'), 'PNG', optimize=True)
    return bgimg.getpixel((216, 216))


if __name__ == '__main__':
    rgb = build(sys.argv[1])
    hexc = '#%02X%02X%02X' % (rgb[0], rgb[1], rgb[2])
    print('icon done, bg =', hexc)

    print('center color', hexc)