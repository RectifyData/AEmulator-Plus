#!/usr/bin/env python3
"""Refresh the fork's release index without rewriting releases or tags."""
import base64
import json
import os
import re
import subprocess

REPO = "RectifyData/AEmulator-Plus"
PATH = "docs/releases.md"
if os.environ.get("GITHUB_REPOSITORY") != REPO or os.environ.get("GITHUB_REF") != "refs/heads/main":
    raise SystemExit("Wrong repository or branch")

def api(path, *args, data=None):
    return json.loads(subprocess.check_output(["gh", "api", path, *args], input=data, text=True))

def version(release):
    tag = release["tag_name"]
    match = re.fullmatch(r"v([0-9]+(?:\.[0-9]+)+)", tag)
    if match:
        return tuple(map(int, match[1].split(".")))
    match = re.fullmatch(r"rom-tools-preview-([0-9]+)", tag)
    if match:
        return (0, 0, 0, 3, 17, int(match[1]))
    return ()

releases = []
page = 1
while True:
    batch = api(f"repos/{REPO}/releases?per_page=100&page={page}")
    releases.extend(r for r in batch if not r["draft"] and version(r))
    if len(batch) < 100:
        break
    page += 1
lines = ["# AEmulator Plus releases", "", "Newest first, sorted by version. Prereleases are experimental.", "", "| Release | Download |", "|---|---|"]
for release in sorted(releases, key=version, reverse=True):
    apk = next((a for a in release["assets"] if a["name"].endswith(".apk")), None)
    if apk:
        title = release["name"].replace("|", " ").replace("\n", " ")
        lines.append(f"| [{title}]({release['html_url']}) | [APK]({apk['browser_download_url']}) |")
content = "\n".join(lines) + "\n"
entry = api(f"repos/{REPO}/contents/{PATH}?ref=main")
if base64.b64decode(entry["content"]).decode() != content:
    payload = json.dumps({"message": "Refresh release index", "content": base64.b64encode(content.encode()).decode(), "sha": entry["sha"], "branch": "main"})
    api(f"repos/{REPO}/contents/{PATH}", "--method", "PUT", "--input", "-", data=payload)
print(content)
