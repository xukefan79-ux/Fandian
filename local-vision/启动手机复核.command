#!/bin/zsh
set -eu
here="${0:A:h}"
tools="$here/../../../work/fandian-tools"
adb="$tools/sdk/platform-tools/adb"
[[ -x "$adb" ]] || adb="$HOME/Library/Android/sdk/platform-tools/adb"
[[ -x "$adb" ]] || adb="$(command -v adb || true)"
if [[ ! -x "$adb" ]]; then
  printf '%s\n' '找不到 Android 平台工具，请检查 Android Studio 的 SDK。'
  exit 1
fi
serial=$("$adb" devices -l | awk '$2=="device" && /usb:/ {print $1}')
if [[ -z "$serial" || "$serial" == *$'\n'* ]]; then
  printf '%s\n' '请用 USB 连接一台已允许调试的手机，再启动助手。'
  exit 1
fi
args=()
if [[ -z "${OPENAI_API_KEY:-}" ]]; then
  if [[ ! -f "$tools/.env.local" ]]; then
    printf '%s\n' '尚未完成本机密钥配置。手机的离线识别和手动记餐仍可用。'
    exit 1
  fi
  args=(--env-file "$tools/.env.local")
fi
exec /usr/bin/env python3 -B "$here/relay.py" --serial "$serial" --adb "$adb" "${args[@]}"
