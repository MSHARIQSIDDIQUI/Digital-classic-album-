# Guided 360 capture feasibility experiment

This is an isolated desktop Kotlin/JVM prototype, NOT an enabled Android feature. settings.gradle.kts includes only app and core:albums; this experiment is not compiled into the APK. The existing camera and save paths were not changed. Java AWT/ImageIO are used only by the desktop fixture/report program and must never enter Android sources.

## What is implemented here

- A 50-target full-sphere plan: four overlapping 12-shot rings plus zenith/nadir, with a retake-aware, size-bounded metadata ledger.
- Validated camera poses/bases, fresh/stable orientation checks, and fail-closed readiness policies. No actual Android sensor-to-camera mapping is implemented. Readiness defaults deny processing; explicit synthetic lab data is used in tests.
- A bounded pose-only equirectangular projector/feather blender. It processes one input frame at a time and checks cancellation, changing readiness and an eight-second cooperative time budget. It does not estimate alignment from images, correct lens distortion/exposure, select seams or repair parallax.
- Coverage/overlap metrics and a heuristic quality gate. These reject the deliberately misaligned synthetic fixture, but do not certify all seams or real scenes. No result is appended to a user album.
- Ten independent experiment tests and a desktop report with labelled synthetic reference/aligned/rejected previews. The included data are not camera photographs.

## Reproduce offline on this Windows workspace

```powershell
Set-Location D:\card-album
python .\experiments\sphere-capture\validate.py
```

Uses the existing portable JDK17 and explicitly pinned cached Kotlin2.1.20/JUnit4.13.2 compiler/test dependencies; downloads nothing and does not invoke Gradle, ADB or a camera. Missing caches produce an error. Compiler/test logs and generated artifacts are in .tools/sphere-probe/. The validation script runs the test/probe JVM with a96MiB Java heap limit; this is not an Android memory or total-process-RSS limit.

## November 7, 2026 result

Ten tests passed in3.833s. Fifty synthetic192x256 frames reconstructed a512x256 sphere with100% pixel coverage, overlap RMS0.1423 and reference RMS0.3268 (8-bit RGB units). The run took2148.4ms INCLUDING synthetic-source generation on the desktop. With eight-degree errors in half the pose labels, overlap RMS15.3876 exceeded the12-unit gate and the result was rejected; reference error rose to19.9853. Both use idealized, known field-of-view projection, not real phone photos. The three PNG artifacts were visually inspected: the rejected output loses pattern registration compared with the aligned/reference pair.

The conservative primitive-array estimate at the allowed1024x512 maximum with one768x768 input is21,757,952bytes (20.75MiB). That maximum was not benchmarked. The512 run/report process's sum of JVM heap-pool peaks was44,310,544bytes (~42.3MiB); separate pool peaks may occur at different times. This excludes native/JVM process overhead and does NOT predict CameraX/decoder/encoder/GPU memory. No mobile time, temperature or battery measurement exists. See .tools/sphere-probe/artifacts/report.json for exact fields; production_ready and real_phone_tested are explicitly false.

## Model policies, not live phone safeguards

Model limits:50 shots,96MiB encoded-session budget,256MiB storage reserve,96MiB app-heap headroom, battery at least20%, no moderate/severe/unknown heat, foreground operation, verified camera/sensor calibration, fresh orientation within150ms, stability for500ms and alignment within2degrees. Images are capped at768px edge for processing and output width1024px. The eight-second limit is cooperative and cannot interrupt a blocked source decoder. These are conservative experiment choices, not manufacturer-certified damage-prevention thresholds. They have not been wired to an Android capture UI or live thermal listener.

## Next device step

The app's separate SphereCaptureReadinessTest is a read-only instrumentation probe. It reads sensor availability, camera metadata, thermal/battery/storage/heap estimates and writes its own small cache JSON report; it never opens a camera, takes a photo or accesses albums. It explicitly reports calibrationVerified=false and captureEnabled=false. One-time idle readings are not active-camera or thermal-response validation.

Finish any edits and close Classic Moments before instrumentation. Connect/unlock the phone with USB debugging authorized, then run the single helper command documented in docs/SPHERE_CAPTURE_FEASIBILITY.md. The helper optionally builds only the test APK, installs only that test package, runs just the probe with bounded ADB waits and records .tools/sphere-readiness-device.log. It does not install the main APK, reset ADB or clear data.

Required before real capture can be enabled: actual rear-camera field of view/crop/EXIF and sensor-axis/display mapping, timestamp/stability checks, live foreground/thermal/resource handling, interruption-safe original-shot storage/recovery, real overlapping-photo alignment/quality evaluation, and on-device memory/time/temperature tests. Synthetic projection success alone is insufficient. No new user-facing build is requested for this experiment.


The phone metadata test subsequently passed in0.123s. Its console println was not forwarded, so the helper was corrected to read the dedicated cache report. Use ReportOnly (without Build) to collect the existing report; see docs/SPHERE_CAPTURE_FEASIBILITY.md. Capability values and actual mobile stitching safety remain unknown until further evaluation.
