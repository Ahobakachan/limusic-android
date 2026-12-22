"""Resolve the debug APK from AGP output metadata, not a hard-coded filename."""
import json
from pathlib import Path
import sys

APP_ID = "com.ahobakachan.limusicplus.android"


def select_apk(root: Path) -> Path:
    candidates = []
    seen = []
    for metadata in sorted(root.rglob("output-metadata.json")):
        data = json.loads(metadata.read_text(encoding="utf-8"))
        seen.append(str(metadata))
        if data.get("variantName") != "debug" or data.get("applicationId") != APP_ID:
            continue
        for element in data["elements"]:
            if element.get("type") not in ("SINGLE", "UNIVERSAL") or element.get("filters") != []:
                continue
            name = element["outputFile"]
            if not isinstance(name, str) or Path(name).name != name or Path(name).suffix != ".apk":
                raise ValueError(f"Invalid APK filename in {metadata}: {name!r}")
            apk = metadata.parent / name
            if not apk.is_file():
                raise ValueError(f"Declared APK does not exist: {apk}")
            candidates.append(apk)
    if len(candidates) != 1:
        raise ValueError(f"Expected exactly one universal/debug APK, found {candidates}; metadata: {seen}")
    return candidates[0]


if __name__ == "__main__":
    try:
        print(select_apk(Path(sys.argv[1])))
    except (OSError, ValueError, KeyError) as error:
        sys.exit(f"APK selection failed: {error}")
