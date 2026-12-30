#!/usr/bin/env bash
# app/tools/pack-ios.sh — iOS Ad Hoc 云打包（测试环境）
#
# 为什么存在: 云打包固定按 production 模式编译, 会读 app/.env.production (生产地址)。
# 本脚本把当前 app/ 同步到仓库外的临时副本, 副本内把 .env.production 指到测试环境,
# 本地编译并用产物里的字符串做地址守卫, 再交给 uniapp-test.sh pack --config。
#
# 用法: bash app/tools/pack-ios.sh --prepare-only
#       bash app/tools/pack-ios.sh --yes-i-know-cost
# 环境变量: JC_OA_IOS_PACK_DIR (默认 ~/.local/state/jc-oa-ios-pack)
#           JC_OA_IOS_TEST_API (必填，如 http://127.0.0.1:8083)
#           JC_OA_IOS_PROD_HOST (可选，防误打生产域名守卫，默认 api.example.com)
#           JC_OA_IOS_PACK_CONFIG (默认 app/pack-ios.local)
set -uo pipefail

APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PACK_ROOT="${JC_OA_IOS_PACK_DIR:-$HOME/.local/state/jc-oa-ios-pack}"
PACK_APP="$PACK_ROOT/app"
TEST_API="${JC_OA_IOS_TEST_API:-http://127.0.0.1:8083}"
PROD_HOST="${JC_OA_IOS_PROD_HOST:-api.example.com}"
CFG="${JC_OA_IOS_PACK_CONFIG:-$APP_DIR/pack-ios.local}"
PREPARE=0
CONFIRM=0

die() { echo "拦截: $*" >&2; exit 1; }

while (( $# > 0 )); do
  case $1 in
    --prepare-only) PREPARE=1; shift ;;
    --yes-i-know-cost) CONFIRM=1; shift ;;
    -h|--help)
      sed -n '2,14p' "$0"
      exit 0
      ;;
    *) die "未知参数: $1" ;;
  esac
done

[[ -d $APP_DIR ]] || die "app 目录不存在: $APP_DIR"
command -v rsync >/dev/null 2>&1 || die "找不到 rsync"
command -v pnpm >/dev/null 2>&1 || die "找不到 pnpm (nvm PATH?)"

echo "== 源: $APP_DIR"
echo "== 打包副本: $PACK_APP"
echo "== API: $TEST_API"

mkdir -p "$PACK_APP"
# 仓库外副本; node_modules 用软链, 其余源码同步; 本机 .local 一律不带进去
rsync -a --delete \
  --exclude node_modules \
  --exclude dist \
  --exclude unpackage \
  --exclude .git \
  --exclude '*.local' \
  "$APP_DIR/" "$PACK_APP/"
# 软链会让 pnpm 认为 modules 目录越界 (deps status check 拒绝); 用硬链接副本
rm -rf "$PACK_APP/node_modules"
cp -al "$APP_DIR/node_modules" "$PACK_APP/node_modules" || die "node_modules 硬链接复制失败"
rm -f "$PACK_APP/.env.production.local"

printf 'VITE_API_BASE=%s\n' "$TEST_API" > "$PACK_APP/.env.production"
echo "== 副本 .env.production:"
cat "$PACK_APP/.env.production"

echo "== 编译副本 (守卫用)"
( cd "$PACK_APP" && pnpm build:app ) || die "副本编译失败"

if ! grep -rq -- "$TEST_API" "$PACK_APP/dist"; then
  die "产物里找不到测试地址 $TEST_API"
fi
if grep -rq -- "$PROD_HOST" "$PACK_APP/dist"; then
  die "产物里出现了生产地址 $PROD_HOST, 拒绝打包"
fi
echo "== 地址守卫通过: 产物只含测试地址"

if (( PREPARE )); then
  echo "== 仅准备/校验完成, 未打包"
  exit 0
fi

(( CONFIRM )) || die "云打包会消耗 DCloud 云端次数, 确认后加 --yes-i-know-cost"

[[ -f $CFG ]] || die "缺少打包配置: $CFG
需要 JSON (含密码, 放 *.local 不入库):
{
  \"platform\": \"ios\",
  \"ios\": {
    \"bundle\": \"com.gatrondata.oa\",
    \"supporteddevice\": \"iPhone\",
    \"profile\": \"/绝对路径/gatrondata-oa-adhoc.mobileprovision\",
    \"certfile\": \"/绝对路径/gatrondata-oa-dist.p12\",
    \"certpassword\": \"证书密码\"
  }
}"

echo "== 云打包 (iOS Ad Hoc)"
bash "$APP_DIR/tools/uniapp-test.sh" pack --project "$PACK_APP" --config "$CFG" --yes-i-know-cost
