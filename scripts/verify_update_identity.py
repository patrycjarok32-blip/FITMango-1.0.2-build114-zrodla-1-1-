#!/usr/bin/env python3
"""Validate identity of the actual APK using verified apksigner/aapt output."""
import argparse
import re
from pathlib import Path

PACKAGE = "com.example"
MAX_VERSION = 2_100_000_000


def normalize_cert(value):
    cert = re.sub(r"[\s:]+", "", value).lower()
    if not re.fullmatch(r"[0-9a-f]{64}", cert):
        raise ValueError("Expected one valid SHA-256 signing certificate fingerprint.")
    return cert


def parse_identity(signature, badging):
    entries = re.findall(
        r"^Signer #(\d+) certificate SHA-256 digest:\s*([0-9a-fA-F:]+)\s*$",
        signature, re.M,
    )
    if len(entries) != 1 or entries[0][0] != "1":
        raise ValueError("Exactly one APK signing certificate must be verified.")
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)'", badging, re.M)
    if not package:
        raise ValueError("Unable to read APK package name and versionCode.")
    if package[1] != PACKAGE:
        raise ValueError("APK package differs from FITMango.")
    version = int(package[2])
    if not 0 < version <= MAX_VERSION:
        raise ValueError("Invalid Android versionCode.")
    return package[1], version, normalize_cert(entries[0][1])


def verify_update(signature, badging, expected_cert, expected_version, installed_version):
    package, version, cert = parse_identity(signature, badging)
    if cert != normalize_cert(expected_cert):
        raise ValueError("APK signer does not match the configured installed FITMango certificate.")
    if version != expected_version or not (0 < installed_version < version):
        raise ValueError("APK versionCode must be the expected value and greater than the installed version.")
    return package, version, cert


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--signature", required=True, type=Path)
    parser.add_argument("--badging", required=True, type=Path)
    parser.add_argument("--test-only", action="store_true")
    parser.add_argument("--expected-cert", default="")
    parser.add_argument("--expected-version", type=int, default=0)
    parser.add_argument("--installed-version", type=int, default=0)
    args = parser.parse_args()
    signature = args.signature.read_text(encoding="utf-8")
    badging = args.badging.read_text(encoding="utf-8")
    try:
        if args.test_only:
            package, version, cert = parse_identity(signature, badging)
            print("**Test-only debug APK. Do not uninstall your current FITMango to install it.**")
        else:
            package, version, cert = verify_update(signature, badging, args.expected_cert,
                                                   args.expected_version, args.installed_version)
            print("**Signed update APK matches the configured installed identity.**")
        print(f"- Package: `{package}`\n- versionCode: `{version}`\n- Certificate SHA-256: `{cert}`")
    except ValueError as error:
        parser.exit(1, f"APK update verification failed: {error}\n")


if __name__ == "__main__":
    main()
