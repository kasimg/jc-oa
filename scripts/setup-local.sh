#!/usr/bin/env bash
# scripts/setup-local.sh — 本机开发初始化（挂 git 钩子 + 脚手架平台 dev 实现 + 生成 server/dev-env.local）
#
# 说明: 本脚本统一从环境变量读取配置（OA_PLATFORM 等）。
# 用法:
#   OA_PLATFORM=win-wsl bash scripts/setup-local.sh
#   bash scripts/setup-local.sh --check   # 只自检，不改任何文件
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REFERENCE="$ROOT/scripts/local/reference/dev-linux.sh"
RULES_DOC="docs/平台适配规则.md"

DEV_PLATFORMS="linux win-wsl win-native"

info() { echo "· $*"; }
warn() { echo "⚠ $*" >&2; }
die()  { echo "✘ $*" >&2; exit 1; }

MODE=init
for arg in "$@"; do
  case "$arg" in
    --check) MODE=check ;;
    *) die "未知参数: ${arg}（用法: setup-local.sh [--check]，平台用 OA_PLATFORM= 传）" ;;
  esac
done

PLATFORM="${OA_PLATFORM:-}"

ask_platform() {
  if [[ ! -t 0 ]]; then
    die "缺 OA_PLATFORM — 非交互环境请显式传: OA_PLATFORM=<linux|mac|win-wsl|win-native> bash scripts/setup-local.sh"
  fi
  echo "本机是什么平台?"
  echo "  1) linux       2) mac       3) win-wsl (Windows+WSL2, 推荐)       4) win-native (Windows 原生)"
  read -r -p "选 1-4: " pick
  case "$pick" in
    1) PLATFORM=linux ;; 2) PLATFORM=mac ;; 3) PLATFORM=win-wsl ;; 4) PLATFORM=win-native ;;
    *) die "无效选择: $pick" ;;
  esac
}

check_all() {
  local hooks
  hooks=$(git -C "$ROOT" config core.hooksPath 2>/dev/null || true)
  if [[ $hooks == .githooks ]]; then
    info "git 钩子已挂 (core.hooksPath=.githooks)"
  else
    warn "git 钩子未挂 — 四个钩子全不生效（提交闸/中文提交信息/禁推 main/禁强推）"
    warn "  修复: git -C '$ROOT' config core.hooksPath .githooks"
  fi
  if [[ -n $PLATFORM && $PLATFORM =~ ^(linux|win-wsl|win-native)$ ]] && [[ ! -f $ROOT/scripts/local/$PLATFORM/dev.sh ]]; then
    warn "本平台 ($PLATFORM) 缺 dev 实现 scripts/local/$PLATFORM/dev.sh — 重跑 setup-local.sh 脚手架"
  fi
  local tool
  for tool in git node pnpm java mvn; do
    command -v "$tool" >/dev/null 2>&1 || warn "缺工具: ${tool}（门禁/构建会挂）"
  done
  if [[ $PLATFORM != mac ]] && ! docker info >/dev/null 2>&1; then
    warn "docker 不可用 — dev 库与集成测试库都需要（Docker Desktop / WSL 内 docker）"
  elif [[ $PLATFORM != mac ]]; then
    local pgc="${OA_PG_CONTAINER:-infra-postgres}"
    docker ps --format '{{.Names}}' 2>/dev/null | grep -qx "$pgc" \
      && info "PG 容器 $pgc 在跑" \
      || warn "PG 容器 $pgc 不在跑"
  fi
  local git_remote="${OA_GIT_REMOTE_URL:-}"
  if [[ -n $git_remote ]]; then
    if curl -sS -m 5 -o /dev/null "$git_remote" 2>/dev/null; then
      info "远端仓库可达 ($git_remote)"
    else
      warn "远端仓库不可达 ($git_remote) — 推送会挂, 先修网络或地址"
    fi
  fi
  return 0
}

if [[ $MODE == check ]]; then
  check_all
  exit 0
fi

[[ -n $PLATFORM ]] || ask_platform

# ── 1. 脚手架本平台 dev 实现 ──
if [[ " $DEV_PLATFORMS " == *" $PLATFORM "* ]]; then
  mkdir -p "$ROOT/scripts/local/$PLATFORM"
  IMPL="$ROOT/scripts/local/$PLATFORM/dev.sh"
  if [[ -f $IMPL ]]; then
    info "dev 实现已存在, 跳过脚手架: scripts/local/$PLATFORM/dev.sh"
  elif [[ $PLATFORM == win-native ]]; then
    cat >"$IMPL" <<EOF
#!/usr/bin/env bash
# scripts/local/win-native/dev.sh — Windows 原生(Git Bash) dev 实现【骨架, 待补齐】
# 语义契约: ${RULES_DOC}
# 参考实现: scripts/local/reference/dev-linux.sh
set -uo pipefail
echo "✘ win-native dev 实现是骨架, 尚未实现 — 由你的 agent 对照 ${RULES_DOC} 本地补齐(不入库)" >&2
exit 1
EOF
    info "已生成 win-native 骨架: scripts/local/$PLATFORM/dev.sh"
  else
    cp "$REFERENCE" "$IMPL"
    info "已从参考实现脚手架: scripts/local/$PLATFORM/dev.sh"
  fi
  chmod +x "$IMPL" 2>/dev/null || true
else
  info "平台 $PLATFORM 不起 dev 环境, 跳过脚手架"
fi

# ── 2. 挂 git 钩子 ──
git -C "$ROOT" config core.hooksPath .githooks
info "git 钩子已挂 (core.hooksPath=.githooks)"

# ── 3. 生成 server/dev-env.local（properties/shell 双兼容; 已存在永不覆盖）──
DEVE="$ROOT/server/dev-env.local"
LINK="$ROOT/server/dev-env.local.properties"
if [[ -f $DEVE ]]; then
  info "server/dev-env.local 已存在, 不覆盖（真值保护; 要重生成先手工挪走它）"
else
  PG_HOST="${OA_PG_HOST:-127.0.0.1}"
  PG_PORT="${OA_PG_PORT:-15432}"
  DB_NAME="${OA_DB_NAME:-oa-dev}"
  DB_USER="${OA_DB_USERNAME:-oa}"
  cat >"$DEVE" <<EOF
# 由 scripts/setup-local.sh 生成（永不提交）
OA_DB_URL=jdbc:postgresql://${PG_HOST}:${PG_PORT}/${DB_NAME}
OA_DB_USERNAME=${DB_USER}
OA_DB_PASSWORD=${OA_DB_PASSWORD:-}
OA_TEST_PG_HOST=${OA_TEST_PG_HOST:-127.0.0.1}
OA_TEST_PG_PORT=${OA_TEST_PG_PORT:-15432}
OA_TEST_PG_USER=${DB_USER}
OA_TEST_PG_PASSWORD=${OA_TEST_PG_PASSWORD:-}
OA_PORTAL_ORIGIN=${OA_PORTAL_ORIGIN:-}
OA_GLM_API_KEY=${OA_GLM_API_KEY:-}
OA_GLM_MODEL=${OA_GLM_MODEL:-}
OA_PROD_API_BASE=${OA_PROD_API_BASE:-}
OA_PROD_ADMIN_PASSWORD=${OA_PROD_ADMIN_PASSWORD:-}
EOF
  chmod 600 "$DEVE" 2>/dev/null || true
  info "已生成 server/dev-env.local"
fi
if [[ ! -e $LINK ]]; then
  ln -s dev-env.local "$LINK" 2>/dev/null || cp "$DEVE" "$LINK"
  info "已建 dev-env.local.properties $( [[ -L $LINK ]] && echo 链接 || echo 副本 )"
fi

echo
check_all
echo
echo "✔ 初始化完成"
