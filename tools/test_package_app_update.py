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

from package_app_update import MANIFEST_PATH, PREFIX, assemble, inspect, sdk_tools, verify_stage, write_package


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
        cls.arm64 = cls.apk("arm64", "org.videolan.vlc", 10000806, ("arm64-v8a",))
        cls.armv7 = cls.apk("armv7", "org.videolan.vlc", 10000805, ("armeabi-v7a",))
        cls.universal = cls.apk("all", "org.videolan.vlc", 10000800, ("arm64-v8a", "armeabi-v7a"))
        cls.debug = cls.apk("debug", "org.videolan.vlc.debug", 10000806, ("arm64-v8a",), True)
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
        self.assertNotIn("url", manifest)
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
                "--notes", "播放更新", "--out", out)
            config = out / "update-manifest" / MANIFEST_PATH
            manifest = json.loads(config.read_text(encoding="utf-8"))
            tag = manifest["url"].removeprefix(PREFIX).split("/")[0]
            self.assertEqual(10000800, manifest["versionCode"])
            self.assertEqual(23, manifest["minSdk"])
            self.assertEqual(self.signer, manifest["signingCertificateSha256"])
            self.assertEqual(10000806, manifest["abis"]["arm64-v8a"]["versionCode"])
            shutil.copyfile(config, stage / "config.json")
            for asset in (out / "release-assets" / tag).iterdir():
                shutil.copyfile(asset, stage / asset.name)
            verify_stage(stage, tag, self.tools, self.signer)
            with self.assertRaises(ValueError):
                verify_stage(stage, tag, self.tools, "0" * 64)
            with self.assertRaises(ValueError):
                verify_stage(stage, "another-tag", self.tools, self.signer)
            staged_config = stage / "config.json"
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
        self.assertEqual("org.videolan.vlc.debug", manifest["packageName"])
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
