#!/usr/bin/env bash
# check-validate-external.sh — 校验外置门禁 (红线总纲 I 节条款 24):
#   *Service.java 里多行 `if (...) { … throw … }` 规则块 = 校验堆积,
#   必须外置域内 *Validator 组件; service 方法体只留「取行 require 单行式 + 委托校验 + 业务动作」。
#   写法口径: ErrorCode.of() 必配 throw; require/requireNonEmpty 方法内自抛、调用点不写 throw。
#   口径 (2026-11-10 收紧): 括号深度扫描 if 块, 块级违规 = 任一形态命中记 1 (字符串/注释已抹除):
#   ① throw 形态: 块内 throw ErrorCode.*.of/require( —— 现行检测不变;
#   ② 裸值 require 自抛: 块内 XxxErrorCode.*.require/requireNonEmpty( 且实参为裸值
#      (括号配对取实参, 实参无「标识符(」取数调用形态) = 对已有值判空当条件性规则出口,
#      语义等同 if+throw, 同属须外置类; 实参含取数调用 (findOrNull(x)/selectById(x) 等取行式)
#      = 红线钦定「取行单行式」的可选分支包裹, 豁免 (存量 7 处全此形态, 2026-11-10 定性)。
#   已知盲区 (靠纪律约束, 见红线 I 节 24): error.require(x) 变量形态 (非 XxxErrorCode. 字面);
#   实参 getter/取值调用形态 (require(getX())/require(rows.get(0))) 误判取数豁免。
#   取行 require 单行式不带 if 天然不命中; 单行 `if (x) throw …` 无大括号不属本条 (存量 0 处);
#   非 Service 类 (Factory/Parser/*Validator/*Guard/*Gate) 的构造期防御不在本条范围。
# 用法:
#   check-validate-external.sh             # 门禁: 全仓扫 *Service.java, 基线外即失败
#   check-validate-external.sh --check F   # 扫单个 java 文件, 命中 exit 1 (fixture 模式)
#   check-validate-external.sh --update    # 重新生成基线 (收编落地后跑)
# 基线: config/validate-external-baseline.txt, 每行 "<相对路径> <违规块数>"; 文件违规数超基线也失败
# (防基线内文件继续滋长)。收编改动落地后记得 --update。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # server/
BASELINE="$ROOT/config/validate-external-baseline.txt"
MODE="${1:-check}"
UPDATE=0
CHECK_FILE=""
if [ "$MODE" = "--update" ]; then
  UPDATE=1
elif [ "$MODE" = "--check" ]; then
  CHECK_FILE="${2:?--check 需要文件参数}"
fi

# G2: 基线只减不增 —— 新增基线行即失败 (基线文件在比较起点尚不存在的首次登记除外,
# 基线一旦存在过, 删除重建即恢复拦截, 无洗白口子); 统一按共同祖先..工作区比较。
# 新校验规则一律外置 *Validator, 不许塞基线洗白; 存量收编后 --update 掉行或下调计数 (下调放行见 decreased_ok)。
# rev:path 须带 ./ 前缀按 server/ 解析 (无前缀按仓根解析恒查无 → G2 静默失效, 2026-11-06 数据域清欠期①修)。
# 改名放行: 基线 ± 行随存量 java 文件改名重定位 (git rename detection 认定, 同 cross-domain-sql 基线
# 「搬家放行」形态)。判据 = ± 行计数相同 + 旧→新路径对出现在 git 改名清单 (内容相似度背书, 防删旧
# 复新洗白: 复制的新文件不会成对出现在 rename 清单)。无 rename 对背书的 + 行照拦。
renamed_ok() {
  local added="$1" renames="$2"
  local new_path count pair
  new_path="${added%% *}"; new_path="${new_path#+}"; count="${added##* }"
  # rename 行字段: $1=旧路径, $2=新路径 (构造时已剥仓根前缀 server/)
  pair="$(printf '%s\n' "$renames" | awk -v n="$new_path" '$2 == n {print $1; exit}')"
  [ -n "$pair" ] || return 1
  git -C "$ROOT" cat-file -e "${BASE}:./${pair}" 2>/dev/null || return 1
  printf '%s\n' "$DIFF_ALL" | grep -qE "^-${pair} ${count}\$" || return 1
  return 0
}

# 计数下调放行 (2026-11-07): 收编后同一文件「-旧行 +新行」且新数 < 旧数 = 基线棘轮下调, 不是新增;
# 原先一律按新增拦, 只能整行删到 0 才收得掉, 部分收编的余量留在基线里成了回潮口子。同数/增数照拦。
decreased_ok() {
  local added="$1" path count old
  path="${added%% *}"; path="${path#+}"; count="${added##* }"
  old="$(printf '%s\n' "$DIFF_ALL" | awk -v p="-${path}" '$1 == p {print $2; exit}')"
  [ -n "$old" ] && [ "$count" -lt "$old" ] 2>/dev/null
}

if [ "$UPDATE" -eq 0 ] && [ -z "$CHECK_FILE" ] && git -C "$ROOT" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  REF="${HARNESS_BASE:-main}"
  REV="$(git -C "$ROOT" rev-parse --verify "${REF}^{commit}" 2>/dev/null)" || { echo "✘ check-validate-external: 无法解析比较基线 ${REF}" >&2; exit 1; }
  BASE="$(git -C "$ROOT" merge-base "$REV" HEAD 2>/dev/null)" || { echo "✘ check-validate-external: 无法计算共同祖先 ${REF}" >&2; exit 1; }
  [ -n "$BASE" ] || { echo "✘ check-validate-external: 无法计算共同祖先 ${REF}" >&2; exit 1; }
  if git -C "$ROOT" cat-file -e "${BASE}:./config/validate-external-baseline.txt" 2>/dev/null; then
    RENAMED_DIFF="$(git -C "$ROOT" -c core.quotepath=false diff "$BASE" -M --name-status -- src/main | awk '$1 ~ /^R/ {sub(/^server\//, "", $2); sub(/^server\//, "", $3); print $2" "$3}')"
    DIFF_ALL="$(git -C "$ROOT" -c core.quotepath=false diff "$BASE" -- config/validate-external-baseline.txt)"
    ADDED="$(printf '%s\n' "$DIFF_ALL" | grep -E '^\+[^+#]' || true)"
    REJECT=""
    if [ -n "$ADDED" ]; then
      while IFS= read -r line; do
        [ -z "$line" ] && continue
        renamed_ok "$line" "$RENAMED_DIFF" || decreased_ok "$line" || REJECT="${REJECT}${line}
"
      done <<EOF_ADDED_LINES
$ADDED
EOF_ADDED_LINES
    fi
    if [ -n "$REJECT" ]; then
      echo "✘ check-validate-external: 基线只减不增 (G2), 不许新增基线行 — 规则判断外置域内 *Validator:"
      printf '%s\n' "$REJECT"
      exit 1
    fi
  fi
fi

python3 - "$ROOT" "$BASELINE" "$UPDATE" "$CHECK_FILE" <<'PYEOF'
import os, re, sys

root, baseline_path, update, check_file = (
    sys.argv[1], sys.argv[2], sys.argv[3] == "1", sys.argv[4])

def strip_comments_and_strings(src):
    """抹注释; 字符串/char 字面量抹成空串, 防串里的 if/throw/花括号把扫描带偏"""
    out, i, n = [], 0, len(src)
    while i < n:
        c = src[i]
        if c == "/" and i + 1 < n and src[i + 1] == "/":
            j = src.find("\n", i)
            i = n if j < 0 else j
        elif c == "/" and i + 1 < n and src[i + 1] == "*":
            j = src.find("*/", i + 2)
            out.append("\n" * src.count("\n", i, j if j > 0 else n))
            i = (j + 2) if j > 0 else n
        elif c in ('"', "'"):
            quote = c
            j = i + 1
            while j < n:
                if src[j] == "\\":
                    j += 2
                    continue
                if src[j] == quote or src[j] == "\n":
                    break
                j += 1
            out.append(quote + quote)
            i = j + 1
        else:
            out.append(c)
            i += 1
    return "".join(out)

THROW_ERR = re.compile(r"throw\s+\w+ErrorCode\.\w+\.(?:of|require)\s*\(")
# 裸值 require 自抛 (A 类): 限定 XxxErrorCode. 字面链, 防 factory.requireId 等域内助手误咬;
# error.require(x) 变量形态不在此正则 (盲区, 靠纪律)。
REQ_SELF = re.compile(r"\b\w+ErrorCode\.\w+\.require(?:NonEmpty)?\s*\(")

def is_bare_value_call(block, open_pos):
    """require( 的 ( 位置起括号配对取实参; 裸值判空 (对已有值当条件性规则出口) → True (违规),
    红线钦定「取行单行式」→ False (豁免)。
    判据: 实参无任何调用 = 裸值违规; 有调用看最外层调用的接收者词根
    (query/mapper/finder/ref/service, 本仓查询组件命名纪律) 才认取数——
    getter/解析工具 (row.getX()/OrgIdUtils.parseOrNull(x)) 对已有值判空, 照违规。"""
    depth, j, n = 1, open_pos + 1, len(block)
    while j < n and depth:
        c = block[j]
        if c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
        j += 1
    if depth:
        return False
    arg = block[open_pos + 1 : j - 1]
    calls = re.findall(r"([A-Za-z_$][\w$]*(?:\.[A-Za-z_$][\w$]*)*)\s*\(", arg)
    if not calls:
        return True
    # 文本第一个调用 = 语法最外层 (f(g()) 的 f 先出现), 其接收者定性质
    recv = calls[0].rsplit(".", 1)[0]
    return not re.search(r"(?i)query|mapper|finder|ref|service", recv)

def block_violation(block):
    """块级违规: throw 形态或裸值 require 自抛任一命中即 True"""
    if THROW_ERR.search(block):
        return True
    for m in REQ_SELF.finditer(block):
        if is_bare_value_call(block, m.end() - 1):
            return True
    return False

def scan(src):
    """括号深度扫描: 每个 if (...) { 块, 块内 throw ErrorCode / 裸值 require 自抛 即违规, 返回行号列表"""
    src = strip_comments_and_strings(src)
    line_starts = [0]
    for i, ch in enumerate(src):
        if ch == "\n":
            line_starts.append(i + 1)
    def lineno(pos):
        lo, hi = 0, len(line_starts) - 1
        while lo < hi:
            mid = (lo + hi + 1) // 2
            if line_starts[mid] <= pos:
                lo = mid
            else:
                hi = mid - 1
        return lo + 1
    hits = []
    i, n = 0, len(src)
    while i < n:
        m = re.compile(r"\bif\s*\(").search(src, i)
        if not m:
            break
        depth, j = 1, m.end()
        while j < n and depth:
            if src[j] == "(":
                depth += 1
            elif src[j] == ")":
                depth -= 1
            j += 1
        k = j
        while k < n and src[k] in " \t\n\r":
            k += 1
        if k < n and src[k] == "{":
            d, e = 1, k + 1
            while e < n and d:
                if src[e] == "{":
                    d += 1
                elif src[e] == "}":
                    d -= 1
                e += 1
            if block_violation(src[k:e]):
                hits.append(lineno(m.start()))
            i = e
        else:
            i = j
    return hits

if check_file:
    try:
        rel = os.path.relpath(check_file, root)
    except ValueError:
        # Windows 跨盘符 (fixture 在 C:, 仓库在 D:) relpath 抛 ValueError -> 退回原路径
        rel = check_file
    hits = scan(open(check_file, encoding="utf-8").read())
    if hits:
        print(f"✘ check-validate-external: {rel} 命中 {len(hits)} 处 if 块内规则校验 throw/裸值 require (外置 *Validator):")
        for ln in hits:
            print(f"  {rel}:{ln}")
        sys.exit(1)
    print(f"✔ check-validate-external: {rel} 通过 (0 处)")
    sys.exit(0)

SRC = os.path.join(root, "src/main/java")
violations = {}
for dp, _, fns in os.walk(SRC):
    for fn in sorted(fns):
        if not fn.endswith("Service.java"):
            continue
        path = os.path.join(dp, fn)
        hits = scan(open(path, encoding="utf-8").read())
        if hits:
            violations[os.path.relpath(path, root).replace(os.sep, "/")] = hits

counts = {f: len(h) for f, h in violations.items()}

if update:
    os.makedirs(os.path.dirname(baseline_path), exist_ok=True)
    with open(baseline_path, "w", encoding="utf-8") as fh:
        fh.write("# 校验外置门禁基线 (check-validate-external.sh): <文件> <if 块内规则校验 (throw/裸值 require) 块数>\n")
        fh.write("# 收编改动落地后 bash .agents/scripts/check-validate-external.sh --update 重生成\n")
        for f in sorted(counts):
            fh.write(f"{f} {counts[f]}\n")
    print(f"check-validate-external: 基线已更新 ({len(counts)} 文件 / {sum(counts.values())} 处)")
    sys.exit(0)

base = {}
if os.path.exists(baseline_path):
    for ln in open(baseline_path, encoding="utf-8"):
        ln = ln.strip()
        if ln and not ln.startswith("#"):
            f, c = ln.rsplit(" ", 1)
            base[f] = int(c)

fresh = {f: c for f, c in counts.items() if base.get(f, 0) < c}
if fresh:
    total = sum(c - base.get(f, 0) for f, c in fresh.items())
    print(f"✘ check-validate-external: {len(fresh)} 文件新增未外置规则块 {total} 处 (红线 I 节 24: 外置域内 *Validator)")
    for f in sorted(fresh):
        for ln in violations[f][:8]:
            print(f"  {f}:{ln}")
        extra = len(violations[f]) - 8
        if extra > 0:
            print(f"  {f}: …等 {extra} 处")
    sys.exit(1)
print(f"✔ check-validate-external 通过 (存量基线 {len(base)} 文件 {sum(base.values())} 处, 新增 0)")
PYEOF
