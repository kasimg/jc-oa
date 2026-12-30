#!/usr/bin/env bash
# check-standards.sh — PR2 diff 快门禁: 扫共同祖先..工作区的 server/ 新增行 (含已提交/暂存/未暂存),
# 近零误报文本红线 (红线总纲第 18 条 + 后端数据库操作 §3 的落地; 存量违规不在此拦):
#   ② append-only 表 (*_log) 禁 UPDATE/DELETE; MyBatis XML 禁 SELECT *           〔数据库操作 §3〕
#   ③ entity/dto 新增 lombok @Data (字节码不可见, ArchUnit 拦不住, 只能文本拦)    〔§2.8-5 ⑥〕
#   ⑥ MyBatis ${} 拼接 (SQL 注入直通车): java 扫剥离注释后的正文行, sql/xml 扫全行 ——
#      参数化一律走 #{} (红线总纲 D 节)
#   ⑨ Map 词表 (Q12, 方法词表刀3 2026-10-19): 拦新增行 new HashMap —— Map.of 优先 (不可变小映射),
#      需 null 值/可变/大映射才 HashMap。存量 8 处循环构建保形
#      (diff 增量扫只罚新增)。豁免登记 (头注登记制, 只减不增, 每条带理由; 登记 = 下面清单加条目
#      + awk 条件追加 file !~ /路径/):
#        - (已清零, 2026-11-01 写法统一刀: AttendanceLeaveBalanceQueryService 存量早随 V117 后续
#          演进清干净、TeamAclService 邻接表改 LinkedHashMap —— 两文件豁免摘除, 词表改 LinkedHashMap
#          为可变 Map 事实标准)
#   (原 ⑨ 判空三正则与 21e 拼接三正则已迁出；2026-10-19 方法词表刀3 判空存量清零)
# 命中 → 明细 + exit 2; server/ 无改动秒退。密钥扫描已合并到 root.secrets.gitleaks（全仓 diff 单源）。
# 链式写法 update/delete 不带表名, 文本拦不住 —— 靠评审, 本脚本只拦带表名的 SQL 串。
set -uo pipefail

# hook 在 linked worktree 会注入 GIT_DIR; 取根时不剥离会把 server/ 子目录当成 worktree 根 (路径双拼)
REPO="$(unset GIT_DIR GIT_WORK_TREE; git -C "$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)" rev-parse --show-toplevel 2>/dev/null)" || {
  echo "✘ check-standards: 不在 git 仓库内, 无法取 diff"
  exit 2
}

# 统一比较起点：基线 ref（HARNESS_BASE 或 main）与 HEAD 的共同祖先 commit，diff 到工作区
get_merge_base() {
  local ref="${HARNESS_BASE:-main}" rev mb
  rev="$(git -C "$REPO" rev-parse --verify "${ref}^{commit}" 2>/dev/null)" || return 1
  mb="$(git -C "$REPO" merge-base "$rev" HEAD 2>/dev/null)" || return 1
  [ -n "$mb" ] || return 1
  printf '%s\n' "$mb"
}
BASE="$(get_merge_base)" || { echo "✘ check-standards: 无法解析比较基线 ${HARNESS_BASE:-main} 或共同祖先" >&2; exit 2; }
DIFF="$(git -C "$REPO" -c core.quotepath=false diff "$BASE" -U0 -- server)"
if [ -z "$DIFF" ]; then
  echo "check-standards: server/ 无改动, 秒退"
  exit 0
fi

# awk 单遍: 追 hunk 新行号, 按扩展名分流 (.java 全规则, .xml/.sql 只扫 SQL 类规则, 其余跳过)
HITS="$(printf '%s\n' "$DIFF" | awk '
function flag(rule) { hits++; printf "%s:%d: [%s] %s\n", file, lineno, rule, substr($0, 2, 120) }
/^--- / { next }
/^\+\+\+ b\// {
  file = substr($0, 7)
  ext = file; sub(/^.*\./, "", ext)
  isjava = (ext == "java")
  issql = (ext == "sql" || ext == "xml")
  next
}
/^@@ / {
  split(substr($3, 2), a, ","); lineno = a[1] - 1; next
}
/^\+/ {
  if (!isjava && !issql) next
  lineno++
  line = substr($0, 2)                         # 剥掉 diff 的 + 前缀, 后续判定全用它
  l = tolower(line)
  if (l ~ /(update[ \t]+|delete[ \t]+from[ \t]+)[a-z0-9_]+_log([ \t(]|$)/) flag("append-only 表 *_log 禁 UPDATE/DELETE")
  if (ext == "xml" && l ~ /select[ \t]+\*/) flag("MyBatis XML 禁 SELECT *, 列显式列出")
  if (issql && l ~ /\$\{/) flag("MyBatis ${} 拼接 — SQL 注入通道, 参数化走 #{}")
  if (!isjava) next
  if (file ~ /\/tools\//) next                 # tools/ 独立单文件生成器 (java 直跑, 无 Spring classpath), BizException 不可用
  code = line; sub(/\/\/.*/, "", code)         # 行注释段不参与判定
  trim = code; sub(/^[ \t]+/, "", trim)
  if (trim ~ /^[*\/]/) next                    # 块注释/javadoc 行
  if (trim ~ /^(import|package)[ \t]/) next
  gsub(/"[^"]*"/, "\"\"", code) # 剥字符串字面量
  if ((file ~ /\/entity\// || file ~ /\/dto\//) && trim ~ /@Data([^A-Za-z]|$)/) flag("entity/DTO 禁 lombok @Data")
  if (file !~ /\/src\/test\// && code ~ /@Value([^A-Za-z]|$)/) flag("项目零 @Value, 配置走 OaProps + yml 占位")
  if (code ~ /\$\{/) flag("MyBatis ${} 拼接 — SQL 注入通道, 参数化走 #{}")
  # ⑨ Map 词表 (Q12): Map.of 优先, 需 null 值/可变/大映射才 HashMap; 存量 8 处循环构建保形
  #    (存量不拦, diff 增量只罚新增); 新增豁免在此条件追加 file !~ /路径/, 与头注⑨登记同步。
  #    正则带 [<(] 吃泛型实参形 (new HashMap<K,V>(), 存量全此形), 也拦裸 new HashMap() 与
  #    java.util.HashMap 全限定形
  if (file !~ /\/src\/test\// && code ~ /new (java\.util\.)?HashMap[ \t]*[<(]/) \
    flag("Map 词表: Map.of 优先 (不可变小映射), 需 null 值/可变/大映射才 new HashMap (Q12; 豁免走头注⑨登记)")
}
END { exit (hits > 0) }')"
RC=$?

if [ "$RC" -ne 0 ]; then
  echo "✘ check-standards 命中 (只看新增行; 存量不在此拦):"
  printf '%s\n' "$HITS"
  exit 2
fi

# 吞异常机械形全量拦 (src/main): catch 体无 throw/log./getMessage( 消费 → 红;
# 例外 // swallow-ok: 理由 登记制 (陈旧即红), 扫描器 server/.agents/scripts/swallow-scan.py 〔红线总纲 10〕)
# ⚠ 不走 xargs: 扫描器从 stdin 读文件清单, xargs 会吃掉管道 stdin 静默扫空集 (异常卫生刀勘误)
SWALLOW_HITS="$(git -C "$REPO" ls-files -- 'server/src/main/*.java' | grep -v '/tools/' |
  python3 "$REPO/server/.agents/scripts/swallow-scan.py" || true)"
if [ -n "$SWALLOW_HITS" ]; then
  printf '%s\n' "$SWALLOW_HITS"
  exit 2
fi

echo "✔ check-standards 通过"
