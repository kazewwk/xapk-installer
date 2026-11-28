#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname -- "$0")/.."

version=1.18.3
sha256=a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29
bundletool="${BUNDLETOOL_JAR:-build/e2e/bundletool-all-$version.jar}"
if [[ ! -f "$bundletool" ]]; then
    mkdir -p "$(dirname -- "$bundletool")"
    curl --fail --silent --show-error --location --retry 3 \
        "https://github.com/google/bundletool/releases/download/$version/bundletool-all-$version.jar" \
        --output "$bundletool.part"
    printf '%s  %s\n' "$sha256" "$bundletool.part" | sha256sum --check --strict
    mv -- "$bundletool.part" "$bundletool"
else
    printf '%s  %s\n' "$sha256" "$bundletool" | sha256sum --check --strict
fi

./gradlew :sample:bundleDebug :sample:assembleDebug
fixtures=app/build/generated/installFixtures
mkdir -p "$fixtures" build/e2e
cat > build/e2e/device-spec.json <<'JSON'
{
    "sdkVersion": 34,
    "supportedAbis": ["x86_64"],
    "screenDensity": 320,
    "supportedLocales": ["en-US", "zh-CN"]
}
JSON
java -jar "$bundletool" build-apks --bundle=sample/build/outputs/bundle/debug/sample-debug.aab \
    --device-spec=build/e2e/device-spec.json --output=build/e2e/sample.bundletool.apks --overwrite
cp sample/build/outputs/apk/debug/sample-debug.apk "$fixtures/sample.apk"

python3 - "$fixtures" <<'PY'
from pathlib import Path
from shutil import copyfileobj
import json
import sys
from zipfile import ZipFile

directory = Path(sys.argv[1])
icon = Path("sample/src/main/res/drawable-mdpi/sample_mark.png")
package = "io.github.kazewwk.xapkinstaller.sample"
with (
    ZipFile("build/e2e/sample.bundletool.apks") as source_apks,
    ZipFile(directory / "sample.xapk", "w") as xapk,
    ZipFile(directory / "sample.apks", "w") as sai,
):
    splits = []
    for entry in sorted(source_apks.namelist()):
        if entry == "splits/base-master.apk":
            split_id = "base"
        elif entry.startswith("splits/base-") and entry.endswith(".apk"):
            split_id = "config." + entry.removeprefix("splits/base-").removesuffix(".apk")
        else:
            continue
        name = f"{split_id}.apk"
        for target in (xapk, sai):
            with source_apks.open(entry) as source, target.open(name, "w") as destination:
                copyfileobj(source, destination)
        splits.append({"file": name, "id": split_id})

    ids = {split["id"] for split in splits}
    if not {"base", "config.zh", "config.xhdpi"}.issubset(ids):
        raise SystemExit(f"Bundletool must generate base, Chinese and xhdpi splits, got {sorted(ids)}")

    xapk.writestr("manifest.json", json.dumps({
        "xapk_version": 2,
        "package_name": package,
        "split_apks": splits,
    }))
    xapk.write(icon, "icon.png")
    sai.writestr("meta.sai_v2.json", json.dumps({"package_name": package}))
    print("XAPK and SAI-style APKS splits:", ", ".join(sorted(ids)))
PY

printf 'Install fixtures in %s: sample.apk, sample.xapk, sample.apks\n' "$fixtures"
