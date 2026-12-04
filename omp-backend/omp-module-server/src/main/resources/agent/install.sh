#!/bin/sh
# OMP Agent 安装脚本（技术设计 7.12）
# 用法：
#   curl -fsSL http://{平台地址}/api/agent/v1/install.sh | sh -s -- \
#     --server http://{平台地址} --code {注册码} [--dir /opt/omp-agent]
# 只依赖 curl、tar、systemd；麒麟、统信、CentOS 7 上都自带。
set -eu

SERVER=""
CODE=""
DIR="/opt/omp-agent"

while [ $# -gt 0 ]; do
  case "$1" in
    --server) SERVER="$2"; shift 2 ;;
    --code)   CODE="$2"; shift 2 ;;
    --dir)    DIR="$2"; shift 2 ;;
    -h|--help)
      echo "用法: install.sh --server <平台地址> --code <注册码> [--dir <安装目录>]"
      exit 0 ;;
    *) echo "未知参数: $1"; exit 1 ;;
  esac
done

if [ -z "$SERVER" ] || [ -z "$CODE" ]; then
  echo "缺少参数，用法: install.sh --server <平台地址> --code <注册码> [--dir <安装目录>]"
  exit 1
fi

# 去掉平台地址末尾的斜杠
SERVER=$(echo "$SERVER" | sed 's:/*$::')

ARCH=$(uname -m)
case "$ARCH" in
  x86_64|amd64)  PKG_ARCH="x64" ;;
  aarch64|arm64) PKG_ARCH="arm64" ;;
  *)
    echo "不支持的 CPU 架构: $ARCH（仅支持 x86_64 与 aarch64）"
    exit 1 ;;
esac

echo "==> 平台地址: $SERVER"
echo "==> 安装目录: $DIR"
echo "==> CPU 架构: $ARCH（使用 $PKG_ARCH 包）"

command -v curl >/dev/null 2>&1 || { echo "缺少 curl，请先安装"; exit 1; }
command -v tar  >/dev/null 2>&1 || { echo "缺少 tar，请先安装"; exit 1; }

mkdir -p "$DIR"
TMP_PKG=$(mktemp /tmp/omp-agent-XXXXXX.tar.gz)
trap 'rm -f "$TMP_PKG"' EXIT

echo "==> 下载 Agent 安装包"
curl -fsSL "$SERVER/api/agent/v1/packages/$PKG_ARCH/download" -o "$TMP_PKG"

echo "==> 解压"
tar -xzf "$TMP_PKG" -C "$DIR"

cat > "$DIR/agent.properties" <<EOF
omp.agent.server=$SERVER
omp.agent.code=$CODE
omp.agent.workDir=$DIR/.work
EOF
chmod 600 "$DIR/agent.properties"

if [ -d /run/systemd/system ]; then
  echo "==> 注册 systemd 服务"
  cat > /etc/systemd/system/omp-agent.service <<EOF
[Unit]
Description=OMP Agent
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
WorkingDirectory=$DIR
ExecStart=$DIR/runtime/bin/java -jar $DIR/agent.jar --config $DIR/agent.properties
Restart=always
RestartSec=10
LimitNOFILE=65535

[Install]
WantedBy=multi-user.target
EOF
  systemctl daemon-reload
  systemctl enable omp-agent >/dev/null 2>&1 || true
  systemctl restart omp-agent
  echo "==> 已启动，查看状态: systemctl status omp-agent"
else
  echo "==> 未检测到 systemd，请手工启动："
  echo "    cd $DIR && ./runtime/bin/java -jar agent.jar --config $DIR/agent.properties"
fi

echo "==> 安装完成。回到平台刷新服务器列表，该服务器会自动出现。"
