#!/usr/bin/env python3
"""
itch.io free-game downloader — شغّله على جهازك أنت (بيئة الوكيل هنا لا تصل إلى itch.io).

الاستخدام:
    python3 tools/itch_download.py                      # يسرد الملفات المتاحة فقط
    python3 tools/itch_download.py --only win            # ينزّل ملفًا يحتوي "win" في اسمه
    python3 tools/itch_download.py --only linux --out ~/Downloads
    python3 tools/itch_download.py --cookie "itchio=...; ..."   # لو تجاوزت بوابة 18+

ملاحظات:
  * بدون مكتبات خارجية (urllib فقط)، Python 3.8+.
  * حمّل ملفًا واحدًا فقط: المشروع كامل ≈ 2.1 جيجابايت (win 707MB + linux 699MB + mac 740MB).
  * لو طلب الموقع التحقق من العمر، افتح الصفحة في المتصفح، تجاوز البوابة،
    ثم انسخ قيمة Cookie من أدوات المطوّر (Network -> أي طلب -> Request Headers -> Cookie)
    ومرّرها بـ --cookie.
"""

import argparse
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request

GAME_URL = "https://thecatthatatethefish.itch.io/the-succubus-summoned-me-to-run-her-brothel"
UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"


def request(url, data=None, cookie=None, referer=None):
    headers = {"User-Agent": UA, "Accept": "*/*"}
    if cookie:
        headers["Cookie"] = cookie
    if referer:
        headers["Referer"] = referer
    if data is not None:
        headers["Content-Type"] = "application/x-www-form-urlencoded"
        data = urllib.parse.urlencode(data).encode()
    req = urllib.request.Request(url, data=data, headers=headers)
    return urllib.request.urlopen(req, timeout=60)


def fetch_text(url, cookie=None):
    with request(url, cookie=cookie, referer=GAME_URL) as r:
        return r.read().decode("utf-8", "replace")


def find_uploads(html):
    """يرجع [(upload_id, filename), ...] من صفحة اللعبة."""
    uploads = []
    seen = set()
    # الروابط على شكل  .../download/<id>  مع اسم الملف في data-upload_id / data-filename أو نص الرابط
    for m in re.finditer(r'data-upload_id="(\d+)"[^>]*?data-filename="([^"]*)"', html):
        if m.group(1) not in seen:
            seen.add(m.group(1))
            uploads.append((m.group(1), m.group(2) or f"upload_{m.group(1)}"))
    for m in re.finditer(r'/download/(\d+)', html):
        if m.group(1) not in seen:
            seen.add(m.group(1))
            uploads.append((m.group(1), f"upload_{m.group(1)}"))
    # أسماء الملفات كما تظهر في قسم Download
    names = re.findall(r'(?:win|linux|mac|android)[^"<>]*?\.(?:zip|rar|7z|tar\.gz)', html)
    for i, up in enumerate(uploads):
        if up[1].startswith("upload_") and i < len(names):
            uploads[i] = (up[0], names[i])
    return uploads


def resolve_direct_url(upload_id, cookie=None):
    """يطلب صفحة التنزيل، يستخرج csrf_token، ثم يحصل على الرابط المباشر."""
    page = f"{GAME_URL}/download/{upload_id}"
    html = fetch_text(page, cookie=cookie)
    m = re.search(r'name="csrf_token"\s+value="([^"]+)"', html)
    if not m:
        raise RuntimeError(
            "لم أجد csrf_token في صفحة التنزيل (غالبًا بوابة 18+ أو الملف مدفوع). "
            "تجاوز البوابة في المتصفح ومرّر --cookie."
        )
    csrf = m.group(1)
    with request(page, data={"csrf_token": csrf}, cookie=cookie, referer=page) as r:
        payload = json.loads(r.read().decode("utf-8", "replace"))
    url = payload.get("url")
    if not url:
        raise RuntimeError(f"استجابة غير متوقعة: {payload}")
    return url


def download(url, dest, cookie=None):
    part = dest + ".part"
    with request(url, cookie=cookie) as r, open(part, "wb") as f:
        total = int(r.headers.get("Content-Length") or 0)
        done = 0
        while True:
            chunk = r.read(1 << 20)
            if not chunk:
                break
            f.write(chunk)
            done += len(chunk)
            if total:
                pct = done * 100 // total
                sys.stdout.write(f"\r  {pct:3d}%  {done/1e6:8.1f} / {total/1e6:.1f} MB")
            else:
                sys.stdout.write(f"\r  {done/1e6:8.1f} MB")
            sys.stdout.flush()
    print()
    os.replace(part, dest)
    print(f"✔ {dest}  ({os.path.getsize(dest)/1e6:.1f} MB)")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--only", help="نزّل فقط الملفات التي يحتوي اسمها على هذا النص (win/linux/mac)")
    ap.add_argument("--out", default=".", help="مجلد الحفظ")
    ap.add_argument("--cookie", help="ترويسة Cookie من المتصفح بعد تجاوز بوابة 18+")
    ap.add_argument("--list", action="store_true", help="اسرد الملفات فقط (الافتراضي إذا لم تحدد --only)")
    args = ap.parse_args()

    os.makedirs(args.out, exist_ok=True)
    html = fetch_text(GAME_URL, cookie=args.cookie)
    uploads = find_uploads(html)
    if not uploads:
        print("لم أجد أي ملفات في الصفحة — ربما تغيّر تصميم الموقع أو تحتاج --cookie.", file=sys.stderr)
        return 1

    print("الملفات المتاحة:")
    for uid, name in uploads:
        print(f"  [{uid}] {name}")

    if args.list or not args.only:
        print('\nمرّر --only <كلمة> للتنزيل، مثال: --only win')
        return 0

    targets = [u for u in uploads if args.only.lower() in u[1].lower()]
    if not targets:
        print(f"لا يوجد ملف يحتوي '{args.only}'.", file=sys.stderr)
        return 1

    for uid, name in targets:
        print(f"\n→ {name}")
        url = resolve_direct_url(uid, cookie=args.cookie)
        download(url, os.path.join(args.out, name), cookie=args.cookie)
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except urllib.error.HTTPError as e:
        print(f"HTTP {e.code} — {e.reason}", file=sys.stderr)
        sys.exit(1)
    except KeyboardInterrupt:
        print("\nأُلغي.")
        sys.exit(130)
