#!/usr/bin/env python3
"""Regenerate pinned Unicode character properties; Python 3.9+, standard library only."""

import argparse
import hashlib
from pathlib import Path
from string import Template
from urllib.request import urlopen

UNICODE_VERSION = "17.0.0"
SOURCE_URL = f"https://www.unicode.org/Public/{UNICODE_VERSION}/ucd/UnicodeData.txt"
SOURCE_SHA256 = "2e1efc1dcb59c575eedf5ccae60f95229f706ee6d031835247d843c11d96470c"

LICENSE = """/*
 * UNICODE LICENSE V3
 *
 * COPYRIGHT AND PERMISSION NOTICE
 *
 * Copyright © 1991-2026 Unicode, Inc.
 *
 * NOTICE TO USER: Carefully read the following legal agreement. BY
 * DOWNLOADING, INSTALLING, COPYING OR OTHERWISE USING DATA FILES, AND/OR
 * SOFTWARE, YOU UNEQUIVOCALLY ACCEPT, AND AGREE TO BE BOUND BY, ALL OF THE
 * TERMS AND CONDITIONS OF THIS AGREEMENT. IF YOU DO NOT AGREE, DO NOT
 * DOWNLOAD, INSTALL, COPY, DISTRIBUTE OR USE THE DATA FILES OR SOFTWARE.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a
 * copy of data files and any associated documentation (the "Data Files") or
 * software and any associated documentation (the "Software") to deal in the
 * Data Files or Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, and/or sell
 * copies of the Data Files or Software, and to permit persons to whom the
 * Data Files or Software are furnished to do so, provided that either (a)
 * this copyright and permission notice appear with all copies of the Data
 * Files or Software, or (b) this copyright and permission notice appear in
 * associated Documentation.
 *
 * THE DATA FILES AND SOFTWARE ARE PROVIDED "AS IS", WITHOUT WARRANTY OF ANY
 * KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
 * MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT OF
 * THIRD PARTY RIGHTS.
 *
 * IN NO EVENT SHALL THE COPYRIGHT HOLDER OR HOLDERS INCLUDED IN THIS NOTICE
 * BE LIABLE FOR ANY CLAIM, OR ANY SPECIAL INDIRECT OR CONSEQUENTIAL DAMAGES,
 * OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS,
 * WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION,
 * ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THE DATA
 * FILES OR SOFTWARE.
 *
 * Except as contained in this notice, the name of a copyright holder shall
 * not be used in advertising or otherwise to promote the sale, use or other
 * dealings in these Data Files or Software without prior written
 * authorization of the copyright holder.
 */

"""

HELPERS = Template("""/**
 * Pinned Unicode $display_version character property helpers for Ruby-style string inspect output.
 *
 * Classification uses the complete Unicode $display_version assigned ranges, independently of the runtime JDK's
 * Unicode database. Ranges include every general category except Cn, expanding UCD First/Last
 * records and merging adjacent entries. Surrogate code points are assigned (Cs); string inspection
 * separately escapes unpaired UTF-16 surrogates.
 *
 * Source: $source_url
 */
internal fun isNoncharacter(codePoint: Int): Boolean =
    codePoint in 0xFDD0..0xFDEF || ((codePoint and 0xFFFE) == 0xFFFE && codePoint <= 0x10FFFF)

internal fun isAssignedInUnicode${major}(codePoint: Int): Boolean {
    val ranges = UNICODE${major}_ASSIGNED_RANGES
    var lo = 0
    var hi = (ranges.size ushr 1) - 1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val start = ranges[mid shl 1]
        val end = ranges[(mid shl 1) + 1]
        when {
            codePoint < start -> hi = mid - 1
            codePoint > end -> lo = mid + 1
            else -> return true
        }
    }
    return false
}

private val UNICODE${major}_ASSIGNED_RANGES =
    intArrayOf(
""")


def assigned_ranges(source: bytes) -> list[tuple[int, int]]:
    """Include every category except Cn, expanding First/Last and merging adjacent ranges."""
    ranges = []
    first = None
    first_category = None
    for line in source.decode("utf-8").splitlines():
        cp_text, name, category, _ = line.split(";", 3)
        cp = int(cp_text, 16)
        if name.endswith(", First>"):
            if first is not None:
                raise ValueError("Unclosed UCD First/Last range")
            first, first_category = cp, category
            continue
        if name.endswith(", Last>"):
            if first is None or first_category != category:
                raise ValueError("Invalid UCD First/Last range")
            start, first = first, None
        else:
            if first is not None:
                raise ValueError("Unclosed UCD First/Last range")
            start = cp
        if not 0 <= start <= cp < 0x110000:
            raise ValueError("Invalid UCD code point range")
        if category == "Cn":
            continue
        if ranges and start <= ranges[-1][1]:
            raise ValueError("Overlapping or unsorted UCD records")
        if ranges and start == ranges[-1][1] + 1:
            ranges[-1] = (ranges[-1][0], cp)
        else:
            ranges.append((start, cp))
    if first is not None:
        raise ValueError("Unclosed UCD First/Last range")
    return ranges


def render(ranges: list[tuple[int, int]]) -> bytes:
    major = UNICODE_VERSION.split(".")[0]
    header = (
        "package com.m0n5t3r.boss.liquid.internal.runtime\n\n"
        "// Generated by scripts/generate_unicode.py. DO NOT EDIT.\n"
        f"// Unicode version: {UNICODE_VERSION}\n"
        f"// Source: {SOURCE_URL}\n"
        f"// Source SHA-256: {SOURCE_SHA256}\n"
        "// Regenerate: uv run --no-project python scripts/generate_unicode.py\n\n"
    )
    helpers = HELPERS.substitute(
        major=major,
        display_version=UNICODE_VERSION.rsplit(".", 1)[0],
        source_url=SOURCE_URL,
    )
    endpoints = "".join(f"        0x{cp:X},\n" for bounds in ranges for cp in bounds)
    return (header + LICENSE + helpers + endpoints + "    )\n").encode("utf-8")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify without rewriting the generated file")
    parser.add_argument("--input", type=Path, help="use a local UnicodeData.txt; the pinned SHA-256 is still required")
    args = parser.parse_args()
    try:
        if args.input is not None:
            source = args.input.read_bytes()
        else:
            with urlopen(SOURCE_URL, timeout=30) as response:
                source = response.read()
        checksum = hashlib.sha256(source).hexdigest()
        if checksum != SOURCE_SHA256:
            raise ValueError(
                f"Unicode {UNICODE_VERSION} source SHA-256 mismatch: "
                f"expected {SOURCE_SHA256}, got {checksum}"
            )
        ranges = assigned_ranges(source)
        generated = render(ranges)
        major = UNICODE_VERSION.split(".")[0]
        output = Path(f"src/main/kotlin/com/m0n5t3r/boss/liquid/internal/runtime/Unicode{major}.kt")
        if args.check:
            if output.read_bytes() != generated:
                raise ValueError(f"{output} is out of date; run uv run --no-project python scripts/generate_unicode.py")
            print(f"Verified reproducible {output}")
        else:
            output.write_bytes(generated)
            print(f"Generated {output}")
        count = sum(end - start + 1 for start, end in ranges)
        print(f"Unicode {UNICODE_VERSION}: {len(ranges)} ranges, {count} assigned code points")
        print(f"Source SHA-256: {checksum}")
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
