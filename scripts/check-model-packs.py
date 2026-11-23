#!/usr/bin/env python3
"""Checks the downloadable AI model packs in app/src/main/java/app/lumen/editor/data/ModelPacks.kt.

1. Pinned: every pack URL still serves exactly the file the app expects (SHA-256 and size). A failure means users
   cannot download that pack (the app rejects the file), so the run fails.
2. Upstream: whether a newer file exists (Hugging Face: the file on `main` differs from the pinned commit; MediaPipe:
   a newer numbered folder, or `latest` differs from the pinned folder). Updates are reported, not applied: a new model
   needs its inputs/outputs checked and a test on a device before ModelPacks.kt points to it.

Standard library only. Writes a Markdown report (--report) and prints it. Exit code 1 when a pinned URL is broken.
"""
import argparse
import hashlib
import json
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

CATALOG = Path(__file__).resolve().parent.parent / "app/src/main/java/app/lumen/editor/data/ModelPacks.kt"
UA = {"User-Agent": "lumen-model-check"}
HF = re.compile(r"^https://huggingface\.co/(?P<repo>[^/]+/[^/]+)/resolve/(?P<rev>[^/]+)/(?P<path>.+)$")
GH = re.compile(r"^https://(media\.githubusercontent\.com/media/(?P<repo>[^/]+/[^/]+)/(?P<rev>[0-9a-f]{40})|github\.com/(?P<rrepo>[^/]+/[^/]+)/releases/download/(?P<tag>[^/]+))/(?P<path>.+)$")
MP = re.compile(r"^(?P<base>https://storage\.googleapis\.com/mediapipe-models/.+?)/(?P<ver>latest|\d+)/(?P<file>[^/]+)$")


def parse_catalog(text):
    packs = []
    # URLs may be built as CONST + "path" (e.g. MODEL_REPO + "gfpgan/…"); resolve the string constants first.
    consts = dict(re.findall(r'const val ([A-Z_]+) = "([^"]+)"', text))
    for block in re.split(r"\n\s*val [A-Z_]+ = ModelPack\(", text)[1:]:
        block = block.split("\n    )")[0]
        pid = re.search(r'"([a-z_]+)"', block).group(1)
        files = [(n, s, int(b.replace("_", ""))) for n, s, b in re.findall(r'ModelFile\("([^"]+)", "([0-9a-f]{64})", ([0-9_]+)\)', block)]
        # Only a constant that is itself a URL joins into the pack URL (STICKER_PREFIX + "x" is a file name, not a URL).
        joined = next(
            (m for m in re.finditer(r'\b([A-Z_]+) \+ "([^"]+)"', block) if consts.get(m.group(1), "").startswith("https://")),
            None,
        )
        if joined:
            url = consts[joined.group(1)] + joined.group(2)
        else:
            url = re.search(r'"(https://[^"]+)"', block).group(1)
        zip_sha = re.search(r'zipSha256 = "([0-9a-f]{64})"', block)
        packs.append({"id": pid, "files": files, "url": url, "zip": zip_sha.group(1) if zip_sha else None})
    return packs


def request(url, method="GET"):
    return urllib.request.urlopen(urllib.request.Request(url, method=method, headers=UA), timeout=60)


def head(url):
    """Headers of [url] without following redirects (Hugging Face puts the file's SHA-256 on the redirect)."""

    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, *a, **k):
            return None

    opener = urllib.request.build_opener(NoRedirect)
    try:
        r = opener.open(urllib.request.Request(url, method="HEAD", headers=UA), timeout=60)
        return r.status, r.headers
    except urllib.error.HTTPError as e:
        return e.code, e.headers


def sha256_of(url):
    h = hashlib.sha256()
    size = 0
    with request(url) as r:
        while chunk := r.read(1 << 20):
            h.update(chunk)
            size += len(chunk)
    return h.hexdigest(), size


def hf_file(repo, rev, path):
    """(sha256, size) of a Hugging Face LFS file at [rev], or None when it does not exist there."""
    status, headers = head(f"https://huggingface.co/{repo}/resolve/{rev}/{path}")
    etag = (headers.get("x-linked-etag") or "").strip('"')
    if status >= 400 or not re.fullmatch(r"[0-9a-f]{64}", etag):
        return None
    return etag, int(headers.get("x-linked-size") or 0)


def check(pack):
    expected = pack["zip"] or pack["files"][0][1]
    expected_size = None if pack["zip"] else pack["files"][0][2]
    broken, updates, notes = [], [], []
    url = pack["url"]
    if m := HF.match(url):
        got = hf_file(m["repo"], m["rev"], m["path"])
        if got is None:
            broken.append(f"pinned file not found: {url}")
        elif got[0] != expected or (expected_size and got[1] != expected_size):
            broken.append(f"pinned file changed: sha256 {got[0]} ({got[1]} bytes), expected {expected}")
        if not re.fullmatch(r"[0-9a-f]{40}", m["rev"]):
            notes.append(f"URL is not pinned to a commit (`{m['rev']}`)")
        latest = hf_file(m["repo"], "main", m["path"])
        info = json.load(request(f"https://huggingface.co/api/models/{m['repo']}"))
        if latest is None:
            updates.append(f"`{m['path']}` is gone from `main` (repo now at {info.get('sha')}); keep the pinned commit or pick a new file")
        elif latest[0] != expected:
            updates.append(
                f"newer file on `main`: commit {info.get('sha')} ({info.get('lastModified')}), sha256 {latest[0]}, {latest[1]} bytes"
            )
    elif m := MP.match(url):
        sha, size = sha256_of(url)
        if sha != expected or (expected_size and size != expected_size):
            broken.append(f"pinned file changed: sha256 {sha} ({size} bytes), expected {expected}")
        if m["ver"] == "latest":
            notes.append("URL follows `latest`: any upstream change breaks downloads until ModelPacks.kt is updated")
        else:
            nxt = f"{m['base']}/{int(m['ver']) + 1}/{m['file']}"
            if head(nxt)[0] == 200:
                updates.append(f"newer version folder exists: {nxt}")
            latest_url = f"{m['base']}/latest/{m['file']}"
            if head(latest_url)[0] == 200:
                lsha, lsize = sha256_of(latest_url)
                if lsha != expected:
                    updates.append(f"`latest` differs from the pinned folder: sha256 {lsha}, {lsize} bytes")
    elif m := GH.match(url):
        # Our own model repo (pinned commit or release asset): only check the file is still served with the same SHA-256.
        sha, size = sha256_of(url)
        if sha != expected or (expected_size and size != expected_size):
            broken.append(f"pinned file changed or missing: sha256 {sha} ({size} bytes), expected {expected}")
    else:
        sha, size = sha256_of(url)
        if sha != expected:
            broken.append(f"file changed: sha256 {sha} ({size} bytes), expected {expected}")
        notes.append("unknown host: only the pinned file is checked")
    return broken, updates, notes


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--report", type=Path, help="write the Markdown report here")
    args = ap.parse_args()
    packs = parse_catalog(CATALOG.read_text(encoding="utf-8"))
    lines = ["# Model pack check", "", "| Pack | Pinned download | Upstream |", "|---|---|---|"]
    details, any_broken, any_update = [], False, False
    for p in packs:
        try:
            broken, updates, notes = check(p)
        except Exception as e:  # network trouble is reported per pack, not a crash
            broken, updates, notes = [f"check failed: {e}"], [], []
        any_broken |= bool(broken)
        any_update |= bool(updates)
        lines.append(f"| `{p['id']}` | {'❌ broken' if broken else '✅ ok'} | {'🆕 update' if updates else 'up to date'} |")
        for kind, items in (("Broken", broken), ("Update", updates), ("Note", notes)):
            details += [f"- **{p['id']}** {kind}: {i}" for i in items]
    report = "\n".join(lines + ([""] + details if details else []) + [""])
    if args.report:
        args.report.write_text(report, encoding="utf-8")
    print(report)
    print(f"broken={str(any_broken).lower()} updates={str(any_update).lower()}", file=sys.stderr)
    return 1 if any_broken else 0


if __name__ == "__main__":
    sys.exit(main())
