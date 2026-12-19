#!/usr/bin/env python3
"""
godot_pck.py — قراءة/فحص/استخراج ملفات Godot .pck بدون محرّك Godot وبدون أي مكتبة خارجية.

يقرأ الصيغة الرسمية من كود Godot نفسه (core/io/file_access_pack.cpp):
  Godot 4.x  (PACK_FORMAT_VERSION = 2):
      magic "GDPC" | version u32 | major u32 | minor u32 | patch u32
      pack_flags u32 | file_base u64 | 16*u32 محجوزة | file_count u32
      ثم لكل ملف: len u32 | path | offset u64 | size u64 | md5[16] | flags u32
  Godot 3.x  (PACK_FORMAT_VERSION = 1):
      magic | version | major | minor | patch | 16*u32 محجوزة | file_count u32
      ثم لكل ملف: len u32 | path | offset u64 | size u64 | md5[16]

كل الأرقام little-endian.

أمثلة:
    python3 tools/godot_pck.py info game.pck
    python3 tools/godot_pck.py list game.pck --grep '\\.tscn$' | head
    python3 tools/godot_pck.py extract game.pck -o project/
    python3 tools/godot_pck.py check game.pck        # التحقق من سلامة md5
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import struct
import sys
from dataclasses import dataclass, field

MAGIC = 0x43504447  # "GDPC"
PACK_FILE_ENCRYPTED = 1 << 0
PACK_DIR_ENCRYPTED = 1 << 0
PACK_REL_FILEBASE = 1 << 1


class PckError(RuntimeError):
    pass


@dataclass
class PckEntry:
    path: str
    offset: int
    size: int
    md5: bytes
    flags: int = 0

    @property
    def encrypted(self) -> bool:
        return bool(self.flags & PACK_FILE_ENCRYPTED)

    @property
    def res_path(self) -> str:
        return self.path


@dataclass
class PckInfo:
    version: int
    engine_major: int
    engine_minor: int
    engine_patch: int
    pack_flags: int
    file_base: int
    header_offset: int
    dir_end: int
    entries: list[PckEntry] = field(default_factory=list)

    @property
    def engine_version(self) -> str:
        return f"{self.engine_major}.{self.engine_minor}.{self.engine_patch}"

    @property
    def dir_encrypted(self) -> bool:
        return bool(self.pack_flags & PACK_DIR_ENCRYPTED)

    @property
    def dotnet(self) -> bool:
        """مشروع C#/.NET؟ اللعبة تحتاج نسخة Godot .NET لبناء APK."""
        return any(e.path.lower().endswith(".dll") for e in self.entries)

    @property
    def has_project(self) -> bool:
        return any(e.path in ("res://project.godot", "res://engine.cfg") for e in self.entries)

    @property
    def total_size(self) -> int:
        return sum(e.size for e in self.entries)


def _read_header(buf: bytes, start: int, file_size: int) -> PckInfo:
    """يحلّل الترويسة عند الإزاحة start (تشير إلى بايت الـ magic)."""
    if buf[start:start + 4] != b"GDPC":
        raise PckError("لا يوجد توقيع GDPC في هذا الموضع")

    p = start + 4
    pack_version, major, minor, patch = struct.unpack_from("<IIII", buf, p)
    p += 16

    if pack_version == 2:
        pack_flags, file_base = struct.unpack_from("<IQ", buf, p)
        p += 12
    elif pack_version == 1:
        pack_flags, file_base = 0, start  # في Godot 3 الإزاحات مطلقة داخل الملف
    else:
        raise PckError(f"نسخة حزمة غير مدعومة: {pack_version}")

    p += 64  # 16 * u32 محجوزة
    (file_count,) = struct.unpack_from("<I", buf, p)
    p += 4

    if file_count < 0 or file_count > 5_000_000:
        raise PckError(f"عدد ملفات غير منطقي: {file_count}")
    if pack_flags & PACK_DIR_ENCRYPTED:
        raise PckError("دليل الحزمة مشفّر (PACK_DIR_ENCRYPTED) — لا يمكن استخراجه بدون مفتاح التشفير")

    if pack_flags & PACK_REL_FILEBASE:
        file_base += start

    entries: list[PckEntry] = []
    for _ in range(file_count):
        if p + 4 > len(buf):
            raise PckError("انتهت البيانات داخل دليل الحزمة")
        (path_len,) = struct.unpack_from("<I", buf, p)
        p += 4
        if path_len > 4096 or p + path_len + 24 > len(buf):
            raise PckError("مسار/حجم غير منطقي داخل دليل الحزمة")
        path = buf[p:p + path_len].decode("utf-8", "replace")
        p += path_len
        ofs, size = struct.unpack_from("<QQ", buf, p)
        p += 16
        md5 = buf[p:p + 16]
        p += 16
        flags = 0
        if pack_version == 2:
            (flags,) = struct.unpack_from("<I", buf, p)
            p += 4
        entries.append(PckEntry(path, file_base + ofs, size, md5, flags))

    for e in entries:
        if e.offset + e.size > file_size + 16:
            raise PckError(f"إزاحة خارج حدود الملف للمسار {e.path}")

    return PckInfo(
        version=pack_version,
        engine_major=major,
        engine_minor=minor,
        engine_patch=patch,
        pack_flags=pack_flags,
        file_base=file_base,
        header_offset=start,
        dir_end=p,
        entries=entries,
    )


def read_pack(path: str) -> PckInfo:
    with open(path, "rb") as f:
        head = f.read(64 << 20)  # الترويسة + الدليل يكفيان دائمًا ضمن 64MB
        f.seek(0, os.SEEK_END)
        file_size = f.tell()

    candidates = [0]
    if not head.startswith(b"GDPC"):
        # حزمة مدمجة داخل ملف تنفيذي: ابحث عن التوقيع
        candidates = [m.start() for m in re.finditer(b"GDPC", head)][:32]
        if not candidates:
            raise PckError("لم أجد توقيع GDPC — هل الملف حزمة Godot؟")

    last_err: Exception | None = None
    for c in candidates:
        try:
            return _read_header(head, c, file_size)
        except PckError as e:
            last_err = e
    raise PckError(f"فشل تحليل الحزمة: {last_err}")


def _safe_relpath(res_path: str) -> str:
    rel = res_path
    for prefix in ("res://", "user://"):
        if rel.startswith(prefix):
            rel = rel[len(prefix):]
    rel = rel.replace("\\", "/").lstrip("/")
    parts = [p for p in rel.split("/") if p not in ("", ".")]
    if any(p == ".." for p in parts):
        raise PckError(f"مسار غير آمن: {res_path}")
    return os.path.join(*parts) if parts else ""


def extract(pck: str, info: PckInfo, outdir: str, pattern: str | None = None, verify: bool = False) -> tuple[int, int]:
    written = skipped = 0
    rx = re.compile(pattern) if pattern else None
    os.makedirs(outdir, exist_ok=True)
    with open(pck, "rb") as f:
        for e in info.entries:
            if rx and not rx.search(e.path):
                continue
            rel = _safe_relpath(e.path)
            if not rel:
                continue
            dest = os.path.join(outdir, rel)
            if e.encrypted:
                print(f"  ! متجاوز (مشفّر): {e.path}", file=sys.stderr)
                skipped += 1
                continue
            os.makedirs(os.path.dirname(dest) or ".", exist_ok=True)
            f.seek(e.offset)
            data = f.read(e.size)
            if verify and hashlib.md5(data).digest() != e.md5:
                print(f"  ! md5 غير مطابق: {e.path}", file=sys.stderr)
                skipped += 1
                continue
            with open(dest, "wb") as out:
                out.write(data)
            written += 1
    return written, skipped


def carve(pck: str, info: PckInfo, out_path: str) -> int:
    """يستخرج الحزمة من داخل ملف تنفيذي (self-contained exe) إلى ملف .pck مستقل.

    يعيد كتابة الترويسة/الإزاحات بعد إزالة البادئة حتى تبقى الحزمة صالحة.
    """
    os.makedirs(os.path.dirname(os.path.abspath(out_path)) or ".", exist_ok=True)
    with open(pck, "rb") as f:
        f.seek(info.header_offset)
        data = bytearray(f.read())

    delta = info.header_offset
    if delta:
        if info.version == 2:
            flags_pos = 4 + 16
            struct.pack_into("<I", data, flags_pos, info.pack_flags & ~PACK_REL_FILEBASE)
            struct.pack_into("<Q", data, flags_pos + 4, info.file_base - delta)
        else:
            # صيغة Godot 3: الإزاحات مطلقة داخل كل مُدخل — أزحها جميعًا
            p = 4 + 16 + 64 + 4
            for _ in range(len(info.entries)):
                (sl,) = struct.unpack_from("<I", data, p)
                p += 4 + sl
                (ofs,) = struct.unpack_from("<Q", data, p)
                struct.pack_into("<Q", data, p, ofs - delta)
                p += 16 + 16

    with open(out_path, "wb") as out:
        out.write(data)
    return len(data)


# ---------------------------------------------------------------- project.godot

def read_project_godot(pck: str, info: PckInfo) -> str | None:
    """يقرأ res://project.godot من داخل الحزمة دون استخراجها كلها."""
    for name in ("res://project.godot", "res://engine.cfg"):
        for e in info.entries:
            if e.path == name:
                with open(pck, "rb") as f:
                    f.seek(e.offset)
                    return f.read(e.size).decode("utf-8", "replace")
    return None


def parse_project_godot(text: str) -> dict[str, dict[str, str]]:
    """تحليل مبسّط لصيغة INI الخاصة بـ project.godot."""
    data: dict[str, dict[str, str]] = {"": {}}
    section = ""
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith(";"):
            continue
        if line.startswith("[") and line.endswith("]"):
            section = line[1:-1]
            data.setdefault(section, {})
            continue
        if "=" in line:
            k, v = line.split("=", 1)
            data[section][k.strip()] = v.strip()
    return data


def unquote(value: str) -> str:
    v = value.strip()
    if len(v) >= 2 and v[0] == '"' and v[-1] == '"':
        return v[1:-1].replace('\\"', '"').replace("\\\\", "\\")
    return v


def cmd_meta(args) -> int:
    info = read_pack(args.pck)
    text = read_project_godot(args.pck, info)
    if not text:
        print("لا يوجد project.godot داخل الحزمة — لا يمكن استعادة إعدادات المشروع.", file=sys.stderr)
        return 3
    cfg = parse_project_godot(text)
    app = cfg.get("application", {})
    display = cfg.get("display", {})
    render = cfg.get("rendering", {})
    autoloads = cfg.get("autoload", {})
    inputs = cfg.get("input", {})

    print(f"اسم المشروع      : {unquote(app.get('config/name', '?'))}")
    print(f"المشهد الرئيسي   : {unquote(app.get('run/main_scene', '?'))}")
    print(f"نسخة المحرّك     : {info.engine_version}  (صيغة الحزمة {info.version})")
    print(f"قرار الشاشة      : {display.get('window/size/viewport_width', '?')}×"
          f"{display.get('window/size/viewport_height', '?')}")
    print(f"طريقة العرض      : {unquote(render.get('renderer/rendering_method', '?'))}")
    print(f"عدد الـ Autoload  : {len(autoloads)}")
    for k, v in list(autoloads.items())[:20]:
        print(f"   - {k} = {unquote(v)}")
    print(f"عدد إجراءات الإدخال: {len(inputs)}")
    return 0


def cmd_carve(args) -> int:
    info = read_pack(args.input)
    if info.header_offset == 0:
        print("الملف حزمة pck مستقلة أصلًا — لا حاجة للنحت.", file=sys.stderr)
        return 0
    n = carve(args.input, info, args.out)
    print(f"✔ استُخرجت الحزمة ({n / 1e6:.1f} MB) إلى {args.out}")
    return 0


def cmd_info(args) -> int:
    info = read_pack(args.pck)
    print(f"الحزمة        : {args.pck}")
    print(f"صيغة الحزمة   : {info.version}  (2 = Godot 4.x ، 1 = Godot 3.x)")
    print(f"نسخة المحرّك  : {info.engine_version}")
    print(f"إزاحة الترويسة: {info.header_offset}")
    print(f"عدد الملفات   : {len(info.entries)}")
    print(f"الحجم المفكوك : {info.total_size / 1e6:.1f} MB")
    print(f"دليل مشفّر    : {'نعم ❌' if info.dir_encrypted else 'لا ✔'}")
    print(f"مشروع .NET؟   : {'نعم (تحتاج Godot .NET)' if info.dotnet else 'لا (GDScript)'}")
    print(f"project.godot : {'موجود ✔ (يمكن إعادة بناء المشروع)' if info.has_project else 'غير موجود ❌'}")
    exts: dict[str, int] = {}
    for e in info.entries:
        ext = os.path.splitext(e.path)[1].lower() or "(بدون امتداد)"
        exts[ext] = exts.get(ext, 0) + 1
    top = sorted(exts.items(), key=lambda kv: -kv[1])[:10]
    print("أكثر الامتدادات:", "، ".join(f"{k}×{v}" for k, v in top))
    return 0


def cmd_list(args) -> int:
    info = read_pack(args.pck)
    rx = re.compile(args.grep) if args.grep else None
    for e in info.entries:
        if rx and not rx.search(e.path):
            continue
        print(f"{e.size:>12}  {e.path}{'  [enc]' if e.encrypted else ''}")
    return 0


def cmd_extract(args) -> int:
    info = read_pack(args.pck)
    if info.dir_encrypted:
        raise PckError("دليل الحزمة مشفّر — استخراج غير ممكن")
    written, skipped = extract(args.pck, info, args.out, args.grep, verify=args.verify)
    print(f"✔ استُخرج {written} ملفًا إلى {args.out}" + (f" (تُخطّي {skipped})" if skipped else ""))
    return 0


def cmd_check(args) -> int:
    info = read_pack(args.pck)
    bad = 0
    with open(args.pck, "rb") as f:
        for e in info.entries:
            if e.encrypted:
                continue
            f.seek(e.offset)
            if hashlib.md5(f.read(e.size)).digest() != e.md5:
                bad += 1
                print(f"✗ {e.path}")
    print(f"تم فحص {len(info.entries)} ملفًا — تالف: {bad}")
    return 1 if bad else 0


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description="فاحص/مستخرج حزم Godot .pck")
    sub = ap.add_subparsers(dest="cmd", required=True)

    p_info = sub.add_parser("info", help="ملخص عن الحزمة")
    p_info.add_argument("pck")
    p_info.set_defaults(func=cmd_info)

    p_list = sub.add_parser("list", help="سرد الملفات")
    p_list.add_argument("pck")
    p_list.add_argument("--grep", help="تعبير نمطي لتصفية المسارات")
    p_list.set_defaults(func=cmd_list)

    p_ex = sub.add_parser("extract", help="استخراج الملفات")
    p_ex.add_argument("pck")
    p_ex.add_argument("-o", "--out", required=True)
    p_ex.add_argument("--grep", help="استخرج ما يطابق هذا التعبير فقط")
    p_ex.add_argument("--verify", action="store_true", help="تحقق من md5 أثناء الاستخراج")
    p_ex.set_defaults(func=cmd_extract)

    p_ck = sub.add_parser("check", help="التحقق من سلامة md5 لكل الملفات")
    p_ck.add_argument("pck")
    p_ck.set_defaults(func=cmd_check)

    p_mt = sub.add_parser("meta", help="قراءة project.godot من داخل الحزمة (المشهد الرئيسي، الإعدادات)")
    p_mt.add_argument("pck")
    p_mt.set_defaults(func=cmd_meta)

    p_cv = sub.add_parser("carve", help="استخراج الحزمة من ملف تنفيذي مدمج إلى .pck مستقل")
    p_cv.add_argument("input")
    p_cv.add_argument("-o", "--out", required=True)
    p_cv.set_defaults(func=cmd_carve)

    args = ap.parse_args(argv)
    try:
        return args.func(args)
    except (PckError, OSError) as e:
        print(f"خطأ: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
