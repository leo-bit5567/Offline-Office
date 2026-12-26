#!/usr/bin/env python3
"""Fail-closed signed-APK notebook canvas resource preflight (Linux QA only).

Call only after existing signed APK/package checks, under qa_bounded 30.
APK identity proof here complements, never replaces, native View/AX gates.
"""
import hashlib
import os
from pathlib import Path
import re
import stat
import subprocess
import sys

# Exact aapt2 extracted from the existing reviewed Build Tools 36.0.0
# archive (SHA256 5d9ac77fb6ff43d9da518a337b4fcf8f9097113df531d99ccefe80ef7ce8250b).
AAPT2_SHA = "1a6a396b9cd071f7040071fdd108718cb98c3c9f4960044f373b288993d19eb7"
PACKAGE = "org.example.officeshell.office.qa"
ENTRY = "notebook_ink_canvas"
MAX_DUMP = 8 * 1024 * 1024
MAX_APK = 128 * 1024 * 1024
MAX_TOOL = 16 * 1024 * 1024
PACKAGE_LINE = re.compile(r"Package name=([A-Za-z0-9_.]+) id=([0-9a-f]{2})")
TYPE_LINE = re.compile(r"  type ([A-Za-z0-9_]+|\^attr-private) id=([0-9a-f]{2}) entryCount=([0-9]{1,5})")
RESOURCE_LINE = re.compile(r"    resource 0x([0-9a-f]{8}) ([A-Za-z0-9_]+|\^attr-private)/([A-Za-z0-9_.$-]+)(?: PUBLIC)?")

def need(ok):
    if not ok:
        raise ValueError("Notebook canvas resource preflight refused")

def parse(raw):
    # Exact SDK aapt2 dump resources --no-values grammar, not a substring grep.
    need(type(raw) is bytes and 0 < len(raw) <= MAX_DUMP and raw.endswith(b"\n"))
    rows = raw.decode("ascii").split("\n")
    need(len(rows) >= 5 and rows[0] == "Binary APK" and rows[-1] == "")
    pkg = PACKAGE_LINE.fullmatch(rows[1])
    need(pkg is not None and pkg.groups() == (PACKAGE, "7f"))
    types, type_names, resource_ids = set(), set(), set()
    type_name = None
    type_id = expected = count = found = id_types = 0
    for row in rows[2:-1]:
        need(0 < len(row) <= 4096)
        typ = TYPE_LINE.fullmatch(row)
        if typ:
            if type_name is not None:
                need(count == expected)
            type_name, hex_id, decimal_count = typ.groups()
            type_id, expected = int(hex_id, 16), int(decimal_count)
            need(0 < type_id <= 255 and type_id not in types and type_name not in type_names and 0 < expected <= 65536)
            types.add(type_id)
            type_names.add(type_name)
            count = 0
            if type_name == "id":
                id_types += 1
            continue
        res = RESOURCE_LINE.fullmatch(row)
        need(res is not None and type_name is not None)
        hex_id, name, entry = res.groups()
        rid = int(hex_id, 16)
        need(rid != 0 and rid >> 24 == 0x7f and (rid >> 16) & 0xff == type_id)
        need(name == type_name and rid not in resource_ids)
        resource_ids.add(rid)
        count += 1
        need(count <= expected)
        if entry == ENTRY:
            need(name == "id")
            found += 1
    need(type_name is not None and count == expected and id_types == 1 and found == 1)

def identity(s):
    return (s.st_dev, s.st_ino, s.st_mode, s.st_nlink, s.st_size,
            s.st_mtime_ns, s.st_ctime_ns)

def same(path, fd, initial):
    need(identity(os.fstat(fd)) == initial and identity(path.lstat()) == initial)

def open_regular(path, cap):
    need(path.is_absolute() and not any(p.is_symlink() for p in path.parents))
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK | os.O_CLOEXEC)
    try:
        s = os.fstat(fd)
        need(stat.S_ISREG(s.st_mode) and s.st_nlink == 1 and 0 < s.st_size <= cap)
        initial = identity(s)
        same(path, fd, initial)
        return fd, initial
    except BaseException:
        os.close(fd)
        raise

def digest(fd, initial):
    os.lseek(fd, 0, os.SEEK_SET)
    h = hashlib.sha256()
    # Exact regular-file size is bounded above before and after this read.
    need(identity(os.fstat(fd)) == initial)
    left = initial[4]
    while left:
        data = os.read(fd, min(left, 1024 * 1024))
        need(bool(data))
        h.update(data)
        left -= len(data)
    need(os.read(fd, 1) == b"")
    return h.hexdigest()

def dump(tool_fd, apk_fd):
    # Same open regular files checked by hash, never a re-resolved APK path.
    # Inherit the runner's owned process group; outer qa_bounded 30 handles
    # blocking I/O/cancellation. No stderr or resource data is ever emitted.
    tool = f"/proc/self/fd/{tool_fd}"
    apk = f"/proc/self/fd/{apk_fd}"
    with subprocess.Popen([tool, "dump", "resources", "--no-values", apk],
                          stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                          stderr=subprocess.DEVNULL, pass_fds=(tool_fd, apk_fd)) as proc:
        raw = proc.stdout.read(MAX_DUMP + 1)
        if len(raw) > MAX_DUMP:
            proc.kill()
            proc.wait()
            need(False)
        need(proc.wait() == 0)
        return raw

def verify(tool, apk, expected_sha):
    need(re.fullmatch(r"[0-9a-f]{64}", expected_sha) is not None)
    tool_fd, tool_initial = open_regular(tool, MAX_TOOL)
    try:
        apk_fd, apk_initial = open_regular(apk, MAX_APK)
        try:
            need(digest(tool_fd, tool_initial) == AAPT2_SHA and digest(apk_fd, apk_initial) == expected_sha)
            same(tool, tool_fd, tool_initial)
            same(apk, apk_fd, apk_initial)
            parse(dump(tool_fd, apk_fd))
            need(digest(apk_fd, apk_initial) == expected_sha and digest(tool_fd, tool_initial) == AAPT2_SHA)
            same(apk, apk_fd, apk_initial)
            same(tool, tool_fd, tool_initial)
        finally:
            os.close(apk_fd)
    finally:
        os.close(tool_fd)

if __name__ == "__main__":
    try:
        need(len(sys.argv) == 4)
        verify(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3])
    except (OSError, ValueError, TypeError, subprocess.SubprocessError, RuntimeError):
        sys.exit("Notebook canvas resource preflight refused")
    print("Notebook canvas resource preflight verified")
