"""Fallback: compile and run only CaptureRules JUnit tests using a populated Gradle cache.

This does not build an APK or test ViewModel/Room. Normal validation uses Gradle.
No dependency is downloaded and no global cache is modified.
"""

import os
import subprocess
from pathlib import Path

root = Path(__file__).resolve().parent.parent
cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
cache = cache / "caches/modules-2/files-2.1"


def jar(group: str, artifact: str, version: str) -> str:
    matches = sorted((cache / group / artifact / version).glob("*/*.jar"))
    if len(matches) != 1:
        raise SystemExit(f"Expected one cached JAR: {group}:{artifact}:{version}")
    return str(matches[0])


compiler = [
    jar("org.jetbrains.kotlin", artifact, "2.2.21")
    for artifact in [
        "kotlin-compiler-embeddable",
        "kotlin-stdlib",
        "kotlin-script-runtime",
        "kotlin-daemon-embeddable",
    ]
]
compiler += [
    jar("org.jetbrains.kotlin", "kotlin-reflect", "2.2.0"),
    jar("org.jetbrains.intellij.deps", "trove4j", "1.0.20200330"),
    jar("org.jetbrains", "annotations", "13.0"),
    jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"),
]
classpath = [
    jar("org.jetbrains.kotlin", "kotlin-stdlib", "2.2.21"),
    jar("junit", "junit", "4.13.2"),
    jar("org.hamcrest", "hamcrest-core", "1.3"),
]
output = root / "artifacts/kotlin-core"
output.mkdir(parents=True, exist_ok=True)
subprocess.run(
    [
        "java", "-cp", os.pathsep.join(compiler),
        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-no-stdlib", "-no-reflect", "-jvm-target", "17",
        "-classpath", os.pathsep.join(classpath), "-d", str(output),
        str(root / "android/app/src/main/java/com/nikodindon/memopousse/domain/CaptureRules.kt"),
        str(root / "android/app/src/test/java/com/nikodindon/memopousse/CaptureRulesTest.kt"),
    ],
    check=True,
)
subprocess.run(
    [
        "java", "-cp", os.pathsep.join([str(output), *classpath]),
        "org.junit.runner.JUnitCore", "com.nikodindon.memopousse.CaptureRulesTest",
    ],
    check=True,
)
