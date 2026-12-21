#!/bin/sh
# OpsDeck Agent 安装脚本（技术设计 7.12）
# 用法：
#   curl -fsSL http://{平台地址}/api/agent/v1/install.sh | sh -s -- \
#     --server http://{平台地址} --code {注册码} [--port 9781] [--dir /opt/opsdeck-agent]
# 只依赖 curl、tar、systemd；麒麟、统信、CentOS 7 上都自带。
set -eu

SERVER=""
CODE=""
PORT="9781"
DIR="/opt/opsdeck-agent"

while [ $# -gt 0 ]; do
  case "$1" in
    --server) SERVER="$2"; shift 2 ;;
    --code)   CODE="$2"; shift 2 ;;
    --port)   PORT="$2"; shift 2 ;;
    --dir)    DIR="$2"; shift 2 ;;
    -h|--help)
      echo "用法: install.sh --server <平台地址> --code <注册码> [--port 9781] [--dir <安装目录>]"
      exit 0 ;;
    *) echo "未知参数: $1"; exit 1 ;;
  esac
done

if [ -z "$SERVER" ] || [ -z "$CODE" ]; then
  echo "缺少参数，用法: install.sh --server <平台地址> --code <注册码> [--port 9781] [--dir <安装目录>]"
  exit 1
fi

case "$PORT" in
  ''|*[!0-9]*) echo "端口不合法: $PORT"; exit 1 ;;
esac
if [ "$PORT" -lt 1 ] || [ "$PORT" -gt 65535 ]; then
  echo "端口必须在 1~65535 之间: $PORT"; exit 1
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
echo "==> 监听端口: $PORT"
echo "==> CPU 架构: $ARCH（使用 $PKG_ARCH 包）"

command -v curl >/dev/null 2>&1 || { echo "缺少 curl，请先安装"; exit 1; }
command -v tar  >/dev/null 2>&1 || { echo "缺少 tar，请先安装"; exit 1; }

# 端口被占用时提前退出，避免 systemd 反复重启失败
if command -v ss >/dev/null 2>&1; then
  if ss -lnt 2>/dev/null | awk '{print $4}' | grep -qE "[:.]$PORT\$"; then
    echo "端口 $PORT 已被占用，请换一个端口后重试"
    exit 1
  fi
fi

mkdir -p "$DIR"
TMP_PKG=$(mktemp /tmp/opsdeck-agent-XXXXXX.tar.gz)
trap 'rm -f "$TMP_PKG"' EXIT

echo "==> 查询安装包信息"
PKG_INFO=$(curl -fsSL "$SERVER/api/agent/v1/package?arch=$PKG_ARCH")
EXPECTED_MD5=$(echo "$PKG_INFO" | sed -n 's/.*"md5":"\([^"]*\)".*/\1/p')
if [ -z "$EXPECTED_MD5" ]; then
  echo "无法获取 $PKG_ARCH 安装包的 MD5，请确认平台已放置安装包"
  exit 1
fi

echo "==> 下载 Agent 安装包"
curl -fsSL "$SERVER/api/agent/v1/package/download?arch=$PKG_ARCH" -o "$TMP_PKG"

if command -v md5sum >/dev/null 2>&1; then
  ACTUAL_MD5=$(md5sum "$TMP_PKG" | awk '{print $1}')
  if [ "$ACTUAL_MD5" != "$EXPECTED_MD5" ]; then
    echo "安装包校验失败：期望 $EXPECTED_MD5，实际 $ACTUAL_MD5"
    exit 1
  fi
else
  echo "==> 未找到 md5sum，跳过安装包校验"
fi

echo "==> 解压"
tar -xzf "$TMP_PKG" -C "$DIR"

cat > "$DIR/agent.properties" <<EOF
opsdeck.agent.server=$SERVER
opsdeck.agent.code=$CODE
opsdeck.agent.port=$PORT
opsdeck.agent.workDir=$DIR/.work
EOF
chmod 600 "$DIR/agent.properties"

if [ -d /run/systemd/system ]; then
  echo "==> 注册 systemd 服务"
  cat > /etc/systemd/system/opsdeck-agent.service <<EOF
[Unit]
Description=OpsDeck Agent
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
WorkingDirectory=$DIR
ExecStart=$DIR/runtime/bin/java -jar $DIR/agent.jar --config $DIR/agent.properties
Restart=always
RestartSec=10
# 关键：默认 control-group 会在重启 Agent 时连带杀掉它启动的业务进程
KillMode=process
LimitNOFILE=65535

[Install]
WantedBy=multi-user.target
EOF
  systemctl daemon-reload
  systemctl enable opsdeck-agent >/dev/null 2>&1 || true
  systemctl restart opsdeck-agent
  echo "==> 已启动，查看状态: systemctl status opsdeck-agent"
else
  echo "==> 未检测到 systemd，请手工启动："
  echo "    cd $DIR && ./runtime/bin/java -jar agent.jar --config $DIR/agent.properties"
fi

echo "==> 安装完成。回到平台刷新服务器列表，该服务器会自动出现。"
echo "==> 请确认平台能访问本机 $PORT 端口（防火墙 / 安全组 / SELinux）。"
