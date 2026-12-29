"""Собирает libzebravoice.so: tinyasr (Rust) и мост native/voice.c. Нужны cargo с целью aarch64-linux-android и NDK."""
import hashlib
import subprocess
from pathlib import Path

REPO = "https://github.com/dkaraush/tinyasr"
COMMIT = "8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0"     # с этой же версии приложение скачивает модели (Speech.java)
NAME = "lib/arm64-v8a/libzebravoice.so"


def build(work, sdk):
    source, out = Path("base/tinyasr"), work / "voice/libzebravoice.so"
    stamp = work / "voice/stamp"
    want = hashlib.sha256(Path(__file__).read_bytes() + Path("native/voice.c").read_bytes()).hexdigest()
    if out.exists() and stamp.exists() and stamp.read_text() == want:
        return {NAME: out.read_bytes()}
    out.parent.mkdir(parents=True, exist_ok=True)

    def run(*cmd):
        r = subprocess.run([str(c) for c in cmd], capture_output=True, text=True, errors="replace")
        if r.returncode:
            raise SystemExit(f"{Path(str(cmd[0])).name}: {(r.stderr or r.stdout)[-2000:]}")
        return r.stdout

    git = ["git", "-C", source]
    if not (source / ".git").exists():
        run("git", "clone", "--quiet", "--no-checkout", "--filter=blob:none", REPO, source)
        info = source / ".git/info/sparse-checkout"
        info.parent.mkdir(exist_ok=True)
        info.write_text("/src/\n/include/\n/Cargo.toml\n/LICENSE*\n", newline="\n")      # без моделей: они весят 2 ГБ
        run(*git, "config", "core.sparseCheckout", "true")
    if subprocess.run([*git, "cat-file", "-e", COMMIT], capture_output=True).returncode:
        run(*git, "fetch", "--quiet", "--filter=blob:none", "origin", COMMIT)
    run(*git, "checkout", "--quiet", "--force", COMMIT)
    target = "aarch64-linux-android"
    run("cargo", "build", "--release", "--features", "c-api", "--target", target,
        "--manifest-path", source / "Cargo.toml", "--target-dir", work / "voice/target")
    clang = next(sdk.glob("ndk/*/toolchains/llvm/prebuilt/*/bin/clang*"), None)
    clang = clang and next((p for p in sorted(clang.parent.glob("clang*")) if p.stem == "clang"), None)
    if clang is None:
        raise SystemExit("Нужен Android NDK")
    run(clang, f"--target={target}29", "-shared", "-O2", "-Wall", "-s", "-fvisibility=hidden", "-I", source / "include",
        "native/voice.c", work / f"voice/target/{target}/release/libtinyasr.a", "-Wl,--gc-sections,--exclude-libs,ALL",
        "-Wl,-z,max-page-size=16384", "-lm", "-ldl", "-llog", "-o", out)
    stamp.write_text(want)
    return {NAME: out.read_bytes()}
