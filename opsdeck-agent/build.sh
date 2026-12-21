#!/usr/bin/env bash
# OpsDeck Agent 双架构打包（技术设计 7.12、T-08）
#
# 用法：
#   ./build.sh            # 两个架构都打
#   ./build.sh x64        # 只打 x86_64（CentOS 7 及以上）
#   ./build.sh arm64      # 只打 aarch64（麒麟、统信）
#
# 产物：
#   opsdeck-agent/dist/opsdeck-agent-<版本>-linux-<arch>.tar.gz
#   并自动复制一份到平台分发目录 ../.run/.work/agent/（可用 OUT_AGENT_DIR 覆盖）
#
# 为什么必须在容器里构建：
#   jlink 只能生成「与执行它的 JDK 同平台」的运行时，在 macOS 上打不出 Linux 的包；
#   而目标机最老是 CentOS 7（glibc 2.17），只能在同代环境里链接，不能用新系统的 JDK。
#   所以这里用官方 JDK 21 镜像（Debian 基底，向前兼容 CentOS 7）跑 x64 包；
#   arm64 用同镜像的 arm64 变体，依赖宿主机的 binfmt/qemu（Docker Desktop 默认已开启）。
set -euo pipefail

cd "$(dirname "$0")"

VERSION=$(sed -n 's:.*<version>\(.*\)</version>.*:\1:p' pom.xml | head -1)
VERSION=${VERSION:-1.0.0}
OUT_DIR="$(pwd)/dist"
OUT_AGENT_DIR="${OUT_AGENT_DIR:-$(pwd)/../.run/.work/agent}"
IMAGE="${IMAGE:-maven:3.9-eclipse-temurin-21}"

build_one() {
  local arch=$1
  local platform
  case "$arch" in
    x64)   platform="linux/amd64" ;;
    arm64) platform="linux/arm64" ;;
    *) echo "不支持的架构：$arch（只支持 x64 / arm64）"; exit 1 ;;
  esac

  echo "==> 构建 $arch（$platform，镜像 $IMAGE）"
  docker run --rm \
    --platform "$platform" \
    -v "$(pwd)":/src:delegated \
    -v "$HOME/.m2":/root/.m2 \
    -v "$OUT_DIR":/out \
    -e ARCH="$arch" \
    -e VERSION="$VERSION" \
    -e OUT_DIR=/out \
    -w /src \
    "$IMAGE" \
    sh /src/build-inner.sh

  # 打出来的 JDK 是 Debian 基底，目标机若是 CentOS 7 需确认 glibc 版本不低于 2.17；
  # 容器里已经在生成后跑了 java -version，能起来就说明运行时自洽。
}

mkdir -p "$OUT_DIR"

if [ $# -eq 0 ]; then
  build_one x64
  build_one arm64
else
  for arch in "$@"; do
    build_one "$arch"
  done
fi

mkdir -p "$OUT_AGENT_DIR"
cp -f "$OUT_DIR"/opsdeck-agent-"$VERSION"-linux-*.tar.gz "$OUT_AGENT_DIR"/ 2>/dev/null || true

echo
echo "==> 产物"
ls -lh "$OUT_DIR"/opsdeck-agent-*-linux-*.tar.gz
echo "==> 已复制到平台分发目录：$OUT_AGENT_DIR"
echo "==> 平台重启后可在「服务器 - 生成注册码」页面看到安装命令"
