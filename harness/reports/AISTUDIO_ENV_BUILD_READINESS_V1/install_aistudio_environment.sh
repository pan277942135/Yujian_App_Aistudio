#!/usr/bin/env bash
set -euo pipefail

WORKSPACE_ROOT="${AISTUDIO_WORKSPACE_ROOT:-/workspace}"
REPO_ROOT="$(git -C "$WORKSPACE_ROOT/Yujian_App_Aistudio" rev-parse --show-toplevel)"
REPORT_DIR="$REPO_ROOT/harness/reports/AISTUDIO_ENV_BUILD_READINESS_V1"
cd "$REPO_ROOT"

is_jdk21() {
  local candidate="$1" version
  [[ -x "$candidate/bin/java" && -x "$candidate/bin/javac" ]] || return 1
  version="$(LD_LIBRARY_PATH="$candidate/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}" \
    "$candidate/bin/javac" -version 2>&1 || true)"
  [[ "$version" =~ ^javac\ 21([.]|$) ]]
}

JAVA_HOME_CANDIDATE="${JAVA_HOME:-}"
if ! is_jdk21 "$JAVA_HOME_CANDIDATE"; then
  JAVA_HOME_CANDIDATE=""
  for candidate in \
    "$WORKSPACE_ROOT"/.aistudio-toolchains/*/usr/lib/jvm/java-21-openjdk-amd64 \
    /usr/lib/jvm/java-21-openjdk-*; do
    if is_jdk21 "$candidate"; then
      JAVA_HOME_CANDIDATE="$candidate"
      break
    fi
  done
fi

if [[ -z "$JAVA_HOME_CANDIDATE" ]]; then
  JRE_HOME="/usr/lib/jvm/java-21-openjdk-amd64"
  JRE_VERSION="$(dpkg-query -W -f='${Version}' openjdk-21-jre-headless 2>/dev/null || true)"
  if [[ ! -x "$JRE_HOME/bin/java" || -z "$JRE_VERSION" ]]; then
    printf 'A Java 21 runtime is missing; this setup expects the existing cloud JRE 21.\n' >&2
    exit 2
  fi

  TOOLCHAIN_PARENT="$WORKSPACE_ROOT/.aistudio-toolchains"
  TOOLCHAIN_ROOT="$TOOLCHAIN_PARENT/openjdk-21-debian-$JRE_VERSION"
  TOOLCHAIN_HOME="$TOOLCHAIN_ROOT/usr/lib/jvm/java-21-openjdk-amd64"
  if [[ -e "$TOOLCHAIN_ROOT" ]]; then
    printf 'A partial toolchain path already exists; preserving it: %s\n' "$TOOLCHAIN_ROOT" >&2
    exit 2
  fi
  mkdir -p "$TOOLCHAIN_PARENT"
  STAGING="$(mktemp -d "$TOOLCHAIN_PARENT/.jdk21-stage.XXXXXX")"
  APT_STAGE="$(mktemp -d /tmp/aistudio-jdk21-apt.XXXXXX)"
  cleanup() { rm -rf -- "$STAGING" "$APT_STAGE"; }
  trap cleanup EXIT
  mkdir -p "$APT_STAGE/lists/partial" "$APT_STAGE/cache/archives/partial" "$APT_STAGE/packages"
  . /etc/os-release
  DEBIAN_SUITE="${VERSION_CODENAME:-trixie}"
  printf 'deb [signed-by=/usr/share/keyrings/debian-archive-keyring.gpg] https://deb.debian.org/debian %s main\n' "$DEBIAN_SUITE" >"$APT_STAGE/sources.list"
  APT_OPTIONS=(
    -o "Dir::Etc::sourcelist=$APT_STAGE/sources.list"
    -o Dir::Etc::sourceparts=-
    -o "Dir::State::lists=$APT_STAGE/lists"
    -o "Dir::Cache=$APT_STAGE/cache"
    -o Acquire::Languages=none
    -o APT::Get::List-Cleanup=0
  )
  apt-get update "${APT_OPTIONS[@]}"
  if ! apt-cache show "openjdk-21-jdk-headless=$JRE_VERSION" "${APT_OPTIONS[@]}" >/dev/null 2>&1; then
    printf 'The configured Debian mirror has no JDK package matching existing JRE %s.\n' "$JRE_VERSION" >&2
    exit 2
  fi
  (
    cd "$APT_STAGE/packages"
    apt-get download "${APT_OPTIONS[@]}" "openjdk-21-jdk-headless=$JRE_VERSION"
  )
  JDK_PACKAGE="$(find "$APT_STAGE/packages" -maxdepth 1 -type f -name 'openjdk-21-jdk-headless_*.deb' -print -quit)"
  [[ -n "$JDK_PACKAGE" ]]
  mkdir -p "$STAGING/package-root"
  dpkg-deb -x "$JDK_PACKAGE" "$STAGING/package-root"
  python3 - "$JRE_HOME" "$STAGING/toolchain/usr/lib/jvm/java-21-openjdk-amd64" "$STAGING/package-root/usr/lib/jvm/java-21-openjdk-amd64" <<'PY'
import os
import shutil
import sys
from pathlib import Path

jre, destination, jdk = map(Path, sys.argv[1:])
destination.mkdir(parents=True, exist_ok=True)

for root, dirs, files in os.walk(jre, followlinks=False):
    root_path = Path(root)
    out = destination / root_path.relative_to(jre)
    out.mkdir(parents=True, exist_ok=True)
    for name in list(dirs):
        source = root_path / name
        target = out / name
        if source.is_symlink():
            target.symlink_to(source.resolve(), target_is_directory=True)
            dirs.remove(name)
        else:
            target.mkdir(exist_ok=True)
    for name in files:
        source = root_path / name
        (out / name).symlink_to(source.resolve())

for root, dirs, files in os.walk(jdk, followlinks=False):
    root_path = Path(root)
    out = destination / root_path.relative_to(jdk)
    out.mkdir(parents=True, exist_ok=True)
    for name in list(dirs):
        source = root_path / name
        target = out / name
        if source.is_symlink():
            if target.is_symlink() or target.exists():
                target.unlink()
            target.symlink_to(source.resolve(), target_is_directory=True)
            dirs.remove(name)
        else:
            target.mkdir(exist_ok=True)
    for name in files:
        source = root_path / name
        target = out / name
        if target.is_symlink() or target.exists():
            target.unlink()
        if source.is_symlink():
            target.symlink_to(os.readlink(source))
        else:
            shutil.copy2(source, target)

for relative in ('bin/java', 'lib/libjli.so', 'lib/server/libjvm.so'):
    target = destination / relative
    if target.is_symlink() or target.exists():
        target.unlink()
    shutil.copy2(jre / relative, target)
PY
  printf '%s\n' "$JRE_VERSION" >"$STAGING/toolchain/.aistudio-jdk21-package-version"
  mv "$STAGING/toolchain" "$TOOLCHAIN_ROOT"
  JAVA_HOME_CANDIDATE="$TOOLCHAIN_HOME"
  trap - EXIT
  cleanup
fi

export JAVA_HOME="$JAVA_HOME_CANDIDATE"
source "$REPORT_DIR/aistudio-env.sh"
java -version
javac -version

PYTHON_BIN="${PYTHON_BIN:-python3}"
"$PYTHON_BIN" - <<'PY'
import yaml
print(f"Python dependency check: PyYAML {yaml.__version__}")
PY

SDKMANAGER="$ANDROID_HOME/cmdline-tools/19.0/bin/sdkmanager"
[[ -x "$SDKMANAGER" ]] || { printf 'Android SDK Command-line Tools 19.0 not found at %s\n' "$SDKMANAGER" >&2; exit 2; }
INSTALLED_PACKAGES="$("$SDKMANAGER" --sdk_root="$ANDROID_HOME" --list_installed)"
for package in 'platforms;android-35' 'build-tools;35.0.0' 'platform-tools'; do
  if ! grep -Fq "$package" <<<"$INSTALLED_PACKAGES"; then
    "$SDKMANAGER" --sdk_root="$ANDROID_HOME" --install "$package"
  fi
done
"$SDKMANAGER" --sdk_root="$ANDROID_HOME" --licenses </dev/null
test -s "$ANDROID_HOME/platforms/android-35/android.jar"
test -x "$ANDROID_HOME/build-tools/35.0.0/aapt2"
"$SDKMANAGER" --version
"$ANDROID_HOME/build-tools/35.0.0/aapt2" version
"$ANDROID_HOME/platform-tools/adb" version

if rg -n 'ndkVersion|externalNativeBuild|cmake' --glob '*.gradle' --glob '*.gradle.kts' --glob 'Android.mk' --glob 'CMakeLists.txt' .; then
  printf 'Native SDK declarations found; confirm the matching NDK/CMake components are installed.\n'
else
  printf 'NDK/CMake check: not required by the current Gradle configuration.\n'
fi

FREE_KB="$(df -Pk "$REPO_ROOT" | awk 'NR==2 {print $4}')"
if [[ -z "$FREE_KB" || "$FREE_KB" -lt 10485760 ]]; then
  printf 'At least 10 GiB free disk space is required; available KiB=%s\n' "${FREE_KB:-unknown}" >&2
  exit 2
fi
printf 'Disk check: %s KiB available.\n' "$FREE_KB"

./gradlew --version
./gradlew help --refresh-dependencies --no-daemon

REMOTE_LINE="$(git ls-remote --exit-code origin refs/heads/main)"
REMOTE_MAIN_SHA="${REMOTE_LINE%%$'\t'*}"
[[ "$REMOTE_MAIN_SHA" =~ ^[0-9a-f]{40}$ ]]
printf 'GitHub Main read preflight: PASS (%s).\n' "$REMOTE_MAIN_SHA"
LOCAL_MAIN_SHA="$(git rev-parse HEAD)"
PUSH_CHECK="$(mktemp /tmp/aistudio-github-push-check.XXXXXX)"
if git push --dry-run --porcelain origin HEAD:refs/heads/main >"$PUSH_CHECK" 2>&1; then
  if [[ "$LOCAL_MAIN_SHA" == "$REMOTE_MAIN_SHA" ]]; then
    printf 'GitHub Main non-mutating push preflight: NO_CHANGE; write permission is not independently proven.\n'
  else
    printf 'GitHub Main non-mutating push preflight: PASS.\n'
  fi
else
  printf 'GitHub Main non-mutating push preflight: BLOCKED; details follow.\n'
  tail -10 "$PUSH_CHECK"
fi
rm -f -- "$PUSH_CHECK"
printf 'Environment setup finished. No project state file was written.\n'
