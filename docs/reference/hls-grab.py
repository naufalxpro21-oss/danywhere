#!/usr/bin/env python3
"""hls-grab.py - paste a cURL command (or a plain URL) and get a downloaded video.

USAGE
    python hls-grab.py
    python hls-grab.py --selftest          # run built-in parser tests
    python hls-grab.py --ffmpeg /path/to/ffmpeg.exe

HOW TO USE
    1. In your browser (Firefox/Chrome): DevTools -> Network tab.
    2. Play the video, find the .m3u8 request (filter: "m3u8").
    3. Right-click it -> Copy -> Copy as cURL (bash or cmd format; both work).
       (Or just paste a plain .m3u8/.mp4 URL - no cURL needed.)
    4. Run this script, paste at the prompt, press Enter on an EMPTY line.
    5. Pick the destination folder (popup), then accept or change the filename.

    If you get HTTP 403 / "invalid or expired playback session": the token in
    the cURL you pasted is stale. Re-play the video, grab a FRESH
    "Copy as cURL", and paste again. Tokens are short-lived by design.

    Env var HLS_GRAB_FFMPEG or --ffmpeg sets the ffmpeg binary path.
    Default: try 'ffmpeg' from PATH.

Stdlib only. No pip installs.
"""

import argparse
import os
import re
import shlex
import shutil
import subprocess
import sys
import urllib.error
import urllib.request

# Safety net: a non-ASCII char must never crash a cp850/cp437 console
# (the double-click window). reconfigure keeps prints alive no matter what.
for _s in (sys.stdout, sys.stderr):
    try:
        _s.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass

FFMPEG_FALLBACK = r"ffmpeg.exe"


def normalize_curl(pasted: str) -> str:
    """Join multiline cURL: strip Windows '^' and bash '\\' continuations,
    and treat backticks as quotes."""
    out = []
    for line in pasted.strip().splitlines():
        s = line.rstrip()
        if s.endswith("^"):
            s = s[:-1]
        elif s.endswith("\\"):
            s = s[:-1]
        out.append(s)
    text = " ".join(out)
    # Some sources wrap URLs as
    # @url:`URL`, and cmd-format cURL escapes metacharacters with ^
    # mid-line (^", ^|, ^&) - strip both.
    text = text.replace("@url:", "")
    text = re.sub(r"\^(?=[|&<>\"`])", "", text)
    return text.replace("`", '"')


def parse_curl(pasted: str) -> dict:
    """Extract url, headers dict (original casing preserved on keys), method-ish extras.
    Handles -H/--header, -b/--cookie (via headers), -A user-agent, positional URL.
    Also accepts a bare URL (no cURL wrapper) - dynamic input."""
    text = normalize_curl(pasted)
    try:
        tokens = shlex.split(text)
    except ValueError:
        tokens = text.split()

    url = None
    headers = {}
    i = 0
    while i < len(tokens):
        t = tokens[i]
        if t in ("curl", "curl.exe"):
            i += 1
            continue
        if t in ("-H", "--header") and i + 1 < len(tokens):
            h = tokens[i + 1]
            if ":" in h:
                k, v = h.split(":", 1)
                headers[k.strip()] = v.strip()
            i += 2
            continue
        if t in ("-b", "--cookie") and i + 1 < len(tokens):
            headers["Cookie"] = tokens[i + 1]
            i += 2
            continue
        if t in ("-A", "--user-agent") and i + 1 < len(tokens):
            headers["User-Agent"] = tokens[i + 1]
            i += 2
            continue
        if url is None and t.lower().startswith(("http://", "https://")):
            url = t
        i += 1
    return {"url": url, "headers": headers}


def is_hls_url(url: str, headers: dict, timeout: int = 15) -> bool:
    """True if URL looks like HLS (.m3u8) or the fetch returns an #EXTM3U playlist."""
    if ".m3u8" in url.lower():
        return True
    req = urllib.request.Request(url, headers=headers or {})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            chunk = r.read(4096)
            return b"#EXTM3U" in chunk
    except urllib.error.HTTPError as e:
        # 403 here usually just means token expired; don't treat as plain file
        print(f"[hls-grab] probe fetch failed: HTTP {e.code} - token may be expired; "
              f"grab a fresh 'Copy as cURL' from DevTools.", file=sys.stderr)
        return False
    except Exception as e:
        print(f"[hls-grab] probe fetch failed: {e}", file=sys.stderr)
        return False


def find_ffmpeg(cli_path: str | None) -> str:
    if cli_path:
        return cli_path
    env = os.environ.get("HLS_GRAB_FFMPEG")
    if env:
        return env
    found = shutil.which("ffmpeg")
    if found:
        return found
    if os.path.isfile(FFMPEG_FALLBACK):
        return FFMPEG_FALLBACK
    return "ffmpeg"  # hope it's on PATH


def token_expired(output: str) -> bool:
    low = output.lower()
    return ("403" in low or "forbidden" in low or "expired" in low
            or "invalid or expired playback session" in low)


def run_ffmpeg(ffmpeg: str, url: str, headers: dict, out: str) -> int:
    cmd = [ffmpeg]
    ua = headers.get("User-Agent")
    if ua:
        cmd += ["-user_agent", ua]
    other = {k: v for k, v in headers.items()
             if k.lower() not in ("user-agent", "accept-encoding")}
    # Accept-Encoding with zstd/br makes the server compress the playlist
    # but ffmpeg's HTTP client can't decode it ("Unknown content coding").
    if other:
        # ffmpeg -headers wants one string, each header terminated by \r\n
        cmd += ["-headers", "".join(f"{k}: {v}\r\n" for k, v in other.items())]
    cmd += ["-i", url, "-c", "copy", out]
    print("[hls-grab] running:", " ".join(cmd[:4]), "... (ffmpeg decrypts AES-128 with -c copy)")
    p = subprocess.run(cmd, capture_output=True, text=True, errors="replace")
    if p.returncode != 0:
        sys.stderr.write(p.stderr[-4000:])
        if token_expired(p.stderr + p.stdout):
            print("\n[hls-grab] FAILED (403 / expired token). The token in your pasted "
                  "cURL is stale. Re-play the video, copy a FRESH 'Copy as cURL' "
                  "from DevTools Network tab, and paste again.", file=sys.stderr)
    return p.returncode


def run_plain(url: str, headers: dict, out: str) -> int:
    curl = shutil.which("curl")
    if curl:
        cmd = [curl, "-L", "-o", out]
        for k, v in headers.items():
            cmd += ["-H", f"{k}: {v}"]
        cmd.append(url)
        p = subprocess.run(cmd)
    else:
        req = urllib.request.Request(url, headers=headers or {})
        try:
            with urllib.request.urlopen(req, timeout=60) as r, open(out, "wb") as f:
                shutil.copyfileobj(r, f)
            p = subprocess.CompletedProcess(cmd if curl else [], 0)
        except urllib.error.HTTPError as e:
            if e.code in (401, 403):
                print("\n[hls-grab] FAILED (HTTP %d). Token likely expired - grab a fresh "
                      "'Copy as cURL' from DevTools." % e.code, file=sys.stderr)
            return e.code
    return p.returncode


def suggest_name(url: str) -> str:
    base = url.split("?", 1)[0].rstrip("/").split("/")[-1]
    base = re.sub(r"\.(m3u8|mpd|manifest)$", "", base, flags=re.I)
    return (base if base else "download") + ".mp4"


def ensure_extension(name: str, default_name: str) -> str:
    """Append the default extension only when the user omitted one."""
    name = name.strip()
    if not name:
        return default_name
    default_ext = os.path.splitext(default_name)[1] or ".mp4"
    ext = os.path.splitext(name)[1]
    if not ext or ext == ".":
        return name.rstrip(".") + default_ext
    return name


def pick_folder(default: str) -> str:
    """Native folder picker via PowerShell FolderBrowserDialog.
    Returns the chosen path, or `default` on cancel / failure.
    The native dialog keeps its size; only its position is centered."""
    if not os.path.isdir(default):
        default = os.path.expanduser("~")
    safe = default.replace("'", "''")
    ps = (
        r"""Add-Type -AssemblyName System.Windows.Forms
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
using System.Text;
public static class HlsGrabWin32 {
    [StructLayout(LayoutKind.Sequential)]
    public struct RECT {
        public int Left;
        public int Top;
        public int Right;
        public int Bottom;
    }
    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    public static extern IntPtr FindWindow(string lpClassName, string lpWindowName);
    [DllImport("user32.dll")]
    public static extern bool GetWindowRect(IntPtr hWnd, out RECT lpRect);
    [DllImport("user32.dll")]
    public static extern bool SetWindowPos(IntPtr hWnd, IntPtr hWndInsertAfter,
        int X, int Y, int cx, int cy, uint uFlags);
}
'@
$d = New-Object System.Windows.Forms.FolderBrowserDialog
$d.Description = 'Choose download folder'
$d.SelectedPath = '""" + safe + r"""'
$timer = New-Object System.Windows.Forms.Timer
$timer.Interval = 100
$timer.Add_Tick({
    $window = [HlsGrabWin32]::FindWindow('#32770', 'Browse For Folder')
    if ($window -eq [IntPtr]::Zero) { return }
    $rect = New-Object 'HlsGrabWin32+RECT'
    if (-not [HlsGrabWin32]::GetWindowRect($window, [ref]$rect)) { return }
    $area = [System.Windows.Forms.Screen]::FromHandle($window).WorkingArea
    $width = $rect.Right - $rect.Left
    $height = $rect.Bottom - $rect.Top
    $x = $area.Left + [int](($area.Width - $width) / 2)
    $y = $area.Top + [int](($area.Height - $height) / 2)
    # SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE: move only.
    [HlsGrabWin32]::SetWindowPos($window, [IntPtr]::Zero, $x, $y, 0, 0, [uint32]0x0015) | Out-Null
    $timer.Stop()
})
$timer.Start()
$r = $d.ShowDialog()
$timer.Stop()
$timer.Dispose()
if ($r -eq [System.Windows.Forms.DialogResult]::OK) { Write-Output $d.SelectedPath }"""
    )
    try:
        p = subprocess.run(["powershell", "-NoProfile", "-Command", ps],
                           capture_output=True, text=True, timeout=600)
        path = p.stdout.strip()
        if path and os.path.isdir(path):
            return path
    except Exception:
        pass
    return default


def main(argv=None):
    ap = argparse.ArgumentParser(description="Paste a cURL (or plain URL); grab the HLS/plain video.")
    ap.add_argument("--selftest", action="store_true", help="run built-in parser tests and exit")
    ap.add_argument("--ffmpeg", help="path to ffmpeg binary")
    ap.add_argument("--url-file", help="read the pasted cURL from this file instead of stdin prompt")
    args = ap.parse_args(argv)

    if args.selftest:
        return selftest()

    print(__doc__.strip())
    print("=" * 60)
    if args.url_file:
        pasted = open(args.url_file, encoding="utf-8", errors="replace").read()
    else:
        print("Paste the cURL command OR a plain URL (multiple lines OK). Finish with an EMPTY line, or Ctrl-Z/Ctrl-D.\n")
        lines = []
        try:
            while True:
                line = input()
                if line.strip() == "":
                    break
                lines.append(line)
        except EOFError:
            pass
        pasted = "\n".join(lines)

    parsed = parse_curl(pasted)
    url = parsed["url"]
    if not url:
        print("[hls-grab] ERROR: no URL found in pasted text. Paste a cURL command or a plain URL.", file=sys.stderr)
        return 2
    print(f"[hls-grab] URL: {url}")
    if parsed["headers"]:
        print(f"[hls-grab] headers: {parsed['headers']}")
    else:
        print("[hls-grab] no headers (plain URL) - downloading directly")

    folder = pick_folder(os.path.join(os.path.expanduser("~"), "Downloads"))
    print(f"[hls-grab] destination folder: {folder}")
    default_out = suggest_name(url)
    fname = ensure_extension(input(f"Filename [{default_out}]: "), default_out)
    out = os.path.join(folder, fname)

    if is_hls_url(url, parsed["headers"]):
        print("[hls-grab] HLS stream detected -> ffmpeg -c copy")
        rc = run_ffmpeg(find_ffmpeg(args.ffmpeg), url, parsed["headers"], out)
    else:
        print("[hls-grab] not HLS -> plain download")
        rc = run_plain(url, parsed["headers"], out)

    if rc == 0:
        print(f"[hls-grab] saved: {out}")
    else:
        print(f"[hls-grab] exited with code {rc}", file=sys.stderr)
    return rc


def selftest():
    bash_curl = (
        "curl 'https://api.example.com/api/public-hls/VID123/master.m3u8"
        "?token=1.2.3.4%7C1733333333%7Cabc123&sess=SESS456' \\\n"
        "  -H 'User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64)' \\\n"
        "  -H 'Referer: https://api.example.com/embed/EMBED789' \\\n"
        "  -H 'Cookie: abc123' \\\n"
        "  --compressed"
    )
    win_curl = (
        'curl.exe "https://api.example.com/api/public-hls/VID123/master.m3u8?token=1.2.3.4|1733333333|abc&sess=SESS999"^ \n'
        '  -H "User-Agent: Mozilla/5.0"^ \n'
        '  -H "Referer: https://api.example.com/embed/EMBED789"^ \n'
        '  --compressed'
    )
    b = parse_curl(bash_curl)
    assert b["url"].startswith("https://api.example.com/api/public-hls/VID123/master.m3u8"), b["url"]
    assert "token=" in b["url"] and "sess=SESS456" in b["url"], b["url"]
    assert b["headers"].get("User-Agent", "").startswith("Mozilla/5.0"), b["headers"]
    assert b["headers"].get("Referer") == "https://api.example.com/embed/EMBED789", b["headers"]
    assert b["headers"].get("Cookie") == "abc123", b["headers"]

    w = parse_curl(win_curl)
    assert w["url"].startswith("https://api.example.com/api/public-hls/VID123/master.m3u8"), w["url"]
    assert w["headers"].get("User-Agent", "").startswith("Mozilla/5.0"), w["headers"]
    assert w["headers"].get("Referer") == "https://api.example.com/embed/EMBED789", w["headers"]

    # @url:`...` wrapper + ^ escapes mid-line (cmd format)
    ff_curl = (
        'curl.exe ^"@url:`https://api.example.com/api/public-hls/VID123/master.m3u8'
        '?token=1.2.3.4^|1733333333^|abc^&sess=SESS999^`"^ \n'
        '  -H ^"User-Agent: Mozilla/5.0^"^ \n'
        '  -H ^"Referer: @url:`https://api.example.com/embed/EMBED789^`"^ \n'
        '  --compressed'
    )
    f = parse_curl(ff_curl)
    assert f["url"].startswith("https://api.example.com/api/public-hls/VID123/master.m3u8"), f["url"]
    assert "token=1.2.3.4|1733333333|abc&sess=SESS999" in f["url"], f["url"]
    assert f["headers"].get("User-Agent") == "Mozilla/5.0", f["headers"]
    assert f["headers"].get("Referer") == "https://api.example.com/embed/EMBED789", f["headers"]

    # bare URL (dynamic input, no cURL wrapper) - mp4 and m3u8
    bare_mp4 = parse_curl("https://api.example.com/videos/clip.mp4")
    assert bare_mp4["url"] == "https://api.example.com/videos/clip.mp4", bare_mp4["url"]
    assert bare_mp4["headers"] == {}, bare_mp4["headers"]
    bare_m3u8 = parse_curl("https://api.example.com/x/master.m3u8?token=a|b|c&sess=s")
    assert bare_m3u8["url"].startswith("https://api.example.com/x/master.m3u8"), bare_m3u8["url"]
    assert "token=a|b|c&sess=s" in bare_m3u8["url"], bare_m3u8["url"]

    assert is_hls_url("https://x/v/master.m3u8?token=a.b.c", {}) is True
    default_name = suggest_name("https://x/path/abc123/master.m3u8?token=x")
    assert default_name == "master.mp4"
    assert ensure_extension("", default_name) == "master.mp4"
    assert ensure_extension("episode-01", default_name) == "episode-01.mp4"
    assert ensure_extension("episode-01.mp4", default_name) == "episode-01.mp4"
    assert ensure_extension("episode-01.mkv", default_name) == "episode-01.mkv"
    assert ensure_extension("episode-01.", default_name) == "episode-01.mp4"
    print("SELFTEST PASS: parser formats + filename extension handling verified.")
    return 0


if __name__ == "__main__":
    try:
        _rc = main()
    except SystemExit:
        raise
    except Exception:
        import traceback
        traceback.print_exc()
        _rc = 1
    finally:
        # Keep the window open when double-clicked (.py). The .bat wrapper sets
        # HLS_GRAB_VIA_BAT and does its own pause, so we skip here (no double pause).
        try:
            if (not os.environ.get("HLS_GRAB_VIA_BAT")
                    and sys.stdin is not None and sys.stdin.isatty()):
                input("\nPress Enter to close...")
        except (EOFError, KeyboardInterrupt):
            pass
    sys.exit(_rc)