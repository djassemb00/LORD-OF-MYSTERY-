#!/usr/bin/env python3
"""
port_to_android.py — يحوّل لعبة Godot مكتبية (Windows/Linux/macOS) إلى APK للأندرويد
دون الحاجة إلى الشيفرة المصدرية، عبر إعادة استخدام حزمة اللعبة الأصلية game.pck
داخل مشروع "حاضن" صغير يُبنى للأندرويد بنفس نسخة المحرّك.

المبدأ:
    ملف .pck المصدَّر يحتوي كل الموارد *بعد* تحويلها، ويعمل مع أي نسخة محرّك مطابقة.
    لذلك لا نعيد استيراد المشروع (وهو ما يفشل غالبًا لأن الصور الأصلية غير موجودة)،
    بل نضع الـ pck كما هو داخل APK، ثم نُحمّله عند الإقلاع بـ
    ProjectSettings.load_resource_pack() ونعيد تسجيل autoloads و input map
    من project.godot الموجود داخل الحزمة، ثم نفتح المشهد الرئيسي.

الاستخدام النموذجي:
    python3 android-port/port_to_android.py win_0.5.zip \\
        --godot ~/Godot/Godot_v4.4-stable_linux.x86_64 \\
        --package com.myname.succubus --name "Succubus Brothel"

ثم:
    adb install -r build/android/dist/*.apk
"""

from __future__ import annotations

import argparse
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(os.path.dirname(HERE), "tools"))
import godot_pck  # noqa: E402

PRESET_NAME = "Android"


# ------------------------------------------------------------------ utilities

def log(msg: str) -> None:
    print(msg, flush=True)


def die(msg: str, code: int = 2) -> None:
    print(f"✗ {msg}", file=sys.stderr, flush=True)
    raise SystemExit(code)


def slugify(text: str) -> str:
    s = re.sub(r"[^a-zA-Z0-9]+", "_", text).strip("_").lower()
    return s or "game"


def write_png(path: str, size: int, top=(40, 20, 60), bottom=(120, 40, 120)) -> None:
    """يكتب PNG بسيط (تدرّج) بدون أي مكتبة خارجية."""
    rows = []
    for y in range(size):
        t = y / max(1, size - 1)
        r = int(top[0] + (bottom[0] - top[0]) * t)
        g = int(top[1] + (bottom[1] - top[1]) * t)
        b = int(top[2] + (bottom[2] - top[2]) * t)
        border = 6 if (y < 6 or y >= size - 6) else 0
        row = bytearray()
        for x in range(size):
            if border or x < 6 or x >= size - 6:
                row += bytes((255, 255, 255))
            else:
                row += bytes((r, g, b))
        rows.append(b"\x00" + bytes(row))
    raw = b"".join(rows)

    def chunk(tag: bytes, data: bytes) -> bytes:
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))

    png = (b"\x89PNG\r\n\x1a\n"
           + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(raw, 9))
           + chunk(b"IEND", b""))
    with open(path, "wb") as f:
        f.write(png)


# ------------------------------------------------------------------ input stage

def locate_pack(src: str, workdir: str) -> str:
    """يرجع مسار ملف .pck (يفكّ الأرشيف، أو ينحت الحزمة من ملف تنفيذي)."""
    if os.path.isdir(src):
        candidates = [os.path.join(dp, f) for dp, _, fs in os.walk(src) for f in fs]
        pcks = [c for c in candidates if c.lower().endswith(".pck")]
        if pcks:
            return max(pcks, key=os.path.getsize)
        exes = [c for c in candidates if os.path.splitext(c)[1].lower() in (".exe", ".x86_64", ".app", "")]
        if not exes:
            die("لم أجد ملف .pck ولا ملفًا تنفيذيًا داخل المجلد")
        return carve_from(exes[0], workdir)

    if zipfile.is_zipfile(src):
        outdir = os.path.join(workdir, "unpacked")
        log(f"→ فك الأرشيف: {src}")
        with zipfile.ZipFile(src) as z:
            z.extractall(outdir)
        return locate_pack(outdir, workdir)

    if src.lower().endswith(".pck"):
        return src

    return carve_from(src, workdir)


def carve_from(exe: str, workdir: str) -> str:
    info = godot_pck.read_pack(exe)
    dest = os.path.join(workdir, "game.pck")
    log(f"→ الحزمة مدمجة في {os.path.basename(exe)} — جارٍ استخراجها")
    godot_pck.carve(exe, info, dest)
    return dest


def extract_icon(pack_path: str, info: "godot_pck.PckInfo", project_dir: str) -> str:
    """يحاول استخراج أيقونة اللعبة من الحزمة، وإلا يرسم أيقونة بديلة."""
    dest = os.path.join(project_dir, "icon.png")
    for entry in info.entries:
        if entry.path in ("res://icon.png", "res://assets/icon.png") and not entry.encrypted:
            with open(pack_path, "rb") as f:
                f.seek(entry.offset)
                data = f.read(entry.size)
            if data[:8] == b"\x89PNG\r\n\x1a\n":
                with open(dest, "wb") as out:
                    out.write(data)
                log(f"→ استُخرجت الأيقونة من {entry.path}")
                return "res://icon.png"
    write_png(dest, 192)
    log("→ لم أجد أيقونة PNG داخل الحزمة، رُسمت أيقونة بديلة (استبدل icon.png كما تشاء)")
    return "res://icon.png"


# ------------------------------------------------------------------ generation

LOADER_SCENE = """[gd_scene load_steps=2 format=3]

[ext_resource type="Script" path="res://zz_boot.gd" id="1_zz"]

[node name="ZZBoot" type="Node"]
script = ExtResource("1_zz")
"""


def project_godot_text(info, cfg, title: str, renderer: str, stretch: str, aspect: str,
                       width: str, height: str, orientation: str) -> str:
    feature = {"gl_compatibility": "GL Compatibility",
               "mobile": "Mobile",
               "forward_plus": "Forward Plus"}.get(renderer, "GL Compatibility")
    return f"""; مشروع حاضن ولّدته android-port/port_to_android.py — لا تعدّله يدويًا
config_version=5

[application]

config/name="{title}"
run/main_scene="res://zz_boot.tscn"
config/features=PackedStringArray("{info.engine_major}.{info.engine_minor}", "{feature}")
boot_splash/show_image=false

[display]

window/size/viewport_width={width}
window/size/viewport_height={height}
window/handheld/orientation={orientation}
window/stretch/mode="{stretch}"
window/stretch/aspect="{aspect}"

[rendering]

renderer/rendering_method="{renderer}"
renderer/rendering_method.mobile="{renderer}"
"""


def export_presets_text(info, package_name: str, title: str, icon_path: str) -> str:
    return f"""[preset.0]

name="{PRESET_NAME}"
platform="Android"
runnable=true
advanced_options=false
dedicated_server=false
custom_features=""
export_filter="all_resources"
include_filter="game.pck"
exclude_filter=""
export_path=""
encrypt_pck=false
encrypt_directory=false
script_export_mode=2

[preset.0.options]

custom_template/debug=""
custom_template/release=""
gradle_build/use_gradle_build=false
architectures/armeabi-v7a=true
architectures/arm64-v8a=true
architectures/x86=false
architectures/x86_64=false
version/code=1
version/name="1.0"
package/unique_name="{package_name}"
package/name="{title}"
package/signed=true
launcher_icons/main_192x192="{icon_path}"
screen/immersive_mode=true
screen/support_small=true
screen/support_normal=true
screen/support_large=true
screen/support_xlarge=true
"""


def godot_version(godot: str) -> tuple[int, int] | None:
    try:
        out = subprocess.run([godot, "--version"], capture_output=True, text=True, timeout=60).stdout
    except (OSError, subprocess.TimeoutExpired):
        return None
    m = re.search(r"(\d+)\.(\d+)", out)
    return (int(m.group(1)), int(m.group(2))) if m else None


# ------------------------------------------------------------------ main

def main(argv=None) -> int:
    ap = argparse.ArgumentParser(
        description="تحويل لعبة Godot مكتبية إلى APK للأندرويد (بدون شيفرة مصدرية).",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="مثال:\n  python3 android-port/port_to_android.py win_0.5.zip --godot /opt/Godot_v4.4-stable_linux.x86_64",
    )
    ap.add_argument("input", help="ملف .zip / .pck / ملف تنفيذي للعبة")
    ap.add_argument("--godot", default=os.environ.get("GODOT", ""), help="مسار محرّك Godot (أو متغيّر GODOT)")
    ap.add_argument("--out", default=os.path.join("build", "android"), help="مجلد المخرجات")
    ap.add_argument("--package", default="", help="اسم الحزمة، مثل com.yourname.game")
    ap.add_argument("--name", default="", help="الاسم الظاهر على الأندرويد")
    ap.add_argument("--renderer", choices=["gl_compatibility", "mobile", "forward_plus"], default="gl_compatibility",
                    help="مُشغّل العرض في نسخة الأندرويد (الافتراضي: gl_compatibility = أوسع توافقًا)")
    ap.add_argument("--export", choices=["debug", "release", "none"], default="debug",
                    help="نوع البناء (debug يُوقَّع بمفتاح تصحيح تلقائي)")
    ap.add_argument("--dry-run", action="store_true", help="ولّد المشروع فقط دون استدعاء Godot")
    ap.add_argument("--keep", action="store_true", help="أبقِ ملفات فك الأرشيف المؤقتة")
    args = ap.parse_args(argv)

    out_dir = os.path.abspath(args.out)
    work = os.path.join(out_dir, "work")
    project_dir = os.path.join(out_dir, "project")
    dist_dir = os.path.join(out_dir, "dist")
    for d in (work, dist_dir):
        os.makedirs(d, exist_ok=True)

    # 1) الحزمة
    pack_path = locate_pack(os.path.abspath(args.input), work)
    info = godot_pck.read_pack(pack_path)
    log("")
    log(f"الحزمة      : {pack_path}")
    log(f"صيغة الحزمة : {info.version}   |  نسخة المحرّك: {info.engine_version}")
    log(f"عدد الملفات : {len(info.entries)}   |  الحجم: {info.total_size / 1e6:.1f} MB")

    if info.dir_encrypted:
        die("دليل الحزمة مشفّر — لا يمكن تحويل لعبة تستخدم تشفير الموارد بدون مفتاح التشفير.")
    if not info.has_project:
        die("لا يوجد project.godot داخل الحزمة — تحقّق أن الـ pck هو حزمة اللعبة الكاملة.")
    if info.dotnet:
        die("اللعبة مبنية بـ C#/.NET — تحتاج Godot .NET + إعادة بناء، وهذا خارج نطاق هذه الأداة.")
    if info.engine_major < 4:
        die(
            f"اللعبة مبنية بـ Godot {info.engine_major}.x والقالب هنا مكتوب لـ Godot 4.x.\n"
            "  الحل: افتح الحزمة بـ godotpcktool أو استخدم نسخة 4.x من اللعبة إن وُجدت.\n"
            "  (سكربت الإقلاع يستخدم واجهات Godot 4 فقط: change_scene_to_file، "
            "set_anchors_and_offsets_preset.)"
        )

    text = godot_pck.read_project_godot(pack_path, info) or ""
    cfg = godot_pck.parse_project_godot(text)
    app = cfg.get("application", {})
    display = cfg.get("display", {})
    render = cfg.get("rendering", {})

    main_scene = godot_pck.unquote(app.get("run/main_scene", ""))
    title = godot_pck.unquote(app.get("config/name", "Godot Game")) or "Godot Game"
    title = args.name or title
    width = display.get("window/size/viewport_width", "1280")
    height = display.get("window/size/viewport_height", "720")
    stretch = godot_pck.unquote(display.get("window/stretch/mode", "canvas_items")) or "canvas_items"
    aspect = godot_pck.unquote(display.get("window/stretch/aspect", "expand")) or "expand"
    orientation = display.get("window/handheld/orientation", "1") or "1"
    game_renderer = godot_pck.unquote(render.get("renderer/rendering_method", "gl_compatibility"))
    package = args.package or ("com.ported." + slugify(title))

    log(f"اسم اللعبة  : {title}")
    log(f"المشهد الرئيسي: {main_scene or '(غير محدد ❌)'}")
    log(f"الدقة/العرض : {width}x{height} | {stretch}/{aspect} | محرّك اللعبة: {game_renderer}")
    if not main_scene:
        log("! تحذير: لا يوجد run/main_scene — قد لا يقلع المشهد تلقائيًا.")
    if game_renderer != args.renderer:
        log(f"! اللعبة صُدّرت بـ {game_renderer} لكن الحاضن سيستخدم {args.renderer}. "
            f"إن ظهرت شاشة سوداء جرّب --renderer {game_renderer}")

    # 2) مشروع الحاضن
    if os.path.isdir(project_dir):
        shutil.rmtree(project_dir)
    os.makedirs(project_dir, exist_ok=True)
    shutil.copy(os.path.join(HERE, "loader", "zz_boot.gd"), os.path.join(project_dir, "zz_boot.gd"))
    with open(os.path.join(project_dir, "zz_boot.tscn"), "w", encoding="utf-8") as f:
        f.write(LOADER_SCENE)
    with open(os.path.join(project_dir, "project.godot"), "w", encoding="utf-8") as f:
        f.write(project_godot_text(info, cfg, title, args.renderer, stretch, aspect,
                                   width, height, orientation))
    icon = extract_icon(pack_path, info, project_dir)
    with open(os.path.join(project_dir, "export_presets.cfg"), "w", encoding="utf-8") as f:
        f.write(export_presets_text(info, package, title, icon))

    pack_dest = os.path.join(project_dir, "game.pck")
    shutil.copyfile(pack_path, pack_dest)
    log(f"→ نُسخت الحزمة إلى مشروع الحاضن ({os.path.getsize(pack_dest) / 1e6:.1f} MB)")

    if not args.keep and os.path.isdir(os.path.join(work, "unpacked")):
        shutil.rmtree(os.path.join(work, "unpacked"), ignore_errors=True)

    log(f"\n✔ مشروع الحاضن جاهز: {project_dir}")

    if args.dry_run or args.export == "none":
        log("\n(تخطّي التصدير) لتوليد APK لاحقًا:")
        log(f'  "{args.godot or "godot"}" --headless --path "{project_dir}" --export-debug "{PRESET_NAME}" "{os.path.join(dist_dir, slugify(title) + ".apk")}"')
        return 0

    # 3) التصدير
    godot = args.godot
    if not godot or not os.path.isfile(godot):
        die('حدّد محرّك Godot عبر --godot أو متغيّر GODOT (ملف قابل للتنفيذ).')
    ver = godot_version(godot)
    if ver:
        log(f"→ محرّك Godot المستخدم: {ver[0]}.{ver[1]}")
        if ver[0] != info.engine_major:
            die(f"تعارض نسخ: اللعبة {info.engine_major}.x والمحرّك {ver[0]}.x — استخدم محرّكًا من نفس السلسلة.")
    else:
        log("! لم أستطع قراءة نسخة المحرّك (قد يكون Godot قديمًا/ملفًا خاطئًا)")

    apk = os.path.join(dist_dir, slugify(title) + ".apk")
    env = dict(os.environ)
    log("→ استيراد المشروع (قد يستغرق دقيقة)")
    import_run = subprocess.run([godot, "--headless", "--path", project_dir, "--import"],
                                capture_output=True, text=True, env=env)
    if import_run.returncode != 0:
        log(import_run.stdout[-2000:])
        log(import_run.stderr[-2000:])
        log("! الاستيراد أعاد رمز خطأ — سأحاول التصدير على أي حال")

    flag = "--export-debug" if args.export == "debug" else "--export-release"
    log(f"→ تصدير APK ({args.export}) — قد يستغرق عدة دقائق")
    run = subprocess.run([godot, "--headless", "--path", project_dir, flag, PRESET_NAME, apk],
                         capture_output=True, text=True, env=env)
    if run.returncode != 0 or not os.path.isfile(apk):
        print(run.stdout[-4000:], file=sys.stderr)
        print(run.stderr[-4000:], file=sys.stderr)
        die("فشل التصدير. تحقّق من: مسار Android SDK و JDK في إعدادات محرّر Godot، "
            "تنصيب Export Templates لنفس نسخة المحرّك، ووجود build-tools/apksigner.")
    size = os.path.getsize(apk) / 1e6
    log(f"\n✔ تم: {apk} ({size:.1f} MB)")
    log("\nللتثبيت على الجهاز:")
    log(f"  adb install -r \"{apk}\"")
    log("\nلعرض سجلّ اللعبة على الجهاز:")
    log("  adb logcat -s godot:V porter:V")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        sys.exit(130)
