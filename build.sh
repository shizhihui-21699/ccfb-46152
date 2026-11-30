#!/usr/bin/env bash
# 零依赖构建脚本：只需要 JDK 17+，无需 Maven/Gradle/网络。
set -euo pipefail

# 允许通过 JAVA_HOME 或常见 Homebrew 路径定位 JDK
if [[ -z "${JAVA_HOME:-}" ]]; then
  for candidate in \
    /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home \
    /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
    /usr/lib/jvm/default-java; do
    if [[ -x "$candidate/bin/javac" ]]; then
      export JAVA_HOME="$candidate"
      break
    fi
  done
fi
if [[ -z "${JAVA_HOME:-}" ]]; then
  echo "未找到 JDK，请设置 JAVA_HOME（需要 JDK 17+）" >&2
  exit 1
fi
JAVAC="$JAVA_HOME/bin/javac"
JAVA="$JAVA_HOME/bin/java"
echo "使用 JDK: $("$JAVA" -version 2>&1 | head -1)"

ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/build/classes"
rm -rf "$OUT"
mkdir -p "$OUT"

echo "==> 编译主代码"
find "$ROOT/src/main/java" -name '*.java' > "$OUT/main.sources"
"$JAVAC" -encoding UTF-8 --release 17 -d "$OUT/main" @"$OUT/main.sources"

echo "==> 编译测试"
find "$ROOT/src/test/java" -name '*.java' > "$OUT/test.sources"
"$JAVAC" -encoding UTF-8 --release 17 -cp "$OUT/main" -d "$OUT/test" @"$OUT/test.sources"

echo "==> 运行测试"
"$JAVA" -cp "$OUT/main:$OUT/test" gov.msa.cert.AllTests
