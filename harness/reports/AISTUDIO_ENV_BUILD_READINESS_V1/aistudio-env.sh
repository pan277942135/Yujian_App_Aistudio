#!/usr/bin/env bash
# Source this file to export the verified Aistudio Android toolchain paths.

_AISTUDIO_WORKSPACE_ROOT="${AISTUDIO_WORKSPACE_ROOT:-/workspace}"
ANDROID_HOME="${ANDROID_HOME:-$_AISTUDIO_WORKSPACE_ROOT/.yujian-android-sdk}"
ANDROID_SDK_ROOT="$ANDROID_HOME"
ANDROID_USER_HOME="${ANDROID_USER_HOME:-$_AISTUDIO_WORKSPACE_ROOT/.yujian-android-user}"
GRADLE_USER_HOME="${GRADLE_USER_HOME:-$_AISTUDIO_WORKSPACE_ROOT/.yujian-gradle}"
export ANDROID_HOME ANDROID_SDK_ROOT ANDROID_USER_HOME GRADLE_USER_HOME

_aistudio_jdk_ok() {
  local candidate="$1" version
  [[ -x "$candidate/bin/java" && -x "$candidate/bin/javac" ]] || return 1
  version="$(LD_LIBRARY_PATH="$candidate/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}" \
    "$candidate/bin/javac" -version 2>&1 || true)"
  [[ "$version" =~ ^javac\ 21([.]|$) ]]
}

_AISTUDIO_JAVA_HOME=""
if [[ -n "${JAVA_HOME:-}" ]] && _aistudio_jdk_ok "$JAVA_HOME"; then
  _AISTUDIO_JAVA_HOME="$JAVA_HOME"
else
  for _candidate in \
    "$_AISTUDIO_WORKSPACE_ROOT"/.aistudio-toolchains/*/usr/lib/jvm/java-21-openjdk-amd64 \
    /usr/lib/jvm/java-21-openjdk-*; do
    if _aistudio_jdk_ok "$_candidate"; then
      _AISTUDIO_JAVA_HOME="$_candidate"
      break
    fi
  done
fi

if [[ -z "$_AISTUDIO_JAVA_HOME" ]]; then
  printf 'Aistudio JDK 21 was not found. Run the environment installer first.\n' >&2
  return 1 2>/dev/null || exit 1
fi

JAVA_HOME="$_AISTUDIO_JAVA_HOME"
export JAVA_HOME
export LD_LIBRARY_PATH="$JAVA_HOME/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
export GRADLE_OPTS="${GRADLE_OPTS:+$GRADLE_OPTS }-Dorg.gradle.java.home=$JAVA_HOME"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/35.0.0:$ANDROID_HOME/cmdline-tools/19.0/bin:$PATH"
mkdir -p "$ANDROID_USER_HOME"

_AISTUDIO_PROXY_URL="${HTTPS_PROXY:-${https_proxy:-${HTTP_PROXY:-${http_proxy:-}}}}"
if [[ -n "$_AISTUDIO_PROXY_URL" ]] && ! [[ "${JAVA_TOOL_OPTIONS:-}" == *"-Dhttps.proxyHost="* ]]; then
  _AISTUDIO_PROXY_INFO="$(python3 - "$_AISTUDIO_PROXY_URL" <<'PY'
import sys
from urllib.parse import urlsplit

proxy = urlsplit(sys.argv[1])
if proxy.scheme == "http" and proxy.hostname and not proxy.username and not proxy.password:
    print(proxy.hostname, proxy.port or 80)
PY
  )"
  if [[ -n "$_AISTUDIO_PROXY_INFO" ]]; then
    read -r _AISTUDIO_PROXY_HOST _AISTUDIO_PROXY_PORT <<<"$_AISTUDIO_PROXY_INFO"
    export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }-Dhttps.proxyHost=$_AISTUDIO_PROXY_HOST -Dhttps.proxyPort=$_AISTUDIO_PROXY_PORT -Dhttp.proxyHost=$_AISTUDIO_PROXY_HOST -Dhttp.proxyPort=$_AISTUDIO_PROXY_PORT -Dhttp.nonProxyHosts=localhost|127.*|[::1]"
  fi
fi

unset _AISTUDIO_WORKSPACE_ROOT _AISTUDIO_JAVA_HOME _AISTUDIO_PROXY_URL _AISTUDIO_PROXY_INFO
unset _AISTUDIO_PROXY_HOST _AISTUDIO_PROXY_PORT _candidate
