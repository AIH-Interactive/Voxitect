# SPDX-License-Identifier: GPL-3.0-or-later
"""Freeze the six source revisions and describe the actual release artifacts."""
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile

TARGETS = {
    "26.4.1": ["fabric"],
    "26.3": ["fabric"],
    "26.2": ["fabric"],
    "26.1.2": ["fabric"],
    "1.21.1": ["fabric", "neoforge"],
    "1.20.1": ["forge"],
}
VERSION = os.environ["VERSION"]
REVISIONS = Path("versions.json")


def output(*args):
    return subprocess.check_output(args, encoding="utf-8").strip()


def plan():
    if not re.fullmatch(r"(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}", VERSION):
        raise SystemExit("Use a stable version such as 0.1.1")
    if output("git", "tag", "--list", f"v{VERSION}"):
        raise SystemExit("Release tag already exists")
    refs = {}
    for mc in TARGETS:
        ref = "HEAD" if mc == "26.4.1" else f"refs/remotes/origin/mc-{mc}"
        refs[mc] = output("git", "rev-parse", "--verify", ref + "^{commit}")
    REVISIONS.write_text(json.dumps(refs, indent=2) + "\n", encoding="utf-8")
    matrix = {"include": [{"mc": mc, "sha": sha} for mc, sha in refs.items()]}
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as result:
        print("matrix=" + json.dumps(matrix), file=result)
        print("native_sha=" + refs["26.3"], file=result)


def previous():
    releases = json.loads(output("gh", "api", "repos/{owner}/{repo}/releases?per_page=100"))
    for release in releases:
        if release["draft"] or release["prerelease"]:
            continue
        for asset in release["assets"]:
            if asset["name"] == "versions.json":
                return json.loads(output("gh", "api", "-H", "Accept: application/octet-stream", asset["url"]))
    return {}


def notes():
    refs = json.loads(REVISIONS.read_text(encoding="utf-8"))
    prior = previous()
    dist = Path("dist")
    bridge = f"voxitect-bridge-{VERSION}.jar"
    expected = {bridge}
    lines = [f"# Voxitect {VERSION}", "", "## 下载与平台", "",
             "按 Minecraft 版本和加载器选择一个 universal JAR。单机另装 WorldEdit。",
             "Spigot 和 Paper 使用独立 Bridge，需安装 WorldEdit 或 FAWE。", "",
             "| Minecraft | 加载器 | 实际内置平台 |", "|---|---|---|"]
    with ZipFile(dist / bridge) as jar:
        jar.getinfo("plugin.yml")
    for mc, loaders in TARGETS.items():
        for loader in loaders:
            name = f"voxitect-{mc}-{loader}-{VERSION}-universal.jar"
            expected.add(name)
            with ZipFile(dist / name) as jar:
                inventory = jar.read("META-INF/voxitect/platforms.txt").decode()
                platforms = next(row.split(maxsplit=1)[1] for row in inventory.splitlines()
                                 if row.startswith("Included "))
            lines.append(f"| {mc} | {loader} | {platforms} |")
    if expected != {p.name for p in dist.glob("*.jar")}:
        raise SystemExit("Unexpected release assets")
    lines.extend(["", "## 更新日志", ""])
    for mc in TARGETS:
        sha = refs[mc]
        base = prior.get(mc)
        if base and not re.fullmatch("[0-9a-f]{40}", base):
            raise SystemExit("Invalid previous revision")
        span = f"{base}..{sha}" if base else sha
        args = [] if base else ["-n", "10"]
        changes = output("git", "log", "--no-merges", "--format=%h %s", *args, span)
        title = "上次发布以来" if base else "首次收录，最近十条提交"
        lines.extend([f"### Minecraft {mc} · {title}", ""])
        lines.extend(f"- {line}" for line in changes.splitlines() or ["无新提交"])
        lines.append("")
    (dist / "CHANGELOG.md").write_text("\n".join(lines), encoding="utf-8")


if __name__ == "__main__":
    {"plan": plan, "notes": notes}[sys.argv[1]]()
