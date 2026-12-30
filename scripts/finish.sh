#!/usr/bin/env bash
# scripts/finish.sh — 轻量一站式收工链
#
# 流程:
#   0 前置检查 → 1 fetch 并快进更新本地 main → 2 merge --no-ff 入 main
#   → 3 main 单次门禁（fast + migration-hygiene，失败 reset 回合并前）
#   → 4 push origin main（失败自动 reset 回合并前，重跑幂等）
#   → 5 收尾（删远端分支 + finish-history.log）
#   → 6 远端槽 1 精准后台重启（按改动面重启对应服务，覆写单日志）
#   → 7 移除工作树与本地分支
#
# 用法: 在分支工作区根目录直接跑 bash scripts/finish.sh（只读实况: --status）
# 说明: 收工链只跑 fast + migration-hygiene；真 PG 集成交给开发期定向自测与发版前 release / full-gate。
set -euo pipefail
unset GIT_DIR GIT_WORK_TREE

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MAIN_DIR="$(dirname "$(git -C "$ROOT" rev-parse --path-format=absolute --git-common-dir)")"
BRANCH="$(git -C "$ROOT" branch --show-current)"
# 槽 1 所在机器（通过环境变量 OA_FINISH_SSH / OA_FINISH_DIR 注入；留空则跳过远端同步）
REMOTE_SSH="${OA_FINISH_SSH:-}"
REMOTE_DIR="${OA_FINISH_DIR:-}"
# 重启槽 1 前避让 dev 机正在跑的 verify.mjs / release.sh（同工作区会重写 target/test-classes）
WAIT_GATES_CMD='n=0; while pgrep -f "[v]erify\.mjs|[r]elease\.sh" >/dev/null; do [ "$n" -eq 0 ] && echo "目标机有自动检查或发版在跑, 等它结束再重启槽 1 (最多 20 分钟)"; n=$((n+1)); [ "$n" -gt 60 ] && { echo "等待超时, 未重启槽 1, 稍后手动重启"; exit 3; }; sleep 20; done;'
STATE_DIR="${HARNESS_STATE_DIR:-$HOME/.local/state/jc-oa-dev}"

die() { echo "✘ $*" >&2; exit 1; }
step() { echo "=== $* ==="; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --status)
      echo "当前分支: ${BRANCH:-detached}"
      echo "worktree 位: $ROOT"
      exit 0
      ;;
    *) die "未知参数: $1（用法: bash scripts/finish.sh；只读实况 --status）" ;;
  esac
  shift
done

step "0 前置检查 (分支=${BRANCH:-detached})"
[[ -n $BRANCH && $BRANCH != main ]] || die "收工链要在分支工作区跑；main 上没有可收的东西"
[[ -z $(git -C "$ROOT" status --porcelain) ]] || { git -C "$ROOT" status --porcelain >&2; die "分支工作树不干净 — 先提交/清掉再收工"; }
[[ -z $(git -C "$MAIN_DIR" status --porcelain) ]] || { git -C "$MAIN_DIR" status --porcelain >&2; die "main 工作树不干净 — 先处理再收工"; }

step "1 同步远端 main"
git -C "$MAIN_DIR" fetch origin main
if git -C "$MAIN_DIR" merge-base --is-ancestor origin/main main; then
  echo "（本地 main 已含 origin/main 最新，跳过快进）"
elif git -C "$MAIN_DIR" merge-base --is-ancestor main origin/main; then
  git -C "$MAIN_DIR" merge --ff-only origin/main
else
  die "本地 main 与 origin/main 已分叉 — 先人工处理 main 同步后再收工"
fi
MAIN_BEFORE="$(git -C "$MAIN_DIR" rev-parse HEAD)"

step "2 合并 $BRANCH 入 main (--no-ff)"
if ! git -C "$MAIN_DIR" merge --no-ff "$BRANCH" -m "并 $BRANCH 入 main (finish $(date +%F))"; then
  git -C "$MAIN_DIR" merge --abort || true
  die "合并冲突 — 已 abort 回合并前；回 $BRANCH 同步 main 解冲突后再收工"
fi

step "3 main 单次门禁 (fast + migration-hygiene)"
if ! (cd "$MAIN_DIR" && node harness/verify.mjs fast --changed "$MAIN_BEFORE") \
   || ! (cd "$MAIN_DIR" && node harness/verify.mjs push --only server.git.migration-hygiene); then
  git -C "$MAIN_DIR" reset --hard "$MAIN_BEFORE"
  die "收工门禁红 — main 已 reset 回合并前；回 $BRANCH 修好再收工"
fi

step "4 push origin main"
if ! FINISH_PUSH=1 git -C "$MAIN_DIR" push origin main; then
  git -C "$MAIN_DIR" reset --hard "$MAIN_BEFORE"
  die "push 失败（可能远端已更新或网络异常）— main 已 reset 回合并前；重跑 bash scripts/finish.sh 即可幂等重试"
fi

step "5 收尾 ($BRANCH: 删远端分支 + 台账)"
cd "$MAIN_DIR"
if DELETE_OUT="$(LC_ALL=C FINISH_PUSH=1 git push origin --delete "$BRANCH" 2>&1)"; then
  echo "$DELETE_OUT"
elif [[ $DELETE_OUT == *"remote ref does not exist"* ]]; then
  echo "(远端无 ${BRANCH}，跳过删除)"
else
  printf '%s\n' "$DELETE_OUT" >&2
  die "远端分支删除失败 — 请人工处理（本地分支/工作树尚未清理）"
fi
mkdir -p "$STATE_DIR"
printf '%s %s %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$BRANCH" "$(git -C "$MAIN_DIR" rev-parse HEAD)" >> "$STATE_DIR/finish-history.log"

# 按 MAIN_BEFORE..HEAD 改动面计算槽 1 需重启的服务（纯文档/app/门禁脚本仅 pull 不重启）
resolve_restart_services() {
  local need_api=0 need_web=0 need_portal=0 file
  while IFS= read -r file; do
    [[ -n $file ]] || continue
    [[ $file == *.md ]] && continue
    case "$file" in
      server/docs/*|web/docs/*|docs/*|server/.agents/*|web/.agents/*) continue ;;
      server/*) need_api=1 ;;
      web/portal/*) need_portal=1 ;;
      web/*) need_web=1; need_portal=1 ;;
    esac
  done < <(git -C "$MAIN_DIR" -c core.quotepath=false diff --name-only "$MAIN_BEFORE" HEAD)
  local services=()
  (( need_api )) && services+=(api)
  (( need_web )) && services+=(web)
  (( need_portal )) && services+=(portal)
  printf '%s\n' "${services[*]:-}"
}

step "6 同步远端槽 1 (后台进行不阻塞; 未配 OA_FINISH_SSH/OA_FINISH_DIR 则跳过)"
if [[ -n $REMOTE_SSH && -n $REMOTE_DIR ]]; then
  RESTART_SERVICES="$(resolve_restart_services)"
  RESTART_LOG="$STATE_DIR/finish-restart-last.log"
  REMOTE_RESTART_CMD="cd '$REMOTE_DIR' && git pull --ff-only"
  for svc in $RESTART_SERVICES; do
    REMOTE_RESTART_CMD+=" && OA_PLATFORM=linux bash scripts/dev.sh restart $svc"
  done
  nohup ssh -o BatchMode=yes -o ConnectTimeout=8 "$REMOTE_SSH" \
    "$WAIT_GATES_CMD $REMOTE_RESTART_CMD" \
    >"$RESTART_LOG" 2>&1 &
  disown 2>/dev/null || true
  if [[ -n $RESTART_SERVICES ]]; then
    echo "✔ 收工完成 — 槽 1 后台同步并重启 [$RESTART_SERVICES]: 主站 5174 / 门户 5175 / api 8083"
  else
    echo "✔ 收工完成 — 本次无后端/前端代码改动，槽 1 仅后台 git pull（不重启服务）"
  fi
  echo "  重启日志: $RESTART_LOG"
else
  echo "✔ 收工完成 — 未配置 OA_FINISH_SSH/OA_FINISH_DIR，跳过远端槽 1 同步"
fi

step "7 移除工作树 ($BRANCH: Orca 工作树/本地分支清理)"
# 放最后：Orca 在移除工作树时可能终止所在终端；此前 push/重启已发出。
if command -v orca >/dev/null 2>&1 && (cd "$ROOT" && orca worktree current --json >/dev/null 2>&1); then
  (cd "$MAIN_DIR" && orca worktree rm --worktree "path:$ROOT" --force --delete-branch --json) \
    || die "Orca 工作树移除失败 (orca worktree rm) — 人工核查后处理"
else
  git -C "$MAIN_DIR" worktree remove --force "$ROOT" \
    || die "工作树移除失败 (git worktree remove) — 人工核查后处理"
fi
if git -C "$MAIN_DIR" show-ref --verify --quiet "refs/heads/$BRANCH"; then
  git -C "$MAIN_DIR" branch -d "$BRANCH" || die "本地分支删除失败 — 人工核查后再删"
else
  echo "(本地分支 ${BRANCH} 已随工作树清理)"
fi
echo "(收工清场完成 — 工作树已移除，本地/远端分支已删)"
