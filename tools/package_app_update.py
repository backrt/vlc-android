#!/usr/bin/env python3
"""Package or verify a VLC Community Android TV update from actual signed APKs."""

import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
from pathlib import Path

PACKAGE = "org.videolan.vlc.community"
PREFIX = "https://github.com/backrt/vlc-android/releases/download/"
MANIFEST_PATH = Path("vlc-tv/config.json")
VALID_ABIS = ("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
HASH = re.compile(r"[0-9a-fA-F]{64}")
TAG = re.compile(r"vlc-tv-v[0-9A-Za-z][0-9A-Za-z._+-]{0,79}-vc[1-9][0-9]{0,9}")
VERSION = re.compile(r"[0-9A-Za-z][0-9A-Za-z._+ -]{0,79}")
MAX_APK = 256 * 1024 * 1024
PROXY_PREFIX = re.compile(r"https://([A-Za-z0-9.-]+)(/[A-Za-z0-9._~+/-]*)?")
DNS_LABEL = re.compile(r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
PRIVATE_DNS_SUFFIXES = {"localhost", "local", "localdomain", "internal", "lan", "home", "arpa", "onion"}


def normalize_mirror_prefix(value):
    match = PROXY_PREFIX.fullmatch(value) if isinstance(value, str) and len(value) <= 2048 else None
    if not match:
        raise ValueError("Mirror prefix must be an HTTPS directory without a port, credentials, query or fragment")
    host = match[1].lower()
    labels = host.split(".")
    if len(host) > 253 or len(labels) < 2 or any(not DNS_LABEL.fullmatch(label) for label in labels) or (
        labels[-1][0] not in "abcdefghijklmnopqrstuvwxyz" or labels[-1] in PRIVATE_DNS_SUFFIXES
    ):
        raise ValueError("Mirror prefix must use a public DNS name")
    path = match[2] or ""
    if "//" in path or any(part in (".", "..") for part in path.split("/")):
        raise ValueError("Invalid mirror prefix directory")
    return f"https://{host}{path.rstrip('/')}/"


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def sdk_tools(sdk, version=None):
    root = Path(sdk) / "build-tools"
    suffix = ".exe" if os.name == "nt" else ""
    signer = "apksigner.bat" if os.name == "nt" else "apksigner"
    candidates = [root / version] if version else sorted(
        (entry for entry in root.iterdir() if re.fullmatch(r"[0-9]+(?:\.[0-9]+){2}", entry.name)),
        key=lambda entry: tuple(map(int, entry.name.split("."))), reverse=True,
    )
    for folder in candidates:
        paths = (folder / ("aapt" + suffix), folder / signer)
        if all(path.is_file() for path in paths):
            return paths
    raise ValueError("Android SDK build-tools with aapt and apksigner are required")


def verified_signer_sha256(output, debug=False):
    signer_label = r"(?:Signer #\d+ |V[1-4](?:\.\d+)? Signer: )"
    certificates = {
        digest.lower()
        for digest in re.findall(r"^" + signer_label + r"certificate SHA-256 digest: ([a-fA-F0-9]{64})$", output, re.M)
    }
    if len(certificates) != 1 or not re.search(r"^Number of signers: 1$", output, re.M):
        raise ValueError("Exactly one verified APK signer is required")
    if not debug and re.search(r"^" + signer_label + r"certificate DN:.*\bCN=Android Debug\b", output, re.M):
        raise ValueError("Android debug signing certificate cannot be published")
    return next(iter(certificates))


def inspect(apk, tools, debug=False):
    if not apk.is_file() or not 0 < apk.stat().st_size <= MAX_APK:
        raise ValueError(f"Invalid APK size or path: {apk}")
    aapt, apksigner = tools

    def run(*args):
        return subprocess.check_output([str(arg) for arg in args], stderr=subprocess.STDOUT, text=True)

    badging = run(aapt, "dump", "badging", apk)
    package = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'(.*)$", badging, re.M)
    sdk = re.search(r"^sdkVersion:'([0-9]+)'$", badging, re.M)
    xml = run(aapt, "dump", "xmltree", apk, "AndroidManifest.xml")
    expected = f"{PACKAGE}.debug" if debug else PACKAGE
    if not (package and sdk) or package[1] != expected or re.search(r"\bsplit='[^']+'", package[4]):
        raise ValueError(f"Expected a standalone APK for {expected}: {apk}")
    if re.search(r"^\s*A: android:versionCodeMajor[^\n]*0x[1-9a-fA-F][0-9a-fA-F]*\s*$", xml, re.M):
        raise ValueError("versionCodeMajor is unsupported by this update manifest")
    debuggable = "application-debuggable" in badging or bool(re.search(r"android:debuggable.*0xffffffff", xml))
    if debuggable != debug:
        raise ValueError("APK debuggable flag does not match the requested release mode")
    verified = run(apksigner, "verify", "--verbose", "--print-certs", apk)
    signer = verified_signer_sha256(verified, debug)
    native = re.search(r"^native-code: (.+)$", badging, re.M)
    return {
        "packageName": package[1], "versionCode": int(package[2]), "versionName": package[3],
        "minSdk": int(sdk[1]), "signingCertificateSha256": signer,
        "sizeBytes": apk.stat().st_size, "sha256": sha256(apk),
        "nativeAbis": set(re.findall(r"'([^']+)'", native[1])) if native else set(),
    }


def assemble(inputs, tools, *, notes=None, force=False, minimum=0, debug=False, signer=None, mirror_prefixes=None):
    if not inputs or any(abi is not None and abi not in VALID_ABIS for abi in inputs):
        raise ValueError("Provide at least one APK and use a supported Android ABI")
    mirrors = None if mirror_prefixes is None else list(dict.fromkeys(map(normalize_mirror_prefix, mirror_prefixes)))
    metadata = {abi: inspect(path, tools, debug) for abi, path in inputs.items()}
    common = next(iter(metadata.values()))
    version_name = common["versionName"]
    if not VERSION.fullmatch(version_name) or version_name != version_name.strip():
        raise ValueError("Invalid APK versionName")
    cert = common["signingCertificateSha256"]
    if signer is not None and (not HASH.fullmatch(signer) or cert != signer.lower()):
        raise ValueError("APK signer does not match the expected release certificate")
    for abi, value in metadata.items():
        if any(value[key] != common[key] for key in ("versionName", "packageName", "signingCertificateSha256")):
            raise ValueError("All APKs must have the same package, version name and signer")
        if abi and value["nativeAbis"] != {abi}:
            raise ValueError(f"APK native libraries do not match {abi}")
        if abi is None and len(value["nativeAbis"]) == 1:
            raise ValueError("Use --abi for a single-architecture APK")
        if not 1 <= value["versionCode"] <= 2_147_483_647 or not 23 <= value["minSdk"] <= 2_147_483_647:
            raise ValueError("Invalid APK versionCode or minSdk")
    if type(minimum) is not int or not 0 <= minimum <= min(value["versionCode"] for value in metadata.values()):
        raise ValueError("Invalid minSupportedVersionCode")
    if notes is not None and (not isinstance(notes, str) or len(notes.encode("utf-16-le")) // 2 > 4000 or any(
        (ord(char) < 32 or 127 <= ord(char) <= 159) and char not in "\n\r\t"
        or "\u202a" <= char <= "\u202e" or "\u2066" <= char <= "\u2069" for char in notes
    )):
        raise ValueError("Invalid release notes")

    slug = re.sub(r" +", "-", version_name)
    tag = f"vlc-tv-v{slug}-vc{max(item['versionCode'] for item in metadata.values())}"
    assets = {}

    def artifact(abi, info):
        suffix = f"-{abi}" if abi else ""
        name = f"vlc-tv-{slug}{suffix}.apk"
        assets[name] = (inputs[abi], info["sha256"])
        return {
            "url": f"{PREFIX}{tag}/{name}", "sha256": info["sha256"], "sizeBytes": info["sizeBytes"],
            "versionCode": info["versionCode"], "minSdk": info["minSdk"],
        }

    fallback = metadata.get(None) or max(metadata.values(), key=lambda value: value["versionCode"])
    config = {
        "packageName": common["packageName"], "versionName": version_name, "versionCode": fallback["versionCode"],
        "minSdk": fallback["minSdk"], "signingCertificateSha256": cert,
        "forceUpdate": force, "minSupportedVersionCode": minimum,
    }
    if None in metadata:
        config.update(artifact(None, metadata[None]))
    variants = {abi: artifact(abi, info) for abi, info in sorted(metadata.items(), key=lambda item: item[0] or "") if abi}
    if variants:
        config["abis"] = variants
    if notes is not None:
        config["releaseNotes"] = notes
    if mirrors is not None:
        config["mirrorPrefixes"] = mirrors
    return tag, config, assets


def write_json(path, value):
    with path.open("x", encoding="utf-8") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write("\n")


def write_package(out, tag, config, assets):
    config_path = out / "update-manifest" / MANIFEST_PATH
    release = out / "release-assets" / tag
    if config_path.exists() or release.exists():
        raise ValueError("Choose a new output directory")
    release.mkdir(parents=True)
    for name, (apk, expected) in assets.items():
        target = release / name
        shutil.copyfile(apk, target)
        if sha256(target) != expected:
            raise ValueError("APK changed while packaging")
    write_json(release / "asset.json", {name: info[1] for name, info in assets.items()})
    config_path.parent.mkdir(parents=True, exist_ok=True)
    write_json(config_path, config)


def verify_stage(root, tag, tools, signer):
    if not TAG.fullmatch(tag) or not signer or not HASH.fullmatch(signer):
        raise ValueError("Invalid release tag or missing expected production signer")
    config = json.loads((root / "config.json").read_text(encoding="utf-8"))
    pinned = json.loads((root / "asset.json").read_text(encoding="utf-8"))
    if type(config.get("forceUpdate")) is not bool:
        raise ValueError("Invalid staged forceUpdate")
    mirrors = config.get("mirrorPrefixes")
    if "mirrorPrefixes" in config and not isinstance(mirrors, list):
        raise ValueError("Invalid staged mirrorPrefixes list")
    inputs = {}
    base = PREFIX + tag + "/"
    candidates = ({None: config} if "url" in config else {})
    candidates.update(config.get("abis", {}))
    for abi, entry in candidates.items():
        url = entry["url"]
        filename = url.removeprefix(base)
        if not url.startswith(base) or not re.fullmatch(r"vlc-tv-[0-9A-Za-z._+-]+\.apk", filename):
            raise ValueError("Invalid staged APK URL")
        path = root / filename
        if path.is_symlink():
            raise ValueError("Staged APK must be a regular file")
        inputs[abi] = path
    actual_tag, actual, assets = assemble(inputs, tools, notes=config.get("releaseNotes"),
        force=config["forceUpdate"], minimum=config["minSupportedVersionCode"], signer=signer, mirror_prefixes=mirrors)
    if actual_tag != tag or actual != config or pinned != {name: info[1] for name, info in assets.items()}:
        raise ValueError("Staged APK metadata or SHA-256 does not match the release manifest")
    if {path.name for path in root.glob("*.apk")} != set(assets):
        raise ValueError("Unexpected staged APK files")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", default=os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT"))
    parser.add_argument("--build-tools")
    parser.add_argument("--apk", type=Path, help="Universal APK or the file for a single --abi")
    parser.add_argument("--abi", action="append", default=[], metavar="ABI[=APK]")
    parser.add_argument("--out", type=Path, default=Path("work/vlc-tv/github"))
    parser.add_argument("--notes")
    parser.add_argument("--mirror-prefix", action="append", help="HTTPS proxy directory, repeat for multiple mirrors")
    parser.add_argument("--force-update", action="store_true")
    parser.add_argument("--min-supported-version-code", type=int, default=0)
    parser.add_argument("--signer-sha256")
    parser.add_argument("--debug", action="store_true", help="Package a debug APK for loopback testing")
    parser.add_argument("--verify-stage", type=Path)
    parser.add_argument("--tag")
    args = parser.parse_args()
    if not args.sdk:
        parser.error("Set ANDROID_HOME or pass --sdk")
    try:
        tools = sdk_tools(args.sdk, args.build_tools)
        if args.verify_stage:
            verify_stage(args.verify_stage, args.tag or "", tools, args.signer_sha256)
            print(f"Verified signed release assets for {args.tag}")
            return
        inputs = {None: args.apk} if args.apk else {}
        for spec in args.abi:
            abi, equals, path = spec.partition("=")
            if abi in inputs:
                raise ValueError(f"Duplicate ABI: {abi}")
            if equals and path:
                inputs[abi] = Path(path)
            elif not equals and None in inputs:
                inputs[abi] = inputs.pop(None)
            else:
                raise ValueError("Use --abi ABI=APK or pair --abi ABI with --apk")
        tag, config, assets = assemble(inputs, tools, notes=args.notes, force=args.force_update,
            minimum=args.min_supported_version_code, debug=args.debug, signer=args.signer_sha256, mirror_prefixes=args.mirror_prefix)
        write_package(args.out, tag, config, assets)
        print(f"Packaged {tag} in {args.out}")
    except (OSError, ValueError, KeyError, TypeError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
