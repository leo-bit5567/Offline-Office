#!/usr/bin/env python3
"""Create two synthetic ONB1 pages straddling the native committed-ink cache threshold."""
import argparse
import hashlib
import struct
import zlib
from pathlib import Path


def make(total):
    assert total in (49_999, 50_001)
    title = b"Synthetic dense ink benchmark"
    raw = bytearray(struct.pack(">II", 0x4F4E4231, len(title)) + title)
    raw += struct.pack(">III", 1, 0, 200)  # one page, empty note, 200 strokes
    for i in range(200):
        count = 250 if i < 199 else total - 199 * 250
        raw += struct.pack(">IfI", 0xFF172335, 0.0015, count)
        # Strokes in a 20x10 grid, leaving bottom 20% clear for the measured ink trace.
        # The two pages have identical points except for two additional samples in the last stroke.
        for j in range(count):
            x = 0.025 + (i % 20) * 0.047 + (j % 251) * 0.00014
            y = 0.025 + (i // 20) * 0.073 + ((j % 11) - 5) * 0.0014
            pressure = 0.2 + (j % 19) * (0.7 / 18)
            assert 0 <= x <= 1 and 0 <= y <= 1 and 0 <= pressure <= 1
            raw += struct.pack(">fff", x, y, pressure)
    return bytes(raw) + struct.pack(">I", zlib.crc32(raw) & 0xFFFFFFFF)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("output", type=Path)
    args = p.parse_args()
    args.output.mkdir(parents=True, exist_ok=False)
    for n in (49_999, 50_001):
        data = make(n)
        assert data == make(n)
        out = args.output / f"dense-{n}.onb"
        out.write_bytes(data)
        print(out.name, len(data), hashlib.sha256(data).hexdigest())


if __name__ == "__main__":
    main()
