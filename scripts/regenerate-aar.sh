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

# gobridge/go.mod 的 replace 使用相对路径 ../../sun-ray/xray-core，
# 要求 sun-ray 与本仓库同级目录，且 xray-core 子模块已初始化并打过补丁。
cd "$(dirname "$0")/../gobridge"

build_aar() {
  local target="$1"
  local output="$2"
  gomobile bind \
    -target="$target" \
    -androidapi 24 \
    -ldflags=-checklinkname=0 \
    -o "$output" \
    .
}

build_aar android/arm64 ../app/libs/xray.aar
build_aar android/amd64 ../app/libs/xray-x86_64.aar

echo "AAR 已生成：app/libs/xray.aar、app/libs/xray-x86_64.aar"
