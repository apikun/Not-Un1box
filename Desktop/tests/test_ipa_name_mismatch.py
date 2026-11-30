"""IPAs whose local file headers name an entry differently from the central directory.

A few Legacy Store IPAs (Jetpack Joyride 1.3.5, copy 5997) carry one such entry -- an
OpenFeint .norm file aliasing an asset name -- and Python's zipfile refuses to read it,
while Android's installer and the guest's installd go by the central directory and accept
the archive. These tests hold the desktop installer to the same tolerance, and to still
refusing archives that are genuinely broken.
"""
import plistlib
import stat
import struct
import sys
import tempfile
import unittest
import zipfile
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from app_services.catalog import Target
from app_services.ipa import InstallError, inspect, prepare

TARGET = Target(product_type="iPod2,1", ios="3.1.3", arch="armv6")


def _thin_arm():
    """A loadable thin armv6 executable: magic, cputype 12, subtype 6, filetype 2, no commands."""
    return struct.pack("<7I", 0xFEEDFACE, 12, 6, 2, 0, 0, 0) + b"\0" * 36


def _info_plist():
    return plistlib.dumps({
        "CFBundleIdentifier": "com.example.game",
        "CFBundleExecutable": "Game",
        "CFBundleDisplayName": "Game",
        "MinimumOSVersion": "3.0",
        "UIDeviceFamily": [1],
    })


def _build(path, entries):
    """Write a ZIP whose members' central-directory and local-header names can differ.

    Each entry is (central_name, local_name, data, unix_mode, deflate). Returns the
    local-header offset of every entry, so a test can corrupt one precisely.
    """
    records, offsets, at = [], [], 0
    with open(path, "wb") as out:
        for central_name, local_name, data, mode, deflate in entries:
            if deflate:
                compressor = zlib.compressobj(9, zlib.DEFLATED, -15)  # raw, as ZIP stores it
                stored = compressor.compress(data) + compressor.flush()
                method = 8
            else:
                stored = data
                method = 0
            name = local_name.encode()
            head = struct.pack("<IHHHHHIIIHH", 0x04034B50, 20, 0, method, 0, 0x21,
                               zlib.crc32(data) & 0xFFFFFFFF, len(stored), len(data),
                               len(name), 0)
            out.write(head)
            out.write(name)
            out.write(stored)
            records.append((central_name.encode(), stored, data, mode, method, at))
            offsets.append(at)
            at += len(head) + len(name) + len(stored)
        directory_at = at
        for name, stored, data, mode, method, header_at in records:
            out.write(struct.pack("<IHHHHHHIIIHHHHHII", 0x02014B50, (3 << 8) | 20, 20, 0, method, 0, 0x21,
                                  zlib.crc32(data) & 0xFFFFFFFF, len(stored), len(data),
                                  len(name), 0, 0, 0, 0, mode << 16, header_at))
            out.write(name)
        directory_size = out.tell() - directory_at
        out.write(struct.pack("<IHHHHIIH", 0x06054B50, 0, 0, len(records), len(records),
                              directory_size, directory_at, 0))
    return offsets


def _ipa(directory, mismatch_executable=False):
    """An IPA with a mismatched regular file and a mismatched symlink; repair needed."""
    path = str(Path(directory) / "Game.ipa")
    entries = [
        ("Payload/Game.app/Info.plist", "Payload/Game.app/Info.plist", _info_plist(), 0o100644, False),
        ("Payload/Game.app/Game",
         "Payload/Game.app/tmp.Game" if mismatch_executable else "Payload/Game.app/Game",
         _thin_arm(), 0o100644, False),
        ("Payload/Game.app/Default-Portrait~ipad.png", "Payload/Game.app/OpenFeint.northamerica.norm",
         b"\x89PNG-not-really" + b"portrait" * 64, 0o100644, True),
        ("Payload/Game.app/of.alias", "Payload/Game.app/elsewhere.tmp",
         b"Default-Portrait~ipad.png", 0o120777, False),
    ]
    return path, _build(path, entries)


class NameMismatchTests(unittest.TestCase):
    def test_inspect_accepts_what_plain_zipfile_refuses(self):
        with tempfile.TemporaryDirectory() as directory:
            path, _ = _ipa(directory)
            metadata = inspect(path, TARGET)
            self.assertEqual(metadata["bundle_id"], "com.example.game")
            self.assertEqual(metadata["executable"], "Payload/Game.app/Game")
            self.assertTrue(metadata["repair"])
            with zipfile.ZipFile(path) as archive:
                entry = archive.getinfo("Payload/Game.app/Default-Portrait~ipad.png")
                with self.assertRaises(zipfile.BadZipFile):
                    archive.open(entry)   # the mismatch plain zipfile rejects

    def test_prepare_repairs_and_normalizes_the_names(self):
        with tempfile.TemporaryDirectory() as directory:
            source, _ = _ipa(directory)
            destination = str(Path(directory) / "prepared.ipa")
            metadata = prepare(source, destination, TARGET)
            self.assertFalse(metadata["repair"])   # the executable mode is fixed in the copy
            with zipfile.ZipFile(destination) as archive:
                self.assertEqual(sorted(archive.namelist()), [
                    "Payload/Game.app/Default-Portrait~ipad.png",
                    "Payload/Game.app/Game",
                    "Payload/Game.app/Info.plist",
                    "Payload/Game.app/of.alias",
                ])
                for name in archive.namelist():   # plain reads: every name now agrees
                    archive.read(name)
                self.assertEqual(archive.read("Payload/Game.app/Default-Portrait~ipad.png"),
                                 b"\x89PNG-not-really" + b"portrait" * 64)
                self.assertEqual(archive.read("Payload/Game.app/of.alias"),
                                 b"Default-Portrait~ipad.png")
                mode = archive.getinfo("Payload/Game.app/Game").external_attr >> 16
                self.assertTrue(stat.S_ISREG(mode) and mode & 0o777 == 0o755)

    def test_mismatched_executable_is_still_validated(self):
        with tempfile.TemporaryDirectory() as directory:
            path, _ = _ipa(directory, mismatch_executable=True)
            metadata = inspect(path, TARGET)
            self.assertEqual(metadata["executable"], "Payload/Game.app/Game")
            self.assertTrue(metadata["repair"])
            destination = str(Path(directory) / "prepared.ipa")
            checked = prepare(path, destination, TARGET)
            self.assertEqual(checked["bundle_id"], metadata["bundle_id"])

    def test_a_broken_local_header_is_still_refused(self):
        with tempfile.TemporaryDirectory() as directory:
            path, offsets = _ipa(directory)
            with open(path, "r+b") as handle:
                handle.seek(offsets[0])       # the Info.plist member's local header
                handle.write(b"PK\x00\x00")
            with self.assertRaises(InstallError):
                inspect(path, TARGET)

    def test_duplicate_central_names_are_still_refused(self):
        with tempfile.TemporaryDirectory() as directory:
            path = str(Path(directory) / "twice.ipa")
            _build(path, [
                ("Payload/Game.app/Info.plist", "Payload/Game.app/Info.plist", _info_plist(), 0o100644, False),
                ("Payload/Game.app/Game", "Payload/Game.app/Game", _thin_arm(), 0o100644, False),
                ("Payload/Game.app/Game", "Payload/Game.app/Game", _thin_arm(), 0o100644, False),
            ])
            with self.assertRaises(InstallError):
                inspect(path, TARGET)


if __name__ == "__main__":
    unittest.main()
