#!/usr/bin/env bash
# app/tools/uniapp-test.sh — jc-oa app（经典 uni-app Vue3 CLI 工程）HBuilderX 真机链唯一入口
#
# 为什么存在: HBuilderX cli 的退出码恒 0 (实测), 成败只能看输出里的 `error:` 行;
# 且 HBuilderX 必须在跑、项目必须已导入、无热重载 —— 这些前置与判定手工必漏,
# 本脚本把前置 (进程/导入/死项目清理) 与判定 (扫 error: 行 / 退出码) 编码成机器执行。
# 任何 agent/人对 app/ 的 HBuilderX CLI 操作一律走这里, 禁止裸敲 $HX 命令。
#
# 与 harness 门禁的关系: App 端编译的权威闸在 harness app.full.build (pnpm build:app),
# 本工具 compile 默认跑同一编译作本地快速验证; HBuilderX cli 只负责真机链 (run/log/shot)。
#
# 用法/子命令见 usage() (不带参数跑即打印)。
# 退出码: 0 = 通过/成功; 1 = 失败或拦截; 2 = 用法错
#
# 坑 (实测沉淀, 改前先读):
#   · cli 一切命令退出码恒 0, 判定只看输出文本, 不看 $?
#   · HBuilderX 对 cli 工程的 vue3 识别只认 vite.config.js/.ts (5.33 硬编码) —— 本工程真配置是
#     vite.config.mts, 仓库里的 vite.config.ts 只是为 HBuilderX 识别垫的壳, 各 uni 脚本因此显式 --config
#   · HBuilderX 白名单 map (HX_PLUGIN_PATHS) 缺 compile-typescript, 且改 HBuilderX 本体会被其
#     防篡改自检还原 (2026-10-27 实测弹「检测到插件 uniapp-extension 代码被篡改」) —— 根治走项目侧:
#     pnpm patch uni-cli-shared 让 pluginPaths 三级回退 (map→UNI_HBUILDERX_PLUGINS→本机 HX 插件目录),
#     check 有探针; 缺失表现为「预编译器错误…已停止运行」
#   · 设备序列号从 devices list 输出的【】里提取, 不写死
#   · Dock/Launchpad 唤起的 HBuilderX 拿不到 nvm 的 node (PATH 不含 ~/.nvm/...), 编译报
#     「cli项目运行依赖本地的Nodejs环境」— 修法: HX 设置→运行配置→Node 路径填 nvm node
#     绝对路径 (一次性, 持久化在 HX 配置里), 2026-10-28 实测生效; 本脚本 open -a 唤起同走此配置
#   · pack --precheck/--skipPrecheck 仅支持 uni-app x 项目, 经典 uni-app 传入即被拒
#     (2026-10-28 实测), 故本脚本不设 precheck 子命令, 打包前校验由 compile --hx 承担
#   · 本机 bash 3.2: 不用关联数组 / ${var,,} 等新语法, 变量名全 ASCII
#   · run 的 bash 不退出 ≠ 卡死: 运行模式编译服务 (vite dev server) 常驻; 但下一轮 run 起新编译
#     会死等锁卡死在「HBuilderX Version」行 —— 重跑前先 pgrep -f vite-plugin-uni | xargs kill -9
#     (2026-10-28 实测两次卡死同因)
set -uo pipefail

# 平台分支 (2026-11-27 Windows 适配刀): macOS 原路径保留; Windows 按环境变量 OA_HX_HOME 解析
	case "$(uname -s)" in
	  MINGW*|MSYS*|CYGWIN*) IS_WIN=1 ;;
	  *) IS_WIN=0 ;;
	esac
	if (( IS_WIN )); then
	  HX_HOME="${OA_HX_HOME:-D:\\HBuilderX}"
	  HX_HOME="$(cygpath -u "$HX_HOME")"        # D:\HBuilderX → /d/HBuilderX
	  HX="$HX_HOME/cli.exe"
	  HX_INI="$APPDATA/HBuilder X/HBuilder X.ini"
	  HX_PLUGINS="$HX_HOME/plugins"
	else
	  HX="/Applications/HBuilderX.app/Contents/MacOS/cli"
	  HX_INI="$HOME/Library/Application Support/HBuilder X/HBuilder X.ini"
	  HX_PLUGINS="/Applications/HBuilderX.app/Contents/HBuilderX/plugins"
	fi
	HX_START_TIMEOUT=30
DEFAULT_PKG="com.gatrondata.oa"
# push-test 的远端 (Linux 机) 与槽位库; relay 凭据在目标机 server/dev-env.local, 不入仓
PUSH_SSH="${JC_OA_PUSH_SSH:-${OA_REMOTE_SSH:-}}"
PUSH_DIR="${JC_OA_REMOTE_DIR:-${OA_REMOTE_DIR:-}}"
PUSH_DB="${JC_OA_PUSH_DB:-oa-dev}"

APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REPO="$(cd "$APP_DIR/.." && pwd)"
PROJ="$APP_DIR"

usage() {
  cat >&2 <<'USAGE_EOF'
用法: bash app/tools/uniapp-test.sh <子命令> [参数] [--project <app目录绝对路径>]
子命令:
  check                        自检: HBuilderX/登录态/项目导入/设备列表/BASE_URL 解析值 (只读)
  compile [--clean] [--hx]     编译闸: 默认 vite 侧 pnpm build:app (退出码可信, 与 harness
                               app.full.build 同一编译); --hx = HBuilderX cli 源码编译冒烟
                               (复现 GUI 运行路径, 判定扫 error: 行); --clean = 清 dist 重编
  run [--ios] [--custom] [--device <序列号>]
                               HBuilderX 编译并运行到真机 (原生日志开启); 默认 Android,
                               --ios = iOS 真机; --custom = 自定义基座 (先 base build 制作)
  log [--ios] [--mode full|lastBuild|prevBuild] [--device <序列号>]   回显真机日志 (默认 full)
  shot --saveFile <路径> [--device <序列号>]                  真机截图 (adb 直截; cli screencap 只认 uni-app x)
  push-test --title <标题> --content <内容> [--cid <id>]     经 uniCloud relay 发一条测试推送 (用户手动发起);
                               --cid 缺省自动查槽位库最新活跃 cid (JC_OA_PUSH_SSH/JC_OA_PUSH_DB 可覆盖远端)
  base info [--platform android|ios-iPhone]   基座信息查询 (免费只读, 默认 android)
  base build [--yes-i-know-cost]              制作 Android 自定义调试基座 (钦定包名+DCloud 云端
                               证书, 等价 GUI「制作自定义调试基座」) — 危险动作, 消耗云端打包次数
  pack [--config <json绝对路径>] [--yes-i-know-cost]
                               Android 正式云打包 (钦定包名+云端证书) — 危险动作;
                               --config = 全量配置 json (iOS/自有证书等场景; 含密码时放本机不入库)
  publish [--yes-i-know-cost]  生成本地打包 App 资源 — 危险动作, 无确认参数即拒绝
登录: cli 登录态自动探针 (user info); 未登录时读 app/hx-auth.local 的
      HX_CLI_USER=/HX_CLI_PASS= 两行自动 login (该文件 *.local 已 gitignore, 不入库)
注: 云打包预校验 (pack --precheck) 仅支持 uni-app x 项目, 经典 uni-app 无此步骤, 故不设
退出码: 0 = 通过/成功; 1 = 失败或拦截; 2 = 用法错
USAGE_EOF
  exit 2
}

die() { echo "拦截: $*" >&2; exit 1; }

# ---- 公共前置 -------------------------------------------------------------

hx_running() {  # 平台进程探针: Windows tasklist (进程名 HBuilderX.exe), macOS pgrep -x
  if (( IS_WIN )); then
    tasklist 2>/dev/null | grep -qi "HBuilderX.exe"
  else
    pgrep -x HBuilderX >/dev/null 2>&1
  fi
}
hx_pid() {  # 平台 pid 探针 (check 回显用)
  if (( IS_WIN )); then
    tasklist 2>/dev/null | grep -i "HBuilderX.exe" | head -1 | awk '{print $2}'
  else
    pgrep -x HBuilderX | head -1
  fi
}
ensure_hx() {  # HBuilderX 进程活着; 不在则唤起并轮询等起
  hx_running && return 0
  echo "HBuilderX 未运行, 唤起 (最多 ${HX_START_TIMEOUT}s)..."
  if (( IS_WIN )); then
    ( cd "$HX_HOME" && cmd.exe /c start "" "HBuilderX.exe" ) >/dev/null 2>&1 &
  else
    open -a HBuilderX
  fi
  local waited=0
  while (( waited < HX_START_TIMEOUT )); do
    hx_running && return 0
    sleep 2
    waited=$((waited + 2))
  done
  die "HBuilderX 唤起超时 (${HX_START_TIMEOUT}s), 手动打开后再试"
}

import_proj() {  # 幂等导入: 首次输出「正在导入项目.../项目导入成功」, 重入只输出「项目导入成功」
  local out
  out=$("$HX" project open --path "$PROJ" 2>&1)
  echo "$out" | grep -q "项目导入成功" || die "project open 失败: $out"
}

clean_dead_projects() {  # ini 里 projects\N\path 指向已不存在目录的条目 = 死项目, project close 摘掉
  local dead p
  [[ -f $HX_INI ]] || return 0
  # 先一次收集全部死路径再逐个 close: close 后 ini 会被 HBuilderX 重写, 边读边关会错位
  dead=$(grep '^projects\\[0-9]*\\path=' "$HX_INI" 2>/dev/null | cut -d= -f2- | sort -u || true)
  [[ -n $dead ]] || return 0
  while IFS= read -r p; do
    [[ -n $p && -e $p ]] && continue          # 活项目不动
    [[ $p == "$PROJ" ]] && continue           # 保险: 永不 close 本项目
    echo "清理死项目登记: $p (目录已不存在)"
    "$HX" project close --path "$p" >/dev/null 2>&1 || true
  done <<< "$dead"
}

ensure_login() {  # 登录态探针: user info 已登录即回; 未登录读 hx-auth.local 自动 login (无人值守兜底)
  local out authfile="$APP_DIR/hx-auth.local" user pass
  out=$("$HX" user info 2>&1)
  # 5.39 起 user info 只回显账号邮箱 (无 :OK 尾行); 兼容旧版 :OK
  if echo "$out" | grep -Eq ':OK|@'; then
    echo "登录态: $(echo "$out" | head -1 | sed 's/^[0-9]*://')"
    return 0
  fi
  [[ -f $authfile ]] || die "cli 未登录且 $authfile 不存在 — 建该文件写 HX_CLI_USER=/HX_CLI_PASS= 两行 (*.local 不入库), 或 HX GUI 登录一次"
  user=$(grep '^HX_CLI_USER=' "$authfile" | tail -1 | cut -d= -f2-)
  pass=$(grep '^HX_CLI_PASS=' "$authfile" | tail -1 | cut -d= -f2-)
  [[ -n $user && -n $pass ]] || die "$authfile 缺 HX_CLI_USER 或 HX_CLI_PASS 行"
  out=$("$HX" user login --username "$user" --password "$pass" 2>&1)
  # 5.39 起 user login 成功静默, 以 user info 回显账号为准
  if ! echo "$out" | grep -q ':OK' && ! "$HX" user info 2>&1 | grep -Eq ':OK|@'; then
    die "user login 失败 (账号或密码错?): $out"
  fi
  echo "cli 已登录: $user"
}

common_ready() {
  ensure_hx
  ensure_login
  import_proj
  clean_dead_projects
}

first_device_id() {  # $1 = devices list 平台值 (android / ios-iPhone); 输出 `<时间> <设备名>【<序列号>】` 取第一个
  local out
  out=$("$HX" devices list --platform "${1:-android}" 2>&1)
  echo "$out" | sed -n 's/.*【\([^】]*\)】.*/\1/p' | head -1
}

resolve_device() {  # $1 = --device 覆盖值 (可空); $2 = 平台值; 空则现查, 查不到 = 拦截
  local id=${1:-} plat=${2:-android}
  if [[ -n $id ]]; then
    echo "$id"
    return 0
  fi
  id=$(first_device_id "$plat")
  [[ -n $id ]] || die "devices list 无平台 $plat 的设备 — 真机未连/未授权, 接好后再试 (或 --device <序列号> 指定)"
  echo "$id"
}

# ---- 子命令 ---------------------------------------------------------------

cmd_check() {
  common_ready
  echo "== HBuilderX: 运行中 (pid $(hx_pid))"
  echo "== 项目导入:"
  "$HX" project list 2>&1
  echo "== 设备列表 (Android):"
  "$HX" devices list --platform android 2>&1
  echo "== 设备列表 (iOS 真机):"
  "$HX" devices list --platform ios-iPhone 2>&1
  echo "== BASE_URL (VITE_API_BASE, 定义在 src/api/http.ts):"
  local f found=0 val
  for f in .env .env.local .env.development .env.development.local .env.production .env.production.local; do
    if [[ -f "$APP_DIR/$f" ]]; then
      val=$(grep '^VITE_API_BASE=' "$APP_DIR/$f" 2>/dev/null | tail -1 | cut -d= -f2-)
      if [[ -n $val ]]; then
        echo "  $f: $val"
        found=1
      fi
    fi
  done
  if (( ! found )); then
    echo "  未设 VITE_API_BASE — 回落 http.ts 默认 http://localhost:8083 (槽 1 api)"
    echo "  提醒: 真机连不上 localhost, 联调须 VITE_API_BASE=http://<dev机IP>:8083 (写 app/.env.development.local 或构建环境变量)"
  fi
  if git -C "$REPO" diff --quiet -- app/src/api/http.ts 2>/dev/null; then
    echo "== http.ts 脏状态: 干净 (与 HEAD 一致)"
  else
    echo "警告: src/api/http.ts 已被改动未还原 — 测试完必须还原, 收工门禁不许带脏" >&2
  fi
  echo "== 编译插件根治探针 (项目侧补丁, 不碰 HBuilderX 本体):"
  local ppj="$APP_DIR/node_modules/@dcloudio/uni-cli-shared/dist/hbx/pluginPaths.js"
  if [[ -f $ppj ]] && grep -q 'jc-oa' "$ppj"; then
    echo "  项目侧补丁: 在位 (pluginPaths 三级回退已生效)"
  else
    echo "  项目侧补丁: 缺失! cli 源码编译会报「预编译器错误…已停止运行」— 按 skill uniapp-test 铁律2 重做 pnpm patch" >&2
  fi
  if [[ -d "$HX_PLUGINS/compile-typescript" ]]; then
    echo "  HX 插件目录: compile-typescript 在位"
  else
    echo "  HX 插件目录: 缺失 — HBuilderX 插件管理里装 compile-typescript 后重试" >&2
  fi
}

cmd_compile() {
  local clean=0 use_hx=0 extra
  for extra in "$@"; do
    case $extra in
      --clean) clean=1 ;;
      --hx) use_hx=1 ;;
      *) usage ;;
    esac
  done
  if (( use_hx )); then
    common_ready
    local logfile="/tmp/uniapp-compile-$(basename "$PROJ").log"
    local clean_flag=()
    if (( clean )); then clean_flag=(--cleanCache true); fi
    echo "编译闸 (HBuilderX cli 源码编译冒烟$( (( clean )) && echo ', 全量重编' )): $PROJ"
    echo "日志: $logfile"
    # cli 退出码恒 0, 判定只看落盘日志里的 error: 行; -e 会误伤, 故全程不开
    "$HX" launch app-android --project "$PROJ" --compile true ${clean_flag[@]+"${clean_flag[@]}"} 2>&1 | tee "$logfile"
    local errs
    # cli 失败有两种输出: 编译期 `error:` 行, 与中文失败文案 (「编译失败。」/「缺少编译器模块」/
    # 「预编译器错误」, 不带 error: 行) —— 只扫 error: 会假绿 (2026-10-27 实测踩过), 故两扫
    errs=$(grep -Ein 'error:|编译失败|缺少编译器模块|预编译器错误' "$logfile" || true)
    if [[ -n $errs ]]; then
      echo "编译闸: 失败 — $logfile 命中失败特征 (文件:行号):" >&2
      echo "$errs" >&2
      exit 1
    fi
    echo "编译闸: 通过 (无 error:/失败文案行)"
  else
    if ! command -v pnpm >/dev/null 2>&1; then
      die "pnpm 不在 PATH — nvm 环境请先带 PATH 再跑"
    fi
    if (( clean )); then rm -rf "$APP_DIR/dist"; fi
    echo "编译闸 (vite 侧, 与 harness app.full.build 同一编译): $PROJ"
    (cd "$APP_DIR" && pnpm run build:app) || { echo "编译闸: 失败 (pnpm build:app 退出非 0)" >&2; exit 1; }
    echo "编译闸: 通过"
  fi
}

# HBuilderX 自带 iOS 标准基座未签名, 真机不可运行; 用本机证书重签为项目包名 (Cache 到 HX 目录, 参考 GUI「使用 Apple 证书签名」)
ensure_ios_signed_base() {
  local base_dir="/Applications/HBuilderX.app/Contents/HBuilderX/plugins/launcher/base"
  local signed="$base_dir/iPhone_base_signed.ipa"
  [[ -f $signed ]] && return 1   # 已存在 (返回值 1 = 本轮未新签)
  [[ -f "$APP_DIR/pack-ios.local" ]] || die "缺少 $APP_DIR/pack-ios.local (含 ios.profile/certfile/certpassword), 无法本机重签标准基座"
  local vals profile cert pass
  vals=$(python3 -c 'import json,sys; c=json.load(open(sys.argv[1]))["ios"]; print("\n".join([c["profile"], c["certfile"], c["certpassword"]]))' "$APP_DIR/pack-ios.local") || die "解析 pack-ios.local 失败"
  { IFS= read -r profile; IFS= read -r cert; IFS= read -r pass; } <<< "$vals"
  local zsign="/Applications/HBuilderX.app/Contents/HBuilderX/plugins/launcher-tools/tools/zsign"
  [[ -x $zsign ]] || die "找不到 HBuilderX zsign: $zsign"
  local work; work=$(mktemp -d /tmp/hxbase.XXXXXX)
  unzip -q "$base_dir/iPhone_base.ipa" -d "$work" || { rm -rf "$work"; die "解包标准基座失败"; }
  "$zsign" -f -q -p "$pass" -b "$DEFAULT_PKG" -k "$cert" -m "$profile" -o "$signed" "$work" || { rm -rf "$work"; die "zsign 重签标准基座失败"; }
  rm -rf "$work"
  echo "标准基座: 已用本机证书重签 -> $signed"
  return 0
}

cmd_run() {
  local dev="" is_ios=0 is_custom=0 page_path="" page_query=""
  while (( $# > 0 )); do
    case $1 in
      --device) dev=${2:-}; shift 2 ;;
      --ios) is_ios=1; shift ;;
      --custom) is_custom=1; shift ;;
      --page) page_path=${2:-}; shift 2 ;;
      --page-query) page_query=${2:-}; shift 2 ;;
      *) usage ;;
    esac
  done
  local page_args=()
  [[ -n $page_path ]] && page_args=(--pagePath "$page_path")
  [[ -n $page_query ]] && page_args+=("--pageQuery" "$page_query")
  common_ready
  local id base_label=标准
  (( is_custom )) && base_label=自定义
  if (( is_ios )); then
    id=$(resolve_device "$dev" ios-iPhone)
    [[ -n $id ]] || exit 1   # die 在 $() 子壳里只退子壳, 空值在此兜底
    echo "运行到 iOS 真机: $id (基座: $base_label)"
    # iOS 自定义基座细分 (customType/ipaPath) 待实装刀实测, 先 standard/custom 主路径
    if (( is_custom )); then
      "$HX" launch app-ios --project "$PROJ" --deviceId "$id" --iosTarget device --playground custom --customType local --native-log true 2>&1
    else
      if ensure_ios_signed_base; then
        # HBuilderX mdb 装 200MB 基座易卡死, 新签时先用 devicectl 装好, launch 只做资源同步
        local work; work=$(mktemp -d /tmp/hxbase-app.XXXXXX)
        unzip -q /Applications/HBuilderX.app/Contents/HBuilderX/plugins/launcher/base/iPhone_base_signed.ipa -d "$work" \
          && xcrun devicectl device install app --device "$id" "$work/Payload/HBuilder.app" 2>&1 | tail -3 \
          || echo "警告: devicectl 安装重签基座失败, 交由 HBuilderX 尝试" >&2
        rm -rf "$work"
      fi
      "$HX" launch app-ios --project "$PROJ" --deviceId "$id" --iosTarget device --playground standard --native-log true ${page_args[@]+"${page_args[@]}"} 2>&1
    fi
  else
    id=$(resolve_device "$dev" android)
    [[ -n $id ]] || exit 1   # die 在 $() 子壳里只退子壳, 空值在此兜底
    echo "运行到 Android 真机: $id (基座: $base_label)"
    # 退出码恒 0, 真假成败看后续 log 子命令的输出
    if (( is_custom )); then
      "$HX" launch app-android --project "$PROJ" --deviceId "$id" --playground custom --customType local --native-log true 2>&1
    else
      "$HX" launch app-android --project "$PROJ" --deviceId "$id" --playground standard --native-log true 2>&1
    fi
  fi
}

cmd_log() {
  local mode=full dev="" is_ios=0 plat_cmd=app-android plat_dev=android
  while (( $# > 0 )); do
    case $1 in
      --mode) mode=${2:-}; shift 2 ;;
      --device) dev=${2:-}; shift 2 ;;
      --ios) is_ios=1; shift ;;
      *) usage ;;
    esac
  done
  case $mode in full|lastBuild|prevBuild) ;; *) usage ;; esac
  if (( is_ios )); then plat_cmd=app-ios; plat_dev=ios-iPhone; fi
  common_ready
  local id
  id=$(resolve_device "$dev" "$plat_dev")
  [[ -n $id ]] || exit 1   # die 在 $() 子壳里只退子壳, 空值在此兜底
  "$HX" logcat "$plat_cmd" --project "$PROJ" --deviceId "$id" --mode "$mode" 2>&1
}

cmd_shot() {
  local save="" dev="" is_ios=0
  while (( $# > 0 )); do
    case $1 in
      --saveFile) save=${2:-}; shift 2 ;;
      --device) dev=${2:-}; shift 2 ;;
      --ios) is_ios=1; shift ;;
      *) usage ;;
    esac
  done
  [[ -n $save ]] || { echo "用法: uniapp-test.sh shot --saveFile <png完整路径> [--device <序列号>]" >&2; exit 2; }
  if (( is_ios )); then die "shot 仅支持 Android: cli screencap 只认 uni-app x (2026-10-28 实测), iOS 真机无 CLI 截屏, 走 Xcode/QuickTime"; fi
  local adb_bin id
  adb_bin=$(adb_of)
  id=$(resolve_device "$dev" "android")
  [[ -n $id ]] || exit 1   # die 在 $() 子壳里只退子壳, 空值在此兜底
  "$adb_bin" -s "$id" exec-out screencap -p > "$save" || die "adb screencap 失败 (设备掉线?)"
  [[ -s $save ]] || die "截图为空: $save"
  echo "已保存: $save"
}

adb_of() {  # adb 探针: PATH 上有就用, 否则 HBuilderX 自带 (launcher-tools); Windows 取 .exe
  if command -v adb >/dev/null 2>&1; then command -v adb; return; fi
  if (( IS_WIN )); then
    echo "$HX_PLUGINS/launcher-tools/tools/adbs/adb.exe"
  else
    echo "/Applications/HBuilderX.app/Contents/HBuilderX/plugins/launcher-tools/tools/adbs/adb"
  fi
}

cmd_push_test() {  # 经 uniCloud relay 发一条测试推送 (用户手动发起; 凭据远程展开不落本地)
  local title="嘉创OA 推送测试" content="" cid=""
  while (( $# > 0 )); do
    case $1 in
      --title) title=${2:-}; shift 2 ;;
      --content) content=${2:-}; shift 2 ;;
      --cid) cid=${2:-}; shift 2 ;;
      *) usage ;;
    esac
  done
  [[ -n $content ]] || { echo "用法: uniapp-test.sh push-test --title <标题> --content <内容> [--cid <推送id>]" >&2; exit 2; }
  if [[ -n $cid ]] && ! [[ $cid =~ ^[0-9a-fA-F]+$ ]]; then die "cid 只允许十六进制字符 (防注入)"; fi
  [[ -n $cid ]] || cid=$(latest_cid)
  [[ -n $cid ]] || die "未拿到 cid: --cid 指定, 或确认手机已登录 (sys_push_device 有活跃记录)"
  echo "推送目标 cid: $cid"
  remote_push "$cid" "$title" "$content"
}

latest_cid() {  # 槽位库最新活跃 cid (默认 oa-dev@Linux 机; ssh 别名/库名可用 JC_OA_PUSH_SSH / JC_OA_PUSH_DB 覆盖)
  ssh -o ConnectTimeout=6 "$PUSH_SSH" \
    "docker exec infra-postgres psql -U infra -d $PUSH_DB -tAc 'select cid from sys_push_device where not deleted order by created_at desc limit 1'" 2>/dev/null | tr -d '\r'
}

remote_push() {  # relay 凭据在 Linux 机 server/dev-env.local, 远程展开不落本地/不入 history
  ssh "$PUSH_SSH" "PUSH_CID='$1' PUSH_TITLE='$2' PUSH_CONTENT='$3' PUSH_DIR='$PUSH_DIR' bash -s" <<'REMOTE_EOF'
F="$PUSH_DIR/server/dev-env.local"
URL=$(grep '^PUSH_RELAY_URL=' "$F" | cut -d= -f2-)
SEC=$(grep '^PUSH_RELAY_SECRET=' "$F" | cut -d= -f2-)
[ -n "$URL" ] && [ -n "$SEC" ] || { echo "拦截: relay 凭据缺失 ($F)"; exit 1; }
BODY=$(printf '{"secret":"%s","pushes":[{"cid":"%s","title":"%s","content":"%s","payload":{"link":"/pages/message/message"}}]}' "$SEC" "$PUSH_CID" "$PUSH_TITLE" "$PUSH_CONTENT")
curl -s -m 15 -X POST "$URL" -H "Content-Type: application/json" -d "$BODY"
echo
REMOTE_EOF
}

cmd_base() {  # base info|base build
  local act=${1:-}
  [[ -n $act ]] && shift
  case $act in
    info)
      local plat=android
      if [[ ${1:-} == --platform ]]; then
        [[ ${2:-} == android || ${2:-} == ios-iPhone ]] || usage
        plat=$2
      fi
      common_ready
      "$HX" base info --project "$PROJ" --platform "$plat" 2>&1
      ;;
    build)
      local confirmed=0 extra
      for extra in "$@"; do
        case $extra in
          --yes-i-know-cost) confirmed=1 ;;
          *) usage ;;
        esac
      done
      (( confirmed )) || cost_notice
      common_ready
      echo "制作 Android 自定义调试基座 (包名 $DEFAULT_PKG + DCloud 云端证书, 消耗云端打包次数)..."
      # 云端证书 (androidpacktype 3) 与 uniPush 配置页登记的 SHA1 同源 (外包 APK 同账号同包名
      # 同证书实测过推送), 故基座签名天然匹配, DCloud 侧零改动
      "$HX" pack --project "$PROJ" --platform android --iscustom true --safemode true \
        --android.packagename "$DEFAULT_PKG" --android.androidpacktype 3 2>&1
      local apk="$APP_DIR/dist/debug/android_debug.apk"
      if [[ -f $apk ]]; then
        echo "自定义基座产物: $apk ($(stat -f '%Sm' "$apk"))"
        echo "后续真机运行: uniapp-test.sh run --custom (首装基座会自动装到设备)"
      else
        echo "提醒: $apk 未生成 — 按 cli 输出的产物路径核对"
      fi
      ;;
    *) usage ;;
  esac
}

cost_notice() {
  cat >&2 <<'COST_EOF'
拦截: pack/publish 是危险动作, 无确认参数不执行。
  pack    = App 云打包: 消耗 DCloud 云端打包次数 (每日免费额度有限), 产出云端证书签名的正式包。
  publish = 生成本地打包 App 资源: 覆盖/产出离线打包资源目录。
  确认要执行, 命令行加 --yes-i-know-cost (agent 还须先向用户口头确认过)。
COST_EOF
  exit 1
}

cmd_pack() {
  local confirmed=0 cfg=""
  while (( $# > 0 )); do
    case $1 in
      --yes-i-know-cost) confirmed=1; shift ;;
      --config)
        [[ -n ${2:-} ]] || usage
        cfg=$2; shift 2
        [[ -f $cfg ]] || die "--config 文件不存在: $cfg"
        ;;
      *) usage ;;   # 其余参数一律不收: 证书类参数走 --config json (含密码不落脚本不入库)
    esac
  done
  (( confirmed )) || cost_notice
  common_ready
  if [[ -n $cfg ]]; then
    # 全量配置文件版 (iOS/自有证书等): json 全权, 不追加钦定参数
    "$HX" pack --project "$PROJ" --config "$cfg" 2>&1
  else
    # 包名与云端证书 (androidpacktype 3) 是本项目钦定组合; 密钥不存脚本, 走 DCloud 云端证书
    "$HX" pack --project "$PROJ" --platform android --android.packagename "$DEFAULT_PKG" --android.androidpacktype 3 2>&1
  fi
}

cmd_publish() {
  local confirmed=0 extra
  for extra in "$@"; do
    case $extra in
      --yes-i-know-cost) confirmed=1 ;;
      *) usage ;;
    esac
  done
  (( confirmed )) || cost_notice
  common_ready
  "$HX" publish app --type appResource --project "$PROJ" 2>&1
}

# ---- 入口: 先摘 --project, 余下第一个词为子命令 ---------------------------

ARGS=()
while (( $# > 0 )); do
  case $1 in
    --project)
      [[ -n ${2:-} ]] || usage
      PROJ="$(cd "$2" 2>/dev/null && pwd)" || die "--project 路径不存在: $2"
      [[ -d $PROJ ]] || die "--project 不是目录: $2"
      shift 2
      ;;
    -h|--help) usage ;;
    *) ARGS+=("$1"); shift ;;
  esac
done
(( ${#ARGS[@]} >= 1 )) || usage
CMD=${ARGS[0]}
REST=("${ARGS[@]:1}")

# ${REST[@]+...} 惯用法: bash 3.2 在 set -u 下对空数组 "${REST[@]}" 直接报 unbound
case $CMD in
  check)    cmd_check ${REST[@]+"${REST[@]}"} ;;
  compile)  cmd_compile ${REST[@]+"${REST[@]}"} ;;
  run)      cmd_run ${REST[@]+"${REST[@]}"} ;;
  log)      cmd_log ${REST[@]+"${REST[@]}"} ;;
  shot)     cmd_shot ${REST[@]+"${REST[@]}"} ;;
  push-test) cmd_push_test ${REST[@]+"${REST[@]}"} ;;
  base)     cmd_base ${REST[@]+"${REST[@]}"} ;;
  pack)     cmd_pack ${REST[@]+"${REST[@]}"} ;;
  publish)  cmd_publish ${REST[@]+"${REST[@]}"} ;;
  *) usage ;;
esac
