"""Exercise release packaging with disposable, actually signed Android APKs."""

import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

if __package__:
    from .package_app_update import (
        MANIFEST_PATH, PREFIX, assemble, inspect, normalize_mirror_prefix, sdk_tools,
        verified_signer_sha256, verify_stage, write_package,
    )
else:
    from package_app_update import (
        MANIFEST_PATH, PREFIX, assemble, inspect, normalize_mirror_prefix, sdk_tools,
        verified_signer_sha256, verify_stage, write_package,
    )


class ApksignerOutputTest(unittest.TestCase):
    def test_legacy_signer_certificate_digest(self):
        digest = "ab" * 32
        output = f"Number of signers: 1\nSigner #1 certificate SHA-256 digest: {digest}\n"
        self.assertEqual(digest, verified_signer_sha256(output))

    def test_v2_certificate_digest_ignores_public_key_digest(self):
        digest = "ab" * 32
        output = (
            f"Number of signers: 1\nV2 Signer: certificate SHA-256 digest: {digest}\n"
            f"V2 Signer: public key SHA-256 digest: {'cd' * 32}\n"
        )
        self.assertEqual(digest, verified_signer_sha256(output))
        with self.assertRaisesRegex(ValueError, "Exactly one verified APK signer"):
            verified_signer_sha256(output.replace("certificate SHA-256", "public key SHA-256"))

    def test_duplicate_certificate_across_schemes_is_counted_once(self):
        digest = "ab" * 32
        output = f"Number of signers: 1\nV1 Signer: certificate SHA-256 digest: {digest.upper()}\n"
        for scheme in ("V2", "V3", "V3.0", "V3.1", "V4"):
            output += f"{scheme} Signer: certificate SHA-256 digest: {digest}\n"
        self.assertEqual(digest, verified_signer_sha256(output))

    def test_rejects_distinct_certs_and_multiple_reported_signers(self):
        certs = (
            f"V1 Signer: certificate SHA-256 digest: {'ab' * 32}\n"
            f"V2 Signer: certificate SHA-256 digest: {'cd' * 32}\n"
        )
        for output in (
            "Number of signers: 1\n" + certs,
            "Number of signers: 2\n" + certs.replace("cd" * 32, "ab" * 32),
        ):
            with self.subTest(output=output), self.assertRaisesRegex(ValueError, "Exactly one verified APK signer"):
                verified_signer_sha256(output)

    def test_v2_debug_certificate_still_rejected_for_release(self):
        digest = "ab" * 32
        output = (
            "Number of signers: 1\nV2 Signer: certificate DN: CN=Android Debug, O=Android, C=US\n"
            f"V2 Signer: certificate SHA-256 digest: {digest}\n"
        )
        with self.assertRaisesRegex(ValueError, "Android debug signing certificate"):
            verified_signer_sha256(output)
        self.assertEqual(digest, verified_signer_sha256(output, debug=True))


class MirrorPrefixTest(unittest.TestCase):
    def test_normalizes_host_and_trailing_slash(self):
        self.assertEqual("https://gh-proxy.org/", normalize_mirror_prefix("https://GH-PROXY.ORG"))
        self.assertEqual("https://mirror.example.org/update/", normalize_mirror_prefix("https://mirror.example.org/update"))

    def test_rejects_private_literals_and_invalid_directories(self):
        for prefix in (
            123, "https://127.0.0.1/", "https://192.168.1.1/", "https://[::1]/", "https://tv.local/",
            "https://test.localhost/", "http://gh-proxy.org/", "https://gh-proxy.org:443/", "https://u@gh-proxy.org/",
            "https://gh-proxy.org/?key=1", "https://gh-proxy.org/#part", " https://gh-proxy.org/",
            "https://gh-proxy.org/../", "https://gh-proxy.org/%2e/", "https://gh-proxy.org//base/",
            "https://gh-proxy.org/https://github.com/",
        ):
            with self.subTest(prefix=prefix), self.assertRaises(ValueError):
                normalize_mirror_prefix(prefix)


class PackageAppUpdateTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
        keytool = shutil.which("keytool")
        if not sdk or not keytool:
            raise unittest.SkipTest("Android SDK and JDK are required for APK integration tests")
        cls.tools = sdk_tools(sdk)
        _, apksigner = cls.tools
        cls.aapt2 = apksigner.with_name("aapt2.exe" if os.name == "nt" else "aapt2")
        cls.android = max(Path(sdk).glob("platforms/android-*/android.jar"),
            key=lambda path: int(path.parent.name.split("-", 1)[1].split(".", 1)[0]))
        cls.fixture = tempfile.TemporaryDirectory(prefix="vlc-tv-package-test-")
        cls.addClassCleanup(cls.fixture.cleanup)
        cls.root = Path(cls.fixture.name)
        cls.keystore = cls.root / "fixture.p12"
        cls.run_tool(keytool, "-genkeypair", "-storetype", "PKCS12", "-keystore", cls.keystore,
            "-storepass", "fixture-only", "-keypass", "fixture-only", "-alias", "fixture",
            "-keyalg", "RSA", "-keysize", "2048", "-dname", "CN=VLC TV Update Test", "-validity", "2")
        cls.arm64 = cls.apk("arm64", "org.videolan.vlc.community", 10000806, ("arm64-v8a",))
        cls.armv7 = cls.apk("armv7", "org.videolan.vlc.community", 10000805, ("armeabi-v7a",))
        cls.universal = cls.apk("all", "org.videolan.vlc.community", 10000800, ("arm64-v8a", "armeabi-v7a"))
        cls.debug = cls.apk("debug", "org.videolan.vlc.community.debug", 10000806, ("arm64-v8a",), True)
        cls.signer = inspect(cls.arm64, cls.tools)["signingCertificateSha256"]

    @staticmethod
    def run_tool(*args):
        return subprocess.run([str(arg) for arg in args], check=True, capture_output=True, text=True)

    @classmethod
    def apk(cls, name, package, code, abis, debug=False):
        manifest = cls.root / f"{name}.xml"
        manifest.write_text(f"""
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{package}"
          android:versionCode="{code}" android:versionName="3.80.0 Alpha 7">
  <uses-sdk android:minSdkVersion="23" android:targetSdkVersion="36"/>
  <application android:debuggable="{str(debug).lower()}" android:label="VLC TV Test"/>
</manifest>
""", encoding="utf-8")
        raw = cls.root / f"{name}-unsigned.apk"
        cls.run_tool(cls.aapt2, "link", "-I", cls.android, "--manifest", manifest, "-o", raw)
        with zipfile.ZipFile(raw, "a") as apk:
            for abi in abis:
                apk.writestr(f"lib/{abi}/libtest.so", b"fixture")
        signed = cls.root / f"{name}.apk"
        cls.run_tool(cls.tools[1], "sign", "--ks", cls.keystore, "--ks-pass", "pass:fixture-only",
            "--key-pass", "pass:fixture-only", "--out", signed, raw)
        return signed

    def test_split_manifest_contains_each_real_apk_code_and_no_universal(self):
        tag, manifest, assets = assemble({"arm64-v8a": self.arm64, "armeabi-v7a": self.armv7}, self.tools,
            notes="播放更新\n新增功能", signer=self.signer, minimum=10000800)
        self.assertEqual("vlc-tv-v3.80.0-Alpha-7-vc10000806", tag)
        self.assertEqual("org.videolan.vlc.community", manifest["packageName"])
        self.assertNotIn("url", manifest)
        self.assertNotIn("mirrorPrefixes", manifest)
        self.assertEqual("3.80.0 Alpha 7", manifest["versionName"])
        self.assertEqual(10000806, manifest["abis"]["arm64-v8a"]["versionCode"])
        self.assertEqual(10000805, manifest["abis"]["armeabi-v7a"]["versionCode"])
        self.assertTrue(manifest["abis"]["armeabi-v7a"]["url"].startswith(PREFIX + tag + "/"))
        self.assertEqual("播放更新\n新增功能", manifest["releaseNotes"])
        self.assertEqual(2, len(assets))

    def test_universal_fallback_packages_cli_output_and_stage_verifies(self):
        with tempfile.TemporaryDirectory(dir=self.root) as temp:
            out = Path(temp)
            stage = out / "stage"
            stage.mkdir()
            script = Path(__file__).with_name("package_app_update.py")
            self.run_tool(sys.executable, script, "--apk", self.universal, "--abi", f"arm64-v8a={self.arm64}",
                "--notes", "播放更新", "--mirror-prefix", "https://GH-PROXY.ORG",
                "--mirror-prefix", "https://gh-proxy.com/", "--mirror-prefix", "https://gh-proxy.org/", "--out", out)
            config = out / "update-manifest" / MANIFEST_PATH
            manifest = json.loads(config.read_text(encoding="utf-8"))
            tag = manifest["url"].removeprefix(PREFIX).split("/")[0]
            self.assertEqual(10000800, manifest["versionCode"])
            self.assertEqual(23, manifest["minSdk"])
            self.assertEqual(self.signer, manifest["signingCertificateSha256"])
            self.assertEqual(10000806, manifest["abis"]["arm64-v8a"]["versionCode"])
            self.assertEqual(["https://gh-proxy.org/", "https://gh-proxy.com/"], manifest["mirrorPrefixes"])
            shutil.copyfile(config, stage / "config.json")
            for asset in (out / "release-assets" / tag).iterdir():
                shutil.copyfile(asset, stage / asset.name)
            verify_stage(stage, tag, self.tools, self.signer)
            with self.assertRaises(ValueError):
                verify_stage(stage, tag, self.tools, "0" * 64)
            with self.assertRaises(ValueError):
                verify_stage(stage, "another-tag", self.tools, self.signer)
            staged_config = stage / "config.json"
            for invalid in ("https://gh-proxy.org/", ["https://127.0.0.1/"], ["https://gh-proxy.org:443/"]):
                staged_config.write_text(json.dumps(dict(manifest, mirrorPrefixes=invalid)), encoding="utf-8")
                with self.assertRaisesRegex(ValueError, "mirrorPrefixes|Mirror prefix"):
                    verify_stage(stage, tag, self.tools, self.signer)
            manifest["minSdk"] += 1
            staged_config.write_text(json.dumps(manifest), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "does not match"):
                verify_stage(stage, tag, self.tools, self.signer)
            shutil.copyfile(config, staged_config)
            with (stage / "asset.json").open("w", encoding="utf-8") as stream:
                json.dump({}, stream)
            with self.assertRaisesRegex(ValueError, "does not match"):
                verify_stage(stage, tag, self.tools, self.signer)

    def test_rejects_debug_wrong_abi_wrong_signer_and_unsafe_notes(self):
        with self.assertRaises(ValueError):
            inspect(self.debug, self.tools)
        _, manifest, _ = assemble({"arm64-v8a": self.debug}, self.tools, debug=True)
        self.assertEqual("org.videolan.vlc.community.debug", manifest["packageName"])
        for variants in ({None: self.arm64}, {"armeabi-v7a": self.arm64}, {"x86": self.universal}):
            with self.assertRaises(ValueError):
                assemble(variants, self.tools)
        with self.assertRaises(ValueError):
            assemble({"arm64-v8a": self.arm64}, self.tools, notes="unsafe\u202e")
        with self.assertRaises(ValueError):
            assemble({"arm64-v8a": self.arm64}, self.tools, minimum=10000807)
        with self.assertRaises(ValueError):
            assemble({"arm64-v8a": self.arm64}, self.tools, signer="0" * 64)

    def test_refuses_overwriting_or_packaging_changed_binary(self):
        tag, manifest, assets = assemble({"arm64-v8a": self.arm64}, self.tools)
        with tempfile.TemporaryDirectory(dir=self.root) as temp:
            out = Path(temp)
            write_package(out, tag, manifest, assets)
            with self.assertRaises(ValueError):
                write_package(out, tag, manifest, assets)
            name = next(iter(assets))
            with self.assertRaisesRegex(ValueError, "changed"):
                write_package(out / "changed", tag, manifest, {name: (self.armv7, assets[name][1])})
            self.assertFalse((out / "changed" / "update-manifest" / MANIFEST_PATH).exists())


if __name__ == "__main__":
    unittest.main()
