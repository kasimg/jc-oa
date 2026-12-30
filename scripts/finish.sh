#!/usr/bin/env bash
# scripts/finish.sh — 工作区收工链（自动流程：无需确认 token，主 agent 收工审查后直接执行）
#
# 单人收工链（2026-12-24 去角色/配置）:
#   0 前置检查 → 1.5 落后 main 先同步基线（带来更新收工链则自举重入）
#   → 1.6 收工审查物证 → 1.7 收工真 PG 集成闸（敏感路径 ∪ full safety ∪ diff-biz，后端改动必跑、前端/文档跳过）
#   → 2 分支 fast 门禁（含 migration-ddl 破坏性 DDL 静态闸；同分支同树已有 fast 绿报告则复用，否则兜底复跑）
#   → 3 merge --no-ff 入 main → 4 main 快检（合并树≠分支树才跑） → 4.5 同步远端 main
#   → 4.6 迁移卫生重验 → 4.7 远端组合补验（4.5 确实合并了远端才跑）→ 5 push origin main
#   → 6 收尾（远端分支/台账）→ 7 重启槽 1（固定 ssh 远端, 后台不阻塞）
#   → 8 移除工作树（Orca worktree rm --delete-branch；非 Orca 工作树回落 git worktree remove）
# 用法: 在分支工作区根目录直接跑 bash scripts/finish.sh（自动执行，无需确认 token）
#   只读实况: bash scripts/finish.sh --status（分支/worktree 位; 不进收工链, 不写任何文件）
#   full 三条规则均已接入普通收工流程（migration-ddl 进 fast，safety ∪ diff-biz 进 step 1.7 后端改动必跑）；
#   发正式版时 release 链仍自带 verify full --changed <生产现役commit> 做跨分支组合终审（skill release）。
#   脚本不接受 TTY 交互输入，不要要求用户亲手跑。
# 失败语义: 分支门禁红 = 原地停（main 未动）；冲突 = abort 回合并前；main 门禁红/远端组合补验红 =
#   自动 reset 回合并前；push 败 = 中止不删（已并入，重跑幂等）。链不自动改迁移号（让号纪律照旧）。
set -euo pipefail
unset GIT_DIR GIT_WORK_TREE

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MAIN_DIR="$(dirname "$(git -C "$ROOT" rev-parse --path-format=absolute --git-common-dir)")"
BRANCH="$(git -C "$ROOT" branch --show-current)"
# 槽 1 所在机器（通过环境变量 OA_FINISH_SSH / OA_FINISH_DIR 注入；留空则跳过远端重启）
REMOTE_SSH="${OA_FINISH_SSH:-}"
REMOTE_DIR="${OA_FINISH_DIR:-}"
# 重启槽 1 前的等待片段。在目标机上执行, 所以是一段字符串, 不是函数。
# 为什么要等: 自动检查和发版与槽 1 跑在同一工作区, 这时 pull 会改掉正在检查的代码, mvn spring-boot:run 的
# test-compile 阶段会重写 target/test-classes (2026-11-07 dev 机 full 中途因此报 ClassNotFound)。
# 最多等 20 分钟, 超时不动手 (exit 3), 留给人工重启。
# 模式里的 [v] [r] 防 pgrep -f 匹配到这条命令自身: 片段正文不能出现这两个脚本的完整文件名。
WAIT_GATES_CMD='n=0; while pgrep -f "[v]erify\.mjs|[r]elease\.sh" >/dev/null; do [ "$n" -eq 0 ] && echo "目标机有自动检查或发版在跑, 等它结束再重启槽 1 (最多 20 分钟)"; n=$((n+1)); [ "$n" -gt 60 ] && { echo "等待超时, 未重启槽 1, 稍后手动重启"; exit 3; }; sleep 20; done;'

die() { echo "✘ $*" >&2; exit 1; }
step() { echo "=== $* ==="; }

STATE_DIR="${HARNESS_STATE_DIR:-$HOME/.local/state/jc-oa-dev}"
# 同分支同树且基线树一致的 fast 全绿报告可直接复用（pre-commit 绿报告或上次 finish/手动 fast 留下）；
# 覆盖共同祖先到工作区、预期规则逐项成功，脏树/缺项/失败报告一律拒绝兜底复跑
fast_report_fresh() {
  node "$ROOT/harness/lib/finish-report.mjs" "$STATE_DIR/harness-fast-last.json" "$BRANCH" "$ROOT" >/dev/null 2>&1
}
while [[ $# -gt 0 ]]; do
  case "$1" in
    --status)
      # 只读实况 (开局必跑只贴不问): 分支/worktree 位 — 不进收工链, 不写任何文件
      echo "当前分支: ${BRANCH:-detached}"
      echo "worktree 位: $ROOT"
      exit 0
      ;;
    *) die "未知参数: $1（用法: bash scripts/finish.sh 自动收工；只读实况 --status）" ;;
  esac
  shift
done

step "0 前置检查 (分支=${BRANCH:-detached})"
[[ -n $BRANCH && $BRANCH != main ]] || die "收工链要在工作区分支上跑；main 上没有可收的东西"
[[ -z $(git -C "$ROOT" status --porcelain) ]] || { git -C "$ROOT" status --porcelain >&2; die "分支工作树不干净 — 先提交/清掉再收工"; }
[[ -z $(git -C "$MAIN_DIR" status --porcelain) ]] || { git -C "$MAIN_DIR" status --porcelain >&2; die "main 工作树不干净 — 先处理再收工"; }

step "1 自动收工（无需确认 token）"
echo "分支: ${BRANCH}"
echo "将执行: 同步 main → fast 门禁 → merge --no-ff 入 main → main 门禁 → push → 收尾(远端分支) → 重启槽 1 → 移除工作树/本地分支"

step "1.5 同步 main（分支落后则先并入）"
SYNCED=0
if git -C "$ROOT" merge-base --is-ancestor main HEAD; then
  echo "（分支已含 main 最新，跳过）"
else
  SYNCED=1
  if ! git -C "$ROOT" merge --no-ff main -m "并 main 入 ${BRANCH}（收工前同步基线 $(date +%F)）"; then
    git -C "$ROOT" merge --abort || true
    die "同步 main 冲突 — 已 abort 回同步前；解冲突后再收工"
  fi
fi
# 自举: 同步若带来更新的收工链, 换 main 版重跑 (FINISH_REEXEC 防递归) — 在飞分支带旧链跑新闸是收工断层的根
if (( SYNCED )) && [[ ${FINISH_REEXEC:-} != 1 ]] \
   && [[ "$(git -C "$ROOT" rev-parse HEAD:scripts/finish.sh)" != "$(git -C "$MAIN_DIR" rev-parse main:scripts/finish.sh)" ]]; then
  FINISH_REEXEC=1 exec bash "$ROOT/scripts/finish.sh"
fi

provision_worktree() {  # $1 = 仓根: worktree 缺不入库的实物（本机凭据/原始快照），从主工作区补链
  local g="$1"
  [[ $g == "$MAIN_DIR" ]] && return 0
  [[ -e $g/server/dev-env.local ]] || ln -s "$MAIN_DIR/server/dev-env.local" "$g/server/dev-env.local"
  if [[ -e $MAIN_DIR/refer/归档.zip && ! -e $g/refer/归档.zip ]]; then
    mkdir -p "$g/refer" && ln -s "$MAIN_DIR/refer/归档.zip" "$g/refer/归档.zip"
  fi
}

step "1.6 收工审查物证（skill finish-review 的产出记录，钉住当前 HEAD）"
# 1.5 同步基线可能产生新 commit → 记录里的「已审至」若过期，本闸红：重跑 skill finish-review 审新面更新记录再回来（finish 幂等）
if ! (cd "$ROOT" && node harness/verify.mjs hook --only root.finish.review); then
  die "收工审查记录缺失/过期 — 先跑 skill finish-review 更新任务计划文档「## 收工审查」节，再重跑 finish"
fi

step "1.7 收工真 PG 集成闸（敏感路径 ∪ full safety ∪ diff-biz：未改后端 0s 跳过，改后端单次多 fork 必跑）"
provision_worktree "$ROOT"
if ! node "$ROOT/harness/lib/sensitive-gate.mjs" --root "$ROOT" --base main \
    --remote-ssh "$REMOTE_SSH" --remote-dir "$REMOTE_DIR"; then
  die "收工真 PG 集成闸红 — main 未动；修好再收工"
fi

if fast_report_fresh; then
  step "2 分支 fast 门禁（同分支同树 fast 绿报告命中，跳过重复跑）"
else
  step "2 分支 fast 门禁（提交闸逐 commit 已跑 fast，此处对基线 main 的累计改动面兜底复跑；full 已退出收工链 → 手动走 skill full-gate）"
  provision_worktree "$ROOT"
  if ! (cd "$ROOT" && node harness/verify.mjs fast --changed main); then
    die "分支 fast 门禁红 — main 未动；修好再收工"
  fi
fi

MAIN_BEFORE="$(git -C "$MAIN_DIR" rev-parse HEAD)"

step "3 并入 main (--no-ff)"
if ! git -C "$MAIN_DIR" merge --no-ff "$BRANCH" -m "并 $BRANCH 入 main (finish 收工链 $(date +%F))"; then
  git -C "$MAIN_DIR" merge --abort || true
  die "合并冲突 — 已 abort 回合并前；解不了就停下问人"
fi

BRANCH_TREE="$(git -C "$ROOT" rev-parse 'HEAD^{tree}')"
MAIN_TREE="$(git -C "$MAIN_DIR" rev-parse 'main^{tree}')"
if [[ $MAIN_TREE == $BRANCH_TREE ]]; then
  step "4 main 快检（合并树=分支树，fast 层步骤 2 已盖过，跳过）"
else
  step "4 main 快检（合并树≠分支树 — main 并发移动，补安全网）"
  provision_worktree "$MAIN_DIR"
  if ! (cd "$MAIN_DIR" && node harness/verify.mjs fast --changed "$MAIN_BEFORE"); then
    git -C "$MAIN_DIR" reset --hard ORIG_HEAD
    die "合并态快检红 — main 已 reset 回合并前；问题回 $BRANCH 修好再收工"
  fi
fi

step "4.5 push 前同步远端 main（跨机并发收工；并入远端新内容后 step 4.7 在 main 补验新组合面）"
REMOTE_SYNCED=0
git -C "$MAIN_DIR" fetch origin main
if ! git -C "$MAIN_DIR" merge-base --is-ancestor origin/main main; then
  if ! git -C "$MAIN_DIR" merge --no-ff origin/main -m "并 origin/main 入 main (push 前同步远端收工 $(date +%F))"; then
    git -C "$MAIN_DIR" merge --abort || true
    die "同步远端 main 冲突 — 已 abort；停下问人"
  fi
  REMOTE_SYNCED=1
fi

step "4.6 迁移卫生重验（4.5 并入远端新迁移后撞号/改历史/越序即红 — 撞号穿透事故×2 的机器补丁；pre-push 兜底会把链卡在已合并未推，故此处先拦并回滚）"
if ! (cd "$MAIN_DIR" && node harness/verify.mjs push --only server.git.migration-hygiene); then
  git -C "$MAIN_DIR" reset --hard "$MAIN_BEFORE"
  die "迁移撞号/改历史/越序 — main 已 reset 回收工前；回 $BRANCH 按让号纪律改迁移号，重跑 finish（幂等）"
fi

step "4.7 远端组合补验（4.5 确实合并了 origin/main 才跑：新组合面按 MAIN_BEFORE 累计改动面在 main 上补跑 fast；未合并则跳过）"
if (( REMOTE_SYNCED )); then
  if ! (cd "$MAIN_DIR" && node harness/verify.mjs fast --changed "$MAIN_BEFORE"); then
    git -C "$MAIN_DIR" reset --hard "$MAIN_BEFORE"
    die "远端组合补验红 — main 已 reset 回收工前（合并与远端同步一并回滚）；回 $BRANCH 修好再收工"
  fi
else
  echo "（4.5 未合并远端 main，跳过补验）"
fi

step "5 push origin main"
FINISH_PUSH=1 git -C "$MAIN_DIR" push origin main || die "push 失败 — main 已合并未推，链中止不删；排查后重跑 finish（重跑幂等）"

step "6 收尾 ($BRANCH: 删远端分支 + 收工台账)"
cd "$MAIN_DIR"
if DELETE_OUT="$(LC_ALL=C FINISH_PUSH=1 git push origin --delete "$BRANCH" 2>&1)"; then
  echo "$DELETE_OUT"
elif [[ $DELETE_OUT == *"remote ref does not exist"* ]]; then
  echo "(远端无 ${BRANCH}，跳过删除)"
else
  printf '%s\n' "$DELETE_OUT" >&2
  die "远端分支删除失败 — 请人工处理（本地分支/工作树尚未清理）"
fi
# finish-history 留痕 (2026-11-14): 每次成功收工 append 一行 "<RFC3339秒> <branch> <sha>", 追加式不轮转
mkdir -p "$STATE_DIR"
printf '%s %s %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$BRANCH" "$(git -C "$MAIN_DIR" rev-parse HEAD)" >> "$STATE_DIR/finish-history.log"

step "7 重启槽 1 (后台进行不阻塞收工链; 未配 OA_FINISH_SSH/OA_FINISH_DIR 则跳过)"
if [[ -n $REMOTE_SSH && -n $REMOTE_DIR ]]; then
  RESTART_LOG="$STATE_DIR/finish-restart-$(date +%H%M%S).log"
  nohup ssh -o BatchMode=yes -o ConnectTimeout=8 "$REMOTE_SSH" \
    "$WAIT_GATES_CMD cd '$REMOTE_DIR' && git pull --ff-only && OA_PLATFORM=linux bash scripts/dev.sh restart api && OA_PLATFORM=linux bash scripts/dev.sh restart web && OA_PLATFORM=linux bash scripts/dev.sh restart portal" \
    >"$RESTART_LOG" 2>&1 &
  disown 2>/dev/null || true
  echo "✔ 收工完成 — 槽 1 重启后台进行中(约 2 分钟后就绪): 主站 5174 / 门户 5175 / api 8083"
  echo "  重启日志: $RESTART_LOG"
else
  echo "✔ 收工完成 — 未配置 OA_FINISH_SSH/OA_FINISH_DIR，跳过远端槽 1 重启"
fi

step "8 移除工作树 ($BRANCH: Orca 工作树/本地分支清理)"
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
