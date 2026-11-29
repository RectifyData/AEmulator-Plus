#!/usr/bin/env python3
"""Remove only audited upstream-only tag copies; never remove releases."""
import json
import os
import subprocess
from pathlib import Path

REPO = "RectifyData/AEmulator-Plus"
UPSTREAM = "somerandomusernam2/AEmulator-Plus"
if os.environ.get("GITHUB_REPOSITORY") != REPO or os.environ.get("GITHUB_REF") != "refs/heads/main":
    raise SystemExit("Wrong repository or branch")

def api(path, *args):
    return subprocess.check_output(["gh", "api", *args, path], text=True)

def refs(repo):
    return {x["ref"].removeprefix("refs/tags/"): x["object"]["sha"]
            for x in json.loads(api(f"repos/{repo}/git/matching-refs/tags"))}

def releases():
    tags = set()
    page = 1
    while True:
        batch = json.loads(api(f"repos/{REPO}/releases?per_page=100&page={page}"))
        if not isinstance(batch, list):
            raise SystemExit("Unexpected releases API response")
        tags.update(item["tag_name"] for item in batch)
        if len(batch) < 100:
            return tags
        page += 1

inventory = json.loads(Path("docs/upstream-tag-archive.json").read_text())
local, upstream, protected = refs(REPO), refs(UPSTREAM), releases()
for item in inventory:
    tag, sha = item["tag"], item["sha"]
    if tag not in local:
        continue
    if tag in protected or local[tag] != sha or upstream.get(tag) != sha:
        raise SystemExit(f"Refusing to remove changed or published tag: {tag}")
for item in inventory:
    tag, sha = item["tag"], item["sha"]
    if tag not in local:
        continue
    # Check again before deleting, and use a compare-and-delete lease.
    if tag in releases():
        raise SystemExit(f"Tag now has a release: {tag}")
    subprocess.run(["git", "push", f"--force-with-lease=refs/tags/{tag}:{sha}", "origin", f":refs/tags/{tag}"], check=True)
    print(f"Removed redundant upstream tag {tag}")
remaining = refs(REPO)
print("Remaining tags:", len(remaining))
print("\n".join(sorted(remaining)))
