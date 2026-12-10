# Xray Android dependency pin

Checked: 2026-11-23

## Selected candidate release

- Project: https://github.com/2dust/AndroidLibXrayLite
- Release tag: `v26.11.9`
- Release page: https://github.com/2dust/AndroidLibXrayLite/releases/tag/v26.11.9
- Release publication: 2026-11-10
- Commit: `b5a377087e74eaa34e86718710b04c50f4b767f5`
- Tag object: `85e223f990c358ef3142389a8f105992d714d1bb`
- Library license in the tagged source: LGPL-3.0
- Xray-core dependency in the tagged go.mod: `github.com/xtls/xray-core v1.260327.1-0.20261109052709-676eaf66f8f0`
- Go version declared in that go.mod: `1.27`

The release publishes `libv2ray.aar` (60,437,926 bytes). GitHub release metadata reports SHA-256:

`cdfef146218233a31a8b52c8b1016557730d3b63fc121d4c84cacea50e669155`

The checksum is recorded as supplied by GitHub release metadata. Verify it independently after downloading before using the binary.

## Source/API verification

The tagged source at commit `b5a377087e74eaa34e86718710b04c50f4b767f5` exposes the same relevant API shape inspected for the current branch:

- `InitCoreEnv(String, String)`
- `NewCoreController(CoreCallbackHandler)`
- `CoreController.StartLoop(String, int32)`
- `CoreController.StopLoop()`
- `CheckVersionX()`
- callback methods `Startup()`, `Shutdown()`, and `OnEmitStatus(int, String)`

The generated Java API in the published AAR was inspected in GitHub Actions using `javap -public`. The verified package is `libv2ray`; `CoreController.startLoop(String, int)` and `stopLoop()` throw Java `Exception`; callback methods return `long`; `Libv2ray.initCoreEnv(String, String)` and `newCoreController(CoreCallbackHandler)` are static methods. See `docs/XRAY_ANDROID_ADAPTER_PLAN.md` and inspection run https://github.com/Lina1209/ILYA-VPN/actions/runs/45201169846. Do not infer additional signatures or nullability that were not present in the inspected public API.

## Important review notes

- The release commit is reported by GitHub as unsigned. This is not proof of maliciousness, but it means the commit has no verified cryptographic signature. Record that fact in the supply-chain review.
- The AAR is large and contains native code. Do not commit it blindly or package it until ABI contents, origin, checksum, license notices, and generated API are checked.
- Prefer a reproducible source build from the pinned commit. If using the published AAR for a controlled evaluation, independently verify the SHA-256 and archive the release metadata.
- The app Gradle module declares the pinned local AAR, and `scripts/fetch-xray-aar.sh` downloads it only after checking the pinned SHA-256. The Android CI runs this script before compilation. The Kotlin adapter, VLESS configuration mapping, Android TUN routing, and lifecycle integration are implemented in the current development branch and covered by automated build/unit checks. A successful live VLESS connection and packet-level traffic/leak verification on a physical Android device remain unconfirmed.

## Decision

Pin `v26.11.9` as the evaluation baseline only. It is not yet an approved production dependency. Production approval requires reproducible build evidence, API inspection, license review, native ABI review, and end-to-end Android device tests.
