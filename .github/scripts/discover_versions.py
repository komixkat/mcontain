#!/usr/bin/env python3
"""Discover the Minecraft versions supported by mcontain.

Only targets modern, non-obfuscated Minecraft lines (the "YY.N" year-based
lines). Picks EVERY release of each line and reports the Java release
needed to build it. Because these versions are non-obfuscated but have
per-version bytecode differences, we ship one jar per EXACT release version.

Used to auto-build for new Minecraft versions as Mojang publishes them.
Set MC_VERSION to build a single release without changing the full list.
"""
import json
import os
import re
import sys
import urllib.request

MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

# Auto-adopt any year-based line: two-digit year, single-digit minor (e.g. 26.1, 27.1, 28.1)
# Pattern: ^YY.N.N or ^YY.N where YY=two-digit year, N=minor line number
YEAR_LINE_PATTERN = re.compile(r'^(\d{2})\.(\d+)(?:\.(\d+))?$')

# Fallback for version metadata that does not advertise a Java release.
DEFAULT_JAVA_RELEASE = 25


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "mcontain-ci"})
    with urllib.request.urlopen(req, timeout=60) as resp:
        return json.load(resp)


def java_for(version, meta_url):
    try:
        meta = fetch(meta_url)
        major = meta.get("javaVersion", {}).get("majorVersion")
        if isinstance(major, int) and major > 0:
            return major
    except Exception as exc:
        print(f"warning: could not read javaVersion for {version}: {exc}", file=sys.stderr)
    return DEFAULT_JAVA_RELEASE


def sort_key(version):
    return [int(x) for x in version.split(".")]


def main():
    manifest = fetch(MANIFEST)
    releases = {v["id"]: v for v in manifest["versions"] if v["type"] == "release"}

    # Match any year-based line (YY.N or YY.N.N)
    supported = [v for v in releases if YEAR_LINE_PATTERN.match(v)]

    only = os.environ.get("MC_VERSION", "").strip()
    if only:
        if only not in supported:
            raise SystemExit(f"MC_VERSION={only} is not a discovered release")
        supported = [only]

    # One jar per exact release version
    versions = []
    for mc in sorted(supported, key=sort_key):
        versions.append({
            "mc": mc,
            "line": mc,  # exact version
            "range": mc,  # exact version for fabric.mod.json depends
            "jar": "mcontain-v4-" + mc + ".jar",
            "java_release": java_for(mc, releases[mc]["url"]),
        })

    print(json.dumps({"versions": versions}, indent=2))


if __name__ == "__main__":
    main()
