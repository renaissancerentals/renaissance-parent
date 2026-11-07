#!/usr/bin/env python3
"""Prunes a local copy of a Maven repository: old releases, old snapshot versions and old snapshot builds.

usage: prune_maven_repo.py ROOT KEEP_RELEASES KEEP_SNAPSHOT_BUILDS DRY_RUN(0|1)

Maven writes the <versions> of a maven-metadata.xml in the order they were deployed, not in version order, so the versions are
sorted here. A version that is not plain numbers with an optional qualifier ("1.12.0", "1.0.0-RC1", "2.0.0-SNAPSHOT") stops the
run: guessing its place could remove the wrong one. Prints what it removes (or would remove).
"""
import hashlib
import re
import shutil
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

BUILD = re.compile(r"-\d{8}\.\d{6}-(\d+)(?=[.\-])")
VERSION = re.compile(r"^(\d+(?:\.\d+)*)(?:-(.+))?$")


def order(version: str):
    """A sort key: numbers compare as numbers, and 1.0.0-RC1 sorts before 1.0.0 (a qualifier on a release means pre-release)."""
    plain = version[: -len("-SNAPSHOT")] if version.endswith("-SNAPSHOT") else version
    m = VERSION.match(plain)
    if not m:
        raise SystemExit(f"cannot place version '{version}' in order, so nothing is pruned")
    numbers = [int(n) for n in m.group(1).split(".")]
    while len(numbers) > 1 and numbers[-1] == 0:  # 1.0 and 1.0.0 are the same release
        numbers.pop()
    qualifier = m.group(2)
    return (numbers, 1, "") if qualifier is None else (numbers, 0, qualifier)


def prune(root: Path, keep_releases: int, keep_snapshot_builds: int, dry: bool, out=print) -> None:
    if keep_releases < 2 or keep_snapshot_builds < 1:
        raise SystemExit("KEEP_RELEASES must be at least 2 and KEEP_SNAPSHOT_BUILDS at least 1")

    def remove(path: Path) -> None:
        if not path.exists():
            return
        out(("would remove " if dry else "remove ") + str(path.relative_to(root)))
        if dry:
            return
        shutil.rmtree(path) if path.is_dir() else path.unlink()

    for meta in sorted(root.rglob("maven-metadata.xml")):
        tree = ET.parse(meta)
        box = tree.find("versioning/versions")
        if box is None:  # a snapshot-level file, nothing to prune here
            continue
        versions = sorted((v.text for v in box.findall("version")), key=order)
        snaps = [v for v in versions if v.endswith("-SNAPSHOT")]
        rels = [v for v in versions if not v.endswith("-SNAPSHOT")]

        drop = rels[:-keep_releases] + snaps[:-1]
        for v in drop:
            remove(meta.parent / v)
        if drop and not dry:
            for el in list(box):
                if el.text in drop:
                    box.remove(el)
            release = tree.find("versioning/release")
            if release is not None and release.text in drop:  # it points at a version that is gone: the newest left
                release.text = rels[-1]
            tree.write(meta, encoding="utf-8", xml_declaration=True)
            data = meta.read_bytes()
            for alg in ("md5", "sha1", "sha256", "sha512"):  # keep the checksum files valid
                sidecar = meta.with_name(f"{meta.name}.{alg}")
                if sidecar.exists():
                    sidecar.write_text(hashlib.new(alg, data).hexdigest())

        for v in snaps[-1:]:
            vdir = meta.parent / v
            if not vdir.is_dir():
                continue
            builds = {int(m.group(1)) for f in vdir.iterdir() if (m := BUILD.search(f.name))}
            keep = set(sorted(builds)[-keep_snapshot_builds:])
            for f in sorted(vdir.iterdir()):
                m = BUILD.search(f.name)
                if m and int(m.group(1)) not in keep:
                    remove(f)


if __name__ == "__main__":
    prune(Path(sys.argv[1]), int(sys.argv[2]), int(sys.argv[3]), sys.argv[4] == "1")
