#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

if [ -z "${JAVA_HOME:-}" ] && [ -x "$HOME/apps/android-toolchain/jdk/bin/java" ]; then
  export JAVA_HOME="$HOME/apps/android-toolchain/jdk"
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/apps/android-toolchain/sdk" ]; then
  export ANDROID_HOME="$HOME/apps/android-toolchain/sdk"
fi
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$PATH"
if [ -z "${GRADLE_USER_HOME:-}" ] && [ -d "$HOME/apps/android-toolchain/gradle-user-clean" ]; then
  export GRADLE_USER_HOME="$HOME/apps/android-toolchain/gradle-user-clean"
fi
export GRADLE_OPTS="${GRADLE_OPTS:--Xmx512m -Dfile.encoding=UTF-8 -Djava.net.preferIPv6Addresses=true}"
# Gradle daemon bisa punya user.home berbeda dari shell ini. Tanpa path
# eksplisit, signing persisten tidak ditemukan dan APK diam diam memakai
# debug keystore lain, sehingga update menimpa ditolak Android.
if [ -z "${TRIAD_SIGNING_PROPERTIES:-}" ] && [ -f "$HOME/.local/share/triad/signing/signing.properties" ]; then
  export TRIAD_SIGNING_PROPERTIES="$HOME/.local/share/triad/signing/signing.properties"
fi

if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/java" ]; then
  echo "JDK 17 tidak ditemukan. Atur JAVA_HOME." >&2
  exit 1
fi
if [ -z "${ANDROID_HOME:-}" ] || [ ! -d "$ANDROID_HOME/platforms/android-35" ]; then
  echo "Android SDK Platform 35 tidak ditemukan. Atur ANDROID_HOME." >&2
  exit 1
fi

printf 'sdk.dir=%s\n' "$ANDROID_HOME" > local.properties

# Gradle does not read proxy environment variables by itself. Pass proxy
# settings as JVM system properties without writing credentials to disk.
proxy_args=()
if [ -n "${HTTPS_PROXY:-${https_proxy:-${HTTP_PROXY:-${http_proxy:-}}}}" ]; then
  while IFS= read -r arg; do
    proxy_args+=("$arg")
  done < <(python3 - <<'PY'
import os
import urllib.parse

value = (
    os.environ.get("HTTPS_PROXY")
    or os.environ.get("https_proxy")
    or os.environ.get("HTTP_PROXY")
    or os.environ.get("http_proxy")
)
if value:
    uri = urllib.parse.urlparse(value)
    if uri.hostname and uri.port:
        for scheme in ("http", "https"):
            print(f"-D{scheme}.proxyHost={uri.hostname}")
            print(f"-D{scheme}.proxyPort={uri.port}")
            if uri.username:
                print(f"-D{scheme}.proxyUser={urllib.parse.unquote(uri.username)}")
            if uri.password:
                print(f"-D{scheme}.proxyPassword={urllib.parse.unquote(uri.password)}")
        print("-Dhttp.nonProxyHosts=localhost|127.0.0.1")
        print("-Dhttps.nonProxyHosts=localhost|127.0.0.1")
PY
)
fi

trust_args=()
if [ -f "$HOME/apps/android-toolchain/egress-truststore.p12" ]; then
  trust_args=(
    "-Djavax.net.ssl.trustStore=$HOME/apps/android-toolchain/egress-truststore.p12"
    "-Djavax.net.ssl.trustStorePassword=changeit"
    "-Djavax.net.ssl.trustStoreType=PKCS12"
  )
fi
GRADLE_BIN="./gradlew"
if [ -x "$HOME/apps/android-toolchain/gradle-8.9/bin/gradle" ]; then
  GRADLE_BIN="$HOME/apps/android-toolchain/gradle-8.9/bin/gradle"
fi
export GRADLE_OPTS="$GRADLE_OPTS ${proxy_args[*]} ${trust_args[*]}"

init_args=()
if [ -d "$HOME/apps/android-toolchain/local-maven" ]; then
  init_script="$(mktemp)"
  trap 'rm -f "$init_script"' EXIT
  cat > "$init_script" <<EOF
beforeSettings { settings ->
    settings.pluginManagement.repositories {
        maven { url = uri("$HOME/apps/android-toolchain/local-maven") }
    }
    settings.dependencyResolutionManagement.repositories {
        maven { url = uri("$HOME/apps/android-toolchain/local-maven") }
    }
}
EOF
  init_args=(--init-script "$init_script")
fi

tasks=("$@")
if [ "${#tasks[@]}" -eq 0 ]; then
  tasks=(testDebugUnitTest lintDebug assembleDebug)
fi
"$GRADLE_BIN" --no-daemon "${init_args[@]}" "${tasks[@]}"
