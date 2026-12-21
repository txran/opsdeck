#!/bin/sh
# 在容器内执行：编译 agent、jlink 出裁剪运行时、打成 tar.gz（技术设计 7.12）
# 由 build.sh 调用，不直接执行。
#
# 环境变量：
#   ARCH     目标架构标识（x64 / arm64），只用于输出文件名
#   VERSION  Agent 版本，用于输出文件名
#   OUT_DIR  产物输出目录（容器内路径）
set -eu

ARCH="${ARCH:?缺少 ARCH}"
VERSION="${VERSION:?缺少 VERSION}"
OUT_DIR="${OUT_DIR:-/out}"

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SRC_DIR"

echo "==> 编译 agent"
mvn -B -q -DskipTests package
test -f target/agent.jar || { echo "编译产物缺失：target/agent.jar"; exit 1; }

echo "==> 生成裁剪运行时（jlink）"
rm -rf build/runtime
# 模块按 jdeps 的实测结果来：java.desktop 是 Jackson 反射用的，java.sql 是 Jackson 依赖里引到，
# java.net.http 给 HttpClient，jdk.management 给 OperatingSystemMXBean，jdk.crypto.ec 给 TLS 的 EC 套件
jlink \
  --add-modules java.base,java.desktop,java.logging,java.management,jdk.management,java.net.http,java.naming,java.sql,jdk.crypto.ec,jdk.httpserver,jdk.unsupported \
  --strip-debug \
  --no-header-files \
  --no-man-pages \
  --compress=zip-6 \
  --output build/runtime

echo "==> 自检：运行时能否启动"
build/runtime/bin/java -version

echo "==> 组装安装包"
rm -rf build/pkg
mkdir -p build/pkg/bin
cp target/agent.jar build/pkg/agent.jar
cp -R build/runtime build/pkg/runtime
cp install-example.properties build/pkg/agent.properties.example

cat > build/pkg/bin/agent.sh <<'LAUNCHER'
#!/bin/sh
# 前台启动 Agent，便于容器或非 systemd 环境使用
DIR=$(cd "$(dirname "$0")/.." && pwd)
exec "$DIR/runtime/bin/java" -jar "$DIR/agent.jar" --config "${1:-$DIR/agent.properties}"
LAUNCHER
chmod +x build/pkg/bin/agent.sh

mkdir -p "$OUT_DIR"
PKG="opsdeck-agent-${VERSION}-linux-${ARCH}.tar.gz"
tar -czf "$OUT_DIR/$PKG" -C build/pkg .
echo "==> 已生成 $OUT_DIR/$PKG"
ls -lh "$OUT_DIR/$PKG"
