#!/usr/bin/env python3
"""
اختبار وحدة لأداة tools/godot_pck.py — يبني حزم .pck اصطناعية (Godot 4 و Godot 3، وحزمة
مدمجة داخل ملف تنفيذي) ثم يتحقق من التحليل والاستخراج وسلامة md5.

التشغيل:  python3 tools/test_godot_pck.py
"""

import hashlib
import os
import struct
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import godot_pck  # noqa: E402


def build_pck(files: dict[str, bytes], version: int, engine=(4, 3, 2), prefix: bytes = b"") -> bytes:
    """يبني حزمة pck بصيغة Godot 4 (version=2) أو Godot 3 (version=1)."""
    dirents = []
    blobs = b""
    for path, data in files.items():
        dirents.append(
            struct.pack("<I", len(path.encode()))
            + path.encode()
            + struct.pack("<QQ", len(blobs), len(data))
            + hashlib.md5(data).digest()
            + (struct.pack("<I", 0) if version == 2 else b"")
        )
        blobs += data

    header_len = 4 + 16 + (12 if version == 2 else 0) + 64 + 4
    dir_len = sum(len(d) for d in dirents)

    if version == 2:
        file_base = header_len + dir_len
        header = (
            b"GDPC"
            + struct.pack("<IIII", 2, *engine)
            + struct.pack("<I", 0)  # pack_flags (لا تشفير، file_base مطلق)
            + struct.pack("<Q", len(prefix) + file_base)
            + b"\x00" * 64
            + struct.pack("<I", len(files))
        )
    else:
        file_base = len(prefix) + header_len + dir_len
        header = (
            b"GDPC"
            + struct.pack("<IIII", 1, *engine)
            + b"\x00" * 64
            + struct.pack("<I", len(files))
        )
        # في Godot 3 الإزاحات مطلقة: أعد بناء الدليل بإزاحات نهائية
        dirents = []
        cursor = file_base
        for path, data in files.items():
            dirents.append(
                struct.pack("<I", len(path.encode()))
                + path.encode()
                + struct.pack("<QQ", cursor, len(data))
                + hashlib.md5(data).digest()
            )
            cursor += len(data)

    return prefix + header + b"".join(dirents) + blobs


PROJECT_GODOT = b"""config_version=5

[application]

config/name="Test Game"
run/main_scene="res://scenes/main.tscn"

[autoload]

GameState="*res://scripts/game_state.gd"

[display]

window/size/viewport_width=1280
window/size/viewport_height=720

[input]

interact={
"deadzone": 0.5,
"events": []
}
"""

SAMPLE = {
    "res://project.godot": PROJECT_GODOT,
    "res://scenes/main.tscn": b"[gd_scene format=3]\n",
    "res://assets/sprites/hero.png": bytes(range(256)) * 4,
    "res://scripts/player.gd": b"extends Node\nfunc _ready():\n\tpass\n",
}


def check(pck_bytes: bytes, version: int, engine: tuple[int, int, int], label: str) -> None:
    with tempfile.TemporaryDirectory() as td:
        pck = os.path.join(td, "game.pck")
        with open(pck, "wb") as f:
            f.write(pck_bytes)

        info = godot_pck.read_pack(pck)
        assert info.version == version, f"{label}: version={info.version}"
        assert (info.engine_major, info.engine_minor, info.engine_patch) == engine, label
        assert len(info.entries) == len(SAMPLE), f"{label}: entries={len(info.entries)}"
        assert info.has_project, f"{label}: project.godot غير مكتشف"
        assert not info.dotnet, f"{label}: كُشف .NET خطأً"

        out = os.path.join(td, "out")
        written, skipped = godot_pck.extract(pck, info, out, verify=True)
        assert written == len(SAMPLE) and skipped == 0, f"{label}: written={written} skipped={skipped}"
        for path, data in SAMPLE.items():
            disk = os.path.join(out, godot_pck._safe_relpath(path))
            assert os.path.isfile(disk), f"{label}: مفقود {path}"
            assert open(disk, "rb").read() == data, f"{label}: محتوى مختلف {path}"
    print(f"✔ {label}: {len(SAMPLE)} ملفًا، محرّك {'.'.join(map(str, engine))}")


def main() -> int:
    check(build_pck(SAMPLE, version=2), 2, (4, 3, 2), "Godot 4 (pck مستقل)")
    check(build_pck(SAMPLE, version=1, engine=(3, 5, 3)), 1, (3, 5, 3), "Godot 3 (pck مستقل)")
    # حزمة مدمجة داخل ملف تنفيذي وهمي (بريدئة 4096 بايت)
    exe_prefix = b"MZ" + b"\x00" * 4094
    check(build_pck(SAMPLE, version=2, prefix=exe_prefix), 2, (4, 3, 2), "Godot 4 (مدمجة في exe)")

    # مسار غير آمن يجب رفضه
    bad = build_pck({"res://../../etc/passwd": b"x"}, version=2)
    with tempfile.TemporaryDirectory() as td:
        p = os.path.join(td, "bad.pck")
        open(p, "wb").write(bad)
        try:
            godot_pck.extract(p, godot_pck.read_pack(p), os.path.join(td, "o"))
        except godot_pck.PckError:
            print("✔ رُفض مسار الخروج من المجلد (path traversal)")
        else:
            print("✗ لم يُرفض مسار path traversal")
            return 1

    # ملف ليس حزمة
    with tempfile.TemporaryDirectory() as td:
        p = os.path.join(td, "noise.bin")
        open(p, "wb").write(b"not a pack at all" * 100)
        try:
            godot_pck.read_pack(p)
        except godot_pck.PckError:
            print("✔ رُفض ملف ليس حزمة Godot")
        else:
            print("✗ قُبل ملف ليس حزمة")
            return 1

    # meta: قراءة project.godot من داخل الحزمة
    with tempfile.TemporaryDirectory() as td:
        p = os.path.join(td, "game.pck")
        open(p, "wb").write(build_pck(SAMPLE, version=2))
        info = godot_pck.read_pack(p)
        cfg = godot_pck.parse_project_godot(godot_pck.read_project_godot(p, info))
        assert godot_pck.unquote(cfg["application"]["run/main_scene"]) == "res://scenes/main.tscn"
        assert godot_pck.unquote(cfg["autoload"]["GameState"]) == "*res://scripts/game_state.gd"
        assert cfg["display"]["window/size/viewport_width"] == "1280"
        assert "interact" in cfg["input"]
        print("✔ meta: المشهد الرئيسي والإعدادات والـ autoload والإدخال")

    # carve: استخراج الحزمة من exe
    with tempfile.TemporaryDirectory() as td:
        exe = os.path.join(td, "game.exe")
        open(exe, "wb").write(build_pck(SAMPLE, version=2, prefix=exe_prefix))
        out = os.path.join(td, "game.pck")
        info = godot_pck.read_pack(exe)
        n = godot_pck.carve(exe, info, out)
        assert n > 0 and open(out, "rb").read(4) == b"GDPC"
        carved = godot_pck.read_pack(out)
        assert carved.version == 2 and len(carved.entries) == len(SAMPLE)
        print("✔ carve: استُخرجت الحزمة من exe وبقيت صالحة")

    print("\nكل الاختبارات نجحت.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
