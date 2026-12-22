import importlib.util
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

spec = importlib.util.spec_from_file_location("select_preview_apk", Path(__file__).with_name("select-preview-apk.py"))
selector = importlib.util.module_from_spec(spec)
spec.loader.exec_module(selector)


def entry(name, kind="SINGLE", filters=None):
    return {"outputFile": name, "type": kind, "filters": [] if filters is None else filters}


class SelectionTests(unittest.TestCase):
    def setUp(self):
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)

    def metadata(self, elements, variant="debug", app_id=selector.APP_ID, missing=False):
        folder = self.root / variant
        folder.mkdir(exist_ok=True)
        (folder / "output-metadata.json").write_text(json.dumps({
            "variantName": variant, "applicationId": app_id, "elements": elements
        }))
        if not missing:
            for item in elements:
                (folder / item["outputFile"]).touch()
        return folder

    def test_single(self):
        folder = self.metadata([entry("androidApp-debug.apk")])
        self.assertEqual(selector.select_apk(self.root), folder / "androidApp-debug.apk")

    def test_universal_with_abi_splits(self):
        folder = self.metadata([entry("androidApp-arm64-v8a-debug.apk", "ONE_OF_MANY", [{"filterType": "ABI", "value": "arm64-v8a"}]), entry("androidApp-universal-debug.apk", "UNIVERSAL")])
        self.assertEqual(selector.select_apk(self.root), folder / "androidApp-universal-debug.apk")

    def test_splits_only_rejected(self):
        self.metadata([entry("arm.apk", "ONE_OF_MANY", [{"filterType": "ABI", "value": "arm64-v8a"}])])
        with self.assertRaises(ValueError):
            selector.select_apk(self.root)

    def test_wrong_variant_or_id_rejected(self):
        self.metadata([entry("release.apk")], variant="release")
        self.metadata([entry("debug.apk")], app_id="com.example.other")
        with self.assertRaises(ValueError):
            selector.select_apk(self.root)

    def test_ambiguous_rejected(self):
        self.metadata([entry("one.apk"), entry("two.apk", "UNIVERSAL")])
        with self.assertRaises(ValueError):
            selector.select_apk(self.root)

    def test_missing_file_rejected(self):
        self.metadata([entry("missing.apk")], missing=True)
        with self.assertRaises(ValueError):
            selector.select_apk(self.root)


if __name__ == "__main__":
    unittest.main()
