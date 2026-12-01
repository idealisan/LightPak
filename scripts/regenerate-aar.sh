#!/usr/bin/env bash
# 重新生成 gomobile AAR。所有工具版本固定，禁止使用 @latest。
set -euo pipefail

date "+%Y-%m-%d %H:%M:%S"

export ANDROID_HOME=/Users/songcheng/Library/Android/sdk
export ANDROID_SDK_ROOT="$ANDROID_HOME"
# NDK 版本固定（与 AGENTS.md 一致），升级需同步更新本文档并重新生成 AAR。
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/29.0.14033849"
if [ ! -d "$ANDROID_NDK_HOME" ]; then
  echo "找不到 NDK：$ANDROID_NDK_HOME" >&2
  exit 1
fi
export GOTOOLCHAIN=go1.27.3
export JAVA_HOME=/Users/songcheng/Library/Java/JavaVirtualMachines/corretto-17.0.7/Contents/Home
export PATH="/Users/songcheng/go/bin:$PATH"

# 与 gobridge/go.mod 的 tool 指令保持一致。
GOMOBILE_VERSION="v0.0.0-20261117202452-47699113848a"

go install "golang.org/x/mobile/cmd/gomobile@${GOMOBILE_VERSION}"
# 固定版本的 gomobile init 没有 -ndk 参数，通过 ANDROID_NDK_HOME 环境变量定位 NDK。
gomobile init

cd "$(dirname "$0")/../gobridge"
gomobile bind \
  -target=android/arm64 \
  -androidapi 24 \
  -ldflags=-checklinkname=0 \
  -o ../app/libs/xray.aar \
  .

echo "AAR 已生成：app/libs/xray.aar"
