#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SRC_DIR="$ROOT_DIR/src/main/java"
RES_DIR="$ROOT_DIR/src/main/resources"
BUILD_DIR="$ROOT_DIR/build"
CLASSES_DIR="$BUILD_DIR/classes"
OUT_DIR="$BUILD_DIR/libs"

MC_HOME="${MC_HOME:-$HOME/.sklauncher}"
if [[ ! -d "$MC_HOME/versions" && -d "$HOME/.minecraft/versions" ]]; then
    MC_HOME="$HOME/.minecraft"
fi

if [[ -z "${MC_VERSION:-}" ]]; then
    MC_VERSION="$(find "$MC_HOME/versions" -maxdepth 1 -mindepth 1 -type d \
        \( -name '26.4' -o -name '26.4.[0-9]*' \) -printf '%f\n' 2>/dev/null | sort -V | tail -n 1 || true)"
fi
MC_VERSION="${MC_VERSION:-26.4.1}"

MC_JAR="$MC_HOME/versions/$MC_VERSION/$MC_VERSION.jar"
MC_JSON="$MC_HOME/versions/$MC_VERSION/$MC_VERSION.json"
if [[ ! -f "$MC_JAR" || ! -f "$MC_JSON" ]]; then
    echo "ERROR: Minecraft $MC_VERSION JAR/JSON not found at: $MC_JAR" >&2
    exit 1
fi

FABRIC_JSON="$(find "$MC_HOME/versions" -maxdepth 2 -type f -name "fabric-loader-*-${MC_VERSION}.json" 2>/dev/null | sort -V | tail -n 1 || true)"
if [[ -z "$FABRIC_JSON" || ! -f "$FABRIC_JSON" ]]; then
    echo "ERROR: fabric-loader-*-${MC_VERSION}.json not found in: $MC_HOME/versions" >&2
    exit 1
fi

JDK_BIN=""
if [[ -x "/usr/lib/jvm/java-27-openjdk/bin/javac" ]]; then
    JDK_BIN="/usr/lib/jvm/java-27-openjdk/bin"
elif [[ -x "/usr/lib/jvm/java-25-openjdk/bin/javac" ]]; then
    JDK_BIN="/usr/lib/jvm/java-25-openjdk/bin"
elif [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/javac" ]]; then
    JDK_BIN="$JAVA_HOME/bin"
else
    JDK_BIN="$(dirname "$(command -v javac)")"
fi

JAVAC="$JDK_BIN/javac"
JAR_TOOL="$JDK_BIN/jar"

MOD_ID="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1], encoding="utf-8"))["id"])' "$RES_DIR/fabric.mod.json")"
MOD_VERSION="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1], encoding="utf-8"))["version"])' "$RES_DIR/fabric.mod.json")"
OUT_JAR="$OUT_DIR/${MOD_ID}-mc26.4.x-${MOD_VERSION}.jar"

echo "[SDL3-X11-Fix] JDK: $("$JAVAC" -version 2>&1)"
echo "[SDL3-X11-Fix] MC Jar: $MC_JAR"
echo "[SDL3-X11-Fix] Fabric JSON: $FABRIC_JSON"

rm -rf "$CLASSES_DIR"
mkdir -p "$CLASSES_DIR" "$OUT_DIR"

CP_FILE="$BUILD_DIR/classpath.txt"
SRC_FILE="$BUILD_DIR/sources.txt"

python3 - "$MC_HOME" "$MC_JAR" "$MC_JSON" "$FABRIC_JSON" > "$CP_FILE" << 'EOF'
import json
import os
import sys

mc_home, mc_jar, mc_json, fabric_json = sys.argv[1:5]
entries = [mc_jar]
seen = {os.path.realpath(mc_jar)}

def add_jar(p):
    rp = os.path.realpath(p)
    if os.path.isfile(p) and rp not in seen:
        seen.add(rp)
        entries.append(p)

for jf in (fabric_json, mc_json):
    with open(jf, encoding="utf-8") as f:
        data = json.load(f)
    for lib in data.get("libraries", []):
        rules = lib.get("rules")
        allowed = True
        if rules:
            allowed = False
            for r in rules:
                os_name = r.get("os", {}).get("name")
                if r.get("action") == "allow" and (os_name is None or os_name == "linux"):
                    allowed = True
                elif r.get("action") == "disallow" and os_name == "linux":
                    allowed = False
        if not allowed:
            continue
        rel = lib.get("downloads", {}).get("artifact", {}).get("path")
        if not rel and "name" in lib:
            parts = lib["name"].split(":")
            if len(parts) >= 3:
                g, a, v = parts[0], parts[1], parts[2]
                rel = f"{g.replace('.', '/')}/{a}/{v}/{a}-{v}.jar"
        if rel:
            add_jar(os.path.join(mc_home, "libraries", rel))

print(":".join(entries))
EOF

cd "$ROOT_DIR"
find "src/main/java" -type f -name '*.java' | sort > "$SRC_FILE"
SRC_COUNT="$(wc -l < "$SRC_FILE")"
echo "[SDL3-X11-Fix] Compiling $SRC_COUNT Java source file(s)..."

"$JAVAC" \
    --release 25 \
    -encoding UTF-8 \
    -Xlint:all \
    -cp "$(cat "$CP_FILE")" \
    -d "$CLASSES_DIR" \
    "@$SRC_FILE"

cp -r "$RES_DIR"/. "$CLASSES_DIR"/

rm -f "$OUT_JAR"
"$JAR_TOOL" --create --file "$OUT_JAR" -C "$CLASSES_DIR" .

echo "[SDL3-X11-Fix] Build complete: $OUT_JAR"
