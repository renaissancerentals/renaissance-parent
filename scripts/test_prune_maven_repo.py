import shutil
import tempfile
import unittest
from pathlib import Path

from prune_maven_repo import order, prune

METADATA = """<?xml version="1.0" encoding="UTF-8"?>
<metadata><groupId>g</groupId><artifactId>a</artifactId><versioning><release>{release}</release><versions>{versions}</versions></versioning></metadata>"""


def repo(versions, release=None, snapshot_builds=()):
    """A repository the way Maven leaves it: versions listed in the order they were deployed."""
    root = Path(tempfile.mkdtemp())
    artifact = root / "g" / "a"
    artifact.mkdir(parents=True)
    listed = "".join(f"<version>{v}</version>" for v in versions)
    (artifact / "maven-metadata.xml").write_text(METADATA.format(release=release or versions[-1], versions=listed))
    for v in versions:
        (artifact / v).mkdir()
        if not v.endswith("-SNAPSHOT"):  # a snapshot directory holds only timestamped builds
            (artifact / v / f"a-{v}.pom").write_text("pom")
    for v, build in snapshot_builds:
        (artifact / v / f"a-{v.replace('-SNAPSHOT', '')}-20261024.1200{build:02d}-{build}.pom").write_text("pom")
    return root, artifact


def kept(artifact):
    return sorted(p.name for p in artifact.iterdir() if p.is_dir())


class PruneTest(unittest.TestCase):
    def tearDown(self):
        for d in getattr(self, "roots", []):
            shutil.rmtree(d, ignore_errors=True)

    def make(self, *args, **kwargs):
        root, artifact = repo(*args, **kwargs)
        self.roots = getattr(self, "roots", []) + [root]
        return root, artifact

    def test_versions_sort_as_numbers_not_text(self):
        self.assertLess(order("1.9.0"), order("1.10.0"))
        self.assertLess(order("1.0.0-RC1"), order("1.0.0"))
        self.assertEqual(order("1.0"), order("1.0.0"))
        self.assertLess(order("1.5.0-SNAPSHOT"), order("2.0.0-SNAPSHOT"))

    def test_keeps_the_newest_releases_even_when_they_were_deployed_out_of_order(self):
        root, a = self.make(["1.9.0", "1.2.0", "1.10.0", "1.1.0", "1.11.0", "1.3.0", "1.4.0"])

        prune(root, 5, 3, False, out=lambda _: None)

        self.assertEqual(kept(a), ["1.10.0", "1.11.0", "1.3.0", "1.4.0", "1.9.0"])
        listed = (a / "maven-metadata.xml").read_text()
        self.assertNotIn("<version>1.1.0</version>", listed)
        self.assertIn("<version>1.9.0</version>", listed)

    def test_keeps_the_newest_snapshot_version_not_the_last_deployed(self):
        root, a = self.make(["1.0.0", "2.0.0-SNAPSHOT", "1.5.0-SNAPSHOT"])

        prune(root, 5, 3, False, out=lambda _: None)

        self.assertEqual(kept(a), ["1.0.0", "2.0.0-SNAPSHOT"])

    def test_keeps_the_newest_snapshot_builds_only(self):
        root, a = self.make(["2.0.0-SNAPSHOT"], snapshot_builds=[("2.0.0-SNAPSHOT", n) for n in (1, 2, 3, 4, 5)])

        prune(root, 5, 3, False, out=lambda _: None)

        builds = sorted(p.name for p in (a / "2.0.0-SNAPSHOT").iterdir())
        self.assertEqual(len(builds), 3)
        self.assertTrue(all(any(f"-{n}." in b for n in (3, 4, 5)) for b in builds))

    def test_a_dry_run_changes_nothing(self):
        root, a = self.make(["1.1.0", "1.2.0", "1.3.0", "1.4.0", "1.5.0", "1.6.0", "1.7.0"])
        before = (a / "maven-metadata.xml").read_text()
        said = []

        prune(root, 5, 3, True, out=said.append)

        self.assertEqual(len(kept(a)), 7)
        self.assertEqual((a / "maven-metadata.xml").read_text(), before)
        self.assertEqual(len(said), 2)
        self.assertTrue(all(line.startswith("would remove ") for line in said))

    def test_a_release_that_pointed_at_a_removed_version_moves_to_the_newest_left(self):
        root, a = self.make(["1.9.0", "1.1.0", "1.10.0", "1.11.0", "1.12.0", "1.13.0", "1.14.0"], release="1.1.0")

        prune(root, 5, 3, False, out=lambda _: None)

        self.assertIn("<release>1.14.0</release>", (a / "maven-metadata.xml").read_text())

    def test_fewer_versions_than_the_limit_removes_nothing(self):
        root, a = self.make(["1.1.0", "1.2.0"])

        prune(root, 5, 3, False, out=lambda _: None)

        self.assertEqual(kept(a), ["1.1.0", "1.2.0"])

    def test_checksum_files_of_the_metadata_stay_valid(self):
        import hashlib

        root, a = self.make(["1.1.0", "1.2.0", "1.3.0", "1.4.0", "1.5.0", "1.6.0"])
        (a / "maven-metadata.xml.sha1").write_text("stale")

        prune(root, 5, 3, False, out=lambda _: None)

        self.assertEqual((a / "maven-metadata.xml.sha1").read_text(), hashlib.sha1((a / "maven-metadata.xml").read_bytes()).hexdigest())

    def test_a_version_it_cannot_place_stops_everything(self):
        root, a = self.make(["1.1.0", "banana"])

        with self.assertRaises(SystemExit):
            prune(root, 5, 3, False, out=lambda _: None)

        self.assertEqual(kept(a), ["1.1.0", "banana"])

    def test_refuses_limits_that_would_empty_the_repository(self):
        root, _ = self.make(["1.1.0"])

        with self.assertRaises(SystemExit):
            prune(root, 1, 3, False)


if __name__ == "__main__":
    unittest.main()
