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
cp sample/build/outputs/apk/debug/sample-debug.apk "$fixtures/sample.apk"

sdk_dir="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk_dir" && -f local.properties ]]; then
    sdk_dir=$(sed -n 's/^sdk\.dir[[:space:]]*=[[:space:]]*//p' local.properties | tail -1)
fi
apksigner="${sdk_dir:+$sdk_dir/build-tools/37.0.0/}apksigner"

python3 - "$fixtures" "$bundletool" "$apksigner" <<'PY'
from pathlib import Path
from secrets import token_hex
from shutil import copyfileobj
from subprocess import run
from tempfile import TemporaryDirectory
import json
import sys
from zipfile import ZipFile

directory = Path(sys.argv[1])
bundletool = sys.argv[2]
apksigner = sys.argv[3]
icon = Path("sample/src/main/res/drawable-mdpi/sample_mark.png")
package = "io.github.kazewwk.xapkinstaller.sample"

# bundletool can emit unsigned APKs when its default debug keystore is absent.
with TemporaryDirectory(prefix="xapk-e2e-signing-") as temporary:
    keystore = Path(temporary) / "fixture.p12"
    password = Path(temporary) / "password"
    password.write_text(token_hex(24) + "\n")
    run([
        "keytool", "-genkeypair", "-storetype", "PKCS12", "-keystore", str(keystore),
        "-alias", "fixture", "-keyalg", "RSA", "-keysize", "2048", "-validity", "365",
        "-dname", "CN=XAPK E2E Fixture", "-storepass:file", str(password),
    ], check=True)
    run([
        "java", "-jar", bundletool, "build-apks",
        "--bundle=sample/build/outputs/bundle/debug/sample-debug.aab",
        "--device-spec=build/e2e/device-spec.json",
        "--output=build/e2e/sample.bundletool.apks", "--overwrite",
        f"--ks={keystore}", "--ks-key-alias=fixture", f"--ks-pass=file:{password}",
    ], check=True)

def verify_apk(apk):
    print(f"Verifying APK signature: {apk.name}", flush=True)
    run([apksigner, "verify", "--verbose", str(apk)], check=True)

verify_apk(directory / "sample.apk")
with (
    TemporaryDirectory(prefix="xapk-e2e-splits-") as temporary,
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
        apk = Path(temporary) / name
        with source_apks.open(entry) as source, apk.open("wb") as destination:
            copyfileobj(source, destination)
        verify_apk(apk)
        for target in (xapk, sai):
            target.write(apk, name)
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
