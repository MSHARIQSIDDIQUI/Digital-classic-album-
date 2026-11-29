"""Offline desktop-only feasibility check. Does not run Gradle, ADB or a camera."""
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
WORK = ROOT / ".tools/sphere-probe"
CACHE = ROOT / ".tools/gradle-home/caches/modules-2/files-2.1"
WORK.mkdir(parents=True, exist_ok=True)
DEPENDENCIES = [
    ("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.1.20"),
    ("org.jetbrains.kotlin", "kotlin-stdlib", "2.1.20"),
    ("org.jetbrains.kotlin", "kotlin-script-runtime", "2.1.20"),
    ("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"),
    ("org.jetbrains.kotlin", "kotlin-daemon-embeddable", "2.1.20"),
    ("org.jetbrains.intellij.deps", "trove4j", "1.0.20200330"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0"),
    ("org.jetbrains", "annotations", "13.0"),
    ("junit", "junit", "4.13.2"),
    ("org.hamcrest", "hamcrest-core", "1.3"),
]
jars = []
for group, artifact, version in DEPENDENCIES:
    choices = list((CACHE / group / artifact / version).rglob("*.jar"))
    if not choices:
        sys.exit(f"Missing cached {group}:{artifact}:{version}. This script never downloads dependencies.")
    jars.extend(choices)
java_choices = list((ROOT / ".tools/jdk17").glob("*/bin/java.exe"))
if not java_choices:
    sys.exit("The project's portable JDK 17 is required.")
java = str(java_choices[0])
classpath = ";".join(map(str, jars))
classes = WORK / "classes"
classes.mkdir(exist_ok=True)
sources = list((ROOT / "experiments/sphere-capture/src").rglob("*.kt"))
args = ["-Xmx384m", "-cp", classpath, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-classpath", classpath, "-d", str(classes)] + list(map(str, sources))
def quoted(value):
    return '"' + str(value).replace("\\", "/").replace('"', '\\"') + '"'
argfile = WORK / "compiler.args"
argfile.write_text("\n".join(map(quoted, args)), encoding="utf-8")
r = subprocess.run([java, "@" + str(argfile)], capture_output=True, text=True)
(WORK / "compiler.log").write_text(r.stdout + r.stderr, encoding="utf-8")
print(r.stdout + r.stderr, flush=True)
if r.returncode:
    sys.exit(r.returncode)
# Keep the desktop experiment's Java heap bounded. This is not an Android heap measurement.
for name, main, extra in [
    ("tests", "org.junit.runner.JUnitCore", ["com.classicmoments.sphereprobe.SphereCaptureTest"]),
    ("probe", "com.classicmoments.sphereprobe.SphereProbeKt", [str(WORK / "artifacts")]),
]:
    r = subprocess.run([java, "-Xmx96m", "-Djava.awt.headless=true", "-cp", str(classes) + ";" + classpath, main] + extra,
                       capture_output=True, text=True)
    (WORK / (name + ".log")).write_text(r.stdout + r.stderr, encoding="utf-8")
    print(r.stdout + r.stderr, flush=True)
    if r.returncode:
        sys.exit(r.returncode)
