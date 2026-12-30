#!/usr/bin/env bash
# check-event-consistency.sh — 事件一致性闸 (红线总纲 19e, 2026-11-06 SQL 闸刀立 / 事件统一刀收紧):
#   强一致回写必须与审批同事务, 业务事件全域归零:
#     ① TransactionPhase.AFTER_COMMIT 全仓即红 —— 提交后执行不回滚主事务 = 账实不符 (弱一致形态全禁);
#        BEFORE_COMMIT + fallbackExecution 是钦定同事务形态 (ApprovalWritebackNotifier 现行)。
#     ② @TransactionalEventListener 全域唯一 = approval/writeback/ApprovalWritebackNotifier
#        统一分发器 —— 新回写场景实现 ApprovalWritebackHandler 注册进注册表, 不另立监听器。
#     ③ @EventListener 仅限 ApplicationReadyEvent 生命周期钩子 (2026-11-06 事件统一刀:
#        org→personnel 事实事件已收敛为 OrgFactHandler 分发器形态) —— 业务事件新增即红,
#        新跨域通知照源域分发器 + 承接域实现接口登记的形态做。
#     ④ ApplicationEventPublisher 全域唯一 = approval/service/ApprovalWriteService
#        (审批通过/驳回事件的唯一进料口, 喂给 ② 的分发器) —— 另立发布点即红。
#   豁免: @EventListener(ApplicationReadyEvent) 生命周期钩子 (注解或方法参数点名即认);
#         注释/文档提及不算命中 (先抹注释)。
# 用法:
#   check-event-consistency.sh             # 门禁: 全仓扫 src/main, 命中即失败
#   check-event-consistency.sh --check F   # 扫单个 java 文件, 命中 exit 1 (fixture 模式)
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # server/
MODE="${1:-check}"
CHECK_FILE=""
if [ "$MODE" = "--check" ]; then
  CHECK_FILE="${2:?--check 需要文件参数}"
fi

python3 - "$ROOT" "$CHECK_FILE" <<'PYEOF'
import os, re, sys

root, check_file = sys.argv[1], sys.argv[2]
UNIQUE_LISTENER = "ApprovalWritebackNotifier.java"
UNIQUE_PUBLISHER = "ApprovalWriteService.java"

def strip_comments(src):
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src

def scan(path, label):
    src = strip_comments(open(path, encoding="utf-8").read())
    hits = []
    if "TransactionPhase.AFTER_COMMIT" in src:
        hits.append(f"{label}: TransactionPhase.AFTER_COMMIT —— 提交后执行不回滚主事务, 强一致回写禁用 (总纲 19e; 用 BEFORE_COMMIT)")
    if "@TransactionalEventListener" in src and os.path.basename(path) != UNIQUE_LISTENER:
        hits.append(f"{label}: @TransactionalEventListener —— 事务监听器全域唯一 = {UNIQUE_LISTENER} 分发器, 新回写实现 ApprovalWritebackHandler 注册 (总纲 19e)")
    # @EventListener 仅限生命周期钩子: 注解到方法体开括号的窗口内必须点名 ApplicationReadyEvent
    idx = 0
    while True:
        idx = src.find("@EventListener", idx)
        if idx < 0:
            break
        brace = src.find("{", idx)
        window = src[idx:brace] if brace >= 0 else src[idx:idx + 200]
        if "ApplicationReadyEvent" not in window:
            hits.append(f"{label}: @EventListener —— 业务事件禁用 (总纲 19e): 跨域通知统一源域分发器 + 承接域实现接口登记形态, @EventListener 仅限 ApplicationReadyEvent 生命周期钩子")
            break
        idx += len("@EventListener")
    if "ApplicationEventPublisher" in src and os.path.basename(path) != UNIQUE_PUBLISHER:
        hits.append(f"{label}: ApplicationEventPublisher —— 事件发布点全域唯一 = {UNIQUE_PUBLISHER} 审批进料 (总纲 19e), 跨域通知走源域分发器直调")
    return hits

if check_file:
    hits = scan(check_file, check_file)
    if hits:
        print(f"✘ check-event-consistency: {check_file} 命中 {len(hits)} 处:")
        for h in hits:
            print(f"  {h}")
        sys.exit(1)
    print(f"✔ check-event-consistency: {check_file} 通过 (0 处)")
    sys.exit(0)

src_root = os.path.join(root, "src/main/java", "com", "jc", "oa")
all_hits = []
for dp, _, fns in os.walk(src_root):
    for fn in sorted(fns):
        if not fn.endswith(".java"):
            continue
        path = os.path.join(dp, fn)
        rel = "src/main/java/com/jc/oa/" + os.path.relpath(path, src_root).replace(os.sep, "/")
        all_hits.extend(scan(path, rel))
if all_hits:
    print(f"✘ check-event-consistency: 命中 {len(all_hits)} 处 (总纲 19e 事件一致性):")
    for h in all_hits:
        print(f"  {h}")
    sys.exit(1)
print("✔ check-event-consistency 通过 (AFTER_COMMIT 0 / 事务监听器唯一 / 业务事件 0 / 事件发布器唯一)")
PYEOF
