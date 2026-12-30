#!/usr/bin/env bash
# check-cross-domain-sql.sh — 跨域 SQL 闸 (红线总纲 19b P2, 2026-11-06 SQL 闸刀; 同日数据域清欠期①闸形升级):
#   mapper/*.java 的 SQL 引用别域表:
#     R 读引用 (from/join)  = 消费域只读投影; 须登记的必须进基线, 新增 = 红 (评审登记)
#       钦定投影形态免登记 (三条件缺一照旧登记): 文件名 *RefMapper.java + 全文件无跨域写 + 该表只出现在
#       无聚合的语句里 (聚合族 count/sum/avg/min/max/*_agg( · group by · over( , 按单条 SQL 字面量判)
#       stats 豁免段: com.jc.oa.stats 报表域 = 法定跨域只读消费域, 读不登记; 跨域写 = 红且不可登记
#     W 写引用 (insert into / update / delete from) = 跨域写, 新增 = 红 (改走归属域写服务); 契约裁定例外进特批名单
#   表→域映射由 @TableName 全仓自动推导 (hros 按第二段子包细分; sys_msg_template 归 msg
#   这类前缀跨域天然正确); 映射外标识符 (CTE 名/别名/无实体表) 跳过; 注释先抹再抽串。
# 用法:
#   check-cross-domain-sql.sh             # 门禁: 全仓扫 mapper/, 基线与特批名单外即失败
#   check-cross-domain-sql.sh --check F   # 扫单个 java 文件, 须登记的跨域引用 exit 1 (fixture 模式, 判据同门禁)
#   check-cross-domain-sql.sh --update    # 重新生成基线 (收编落地后跑; 特批名单内的行不进基线)
# 基线 (欠账, 终态清零): config/cross-domain-sql-baseline.txt, 行格式 "W|R <相对路径> <表>"。
#   精确: 基线行须仍有对应引用, 陈旧行 = 红 (收编 commit 内同步 --update 清行, 防死行给回潮留口子)。
#   G2 只减不增: 按 (W|R, 表) 计数, 新增行须有同类同表删行抵消 (行搬家, 评审点验), 孤立新增 = 红。
# 特批名单 (点名例外, 2026-11-06 数据域清欠期②): config/cross-domain-sql-named.txt, 手工维护,
#   行格式 "W|R <相对路径> <表>  # 理由" —— 理由必填 (缺 = 红), 引用消失 = 陈旧红; stats 跨域写不可特批。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"   # server/
BASELINE="$ROOT/config/cross-domain-sql-baseline.txt"
MODE="${1:-check}"
UPDATE=0
CHECK_FILE=""
if [ "$MODE" = "--update" ]; then
  UPDATE=1
elif [ "$MODE" = "--check" ]; then
  CHECK_FILE="${2:?--check 需要文件参数}"
fi

BASE=""
if [ "$UPDATE" -eq 0 ] && [ -z "$CHECK_FILE" ]; then
  REF="${HARNESS_BASE:-main}"
  REV="$(git -C "$ROOT" rev-parse --verify "${REF}^{commit}" 2>/dev/null)" || { echo "✘ check-cross-domain-sql: 无法解析比较基线 ${REF}" >&2; exit 1; }
  BASE="$(git -C "$ROOT" merge-base "$REV" HEAD 2>/dev/null)" || { echo "✘ check-cross-domain-sql: 无法计算共同祖先 ${REF}" >&2; exit 1; }
  [ -n "$BASE" ] || { echo "✘ check-cross-domain-sql: 无法计算共同祖先 ${REF}" >&2; exit 1; }
fi

python3 - "$ROOT" "$BASELINE" "$UPDATE" "$CHECK_FILE" "$BASE" <<'PYEOF'
import os, re, subprocess, sys
from collections import Counter

root, baseline_path, update, check_file, base_commit = (
    sys.argv[1], sys.argv[2], sys.argv[3] == "1", sys.argv[4], sys.argv[5])

READ_RE = re.compile(r"\b(?:from|join)\s+([a-z][a-z0-9_]{2,})", re.I)
WRITE_RE = re.compile(r"\b(?:insert\s+into|delete\s+from|update)\s+([a-z][a-z0-9_]{2,})", re.I)
TN_RE = re.compile(r'@TableName\(\s*(?:value\s*=\s*)?"([a-z0-9_]+)"')
PKG_RE = re.compile(r"package\s+(com\.jc\.oa[\w.]*)\s*;")
# 聚合族: 出现即视为「算出来的值」(业务口径嫌疑), 该语句里的跨域读不享受投影免登记
AGG_RE = re.compile(r"\b(?:count|sum|avg|min|max|\w+_agg)\s*\(|\bgroup\s+by\b|\bover\s*\(", re.I)
REF_SUFFIX = "RefMapper.java"
STATS_DOMAIN = "stats"   # 报表域 (三段式第三段): 跨域只读不登记, 跨域写即红
BASELINE_REL = "config/cross-domain-sql-baseline.txt"
NAMED_REL = "config/cross-domain-sql-named.txt"
NAMED_ROW_RE = re.compile(r"^[WR] \S+\.java [a-z][a-z0-9_]*$")

def domain_of(pkg):
    p = pkg[len("com.jc.oa."):] if pkg.startswith("com.jc.oa.") else pkg
    parts = [x for x in p.split(".") if x]
    if not parts:
        return None
    if parts[0] == "hros" and len(parts) > 1:
        return "hros." + parts[1]
    return parts[0]

def strip_comments(src):
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src

def string_literals(src):
    out, i, n = [], 0, len(src)
    while i < n:
        if src.startswith('"""', i):
            j = src.find('"""', i + 3)
            j = n if j < 0 else j
            out.append(src[i + 3:j])
            i = j + 3
        elif src[i] == '"':
            j = i + 1
            while j < n and src[j] != '"':
                j += 2 if src[j] == "\\" else 1
            out.append(src[i + 1:j])
            i = j + 1
        else:
            i += 1
    return out

# 表→域映射: @TableName 全仓推导 (自维护, 新表加实体即入图)。
# 确定性裁定 (2026-12-16 Windows 兼容修): os.walk 顺序随平台/文件系统漂移, 一表双实体
# (如 sys_field_data 由 system.SysFieldDataEntity 与 supplier.SupExtDataEntity 同映) 时
# 原 setdefault 先到先得会把归属域 mapper 误判跨域 (mac 恰好绿/Windows 红)。
# 裁定: 类名 = 表名驼峰 (±Entity 后缀) 的实体 = 归属域 (优先 0); 其余按排序 walk 先到先得 (优先 1)。
def camel(t):
    return "".join(w.capitalize() for w in t.split("_"))

table_dom = {}
table_prio = {}
src_root = os.path.join(root, "src/main/java", "com", "jc", "oa")
for dp, _, fns in sorted(os.walk(src_root)):
    for fn in sorted(fns):
        if not fn.endswith(".java"):
            continue
        path = os.path.join(dp, fn)
        rel_pkg = os.path.relpath(path, src_root)[:-5].replace(os.sep, ".")
        d = domain_of(rel_pkg)
        m = TN_RE.search(open(path, encoding="utf-8").read())
        if m and d:
            t = m.group(1)
            stem = fn[:-5]
            prio = 0 if stem in (camel(t), camel(t) + "Entity") else 1
            if t not in table_dom or prio < table_prio[t]:
                table_dom[t] = d
                table_prio[t] = prio

# 共享载体表归属 override (config/cross-domain-sql-owner.txt): 多实体映射同表时
# setdefault first-wins 随 os.walk 目录序漂移 (Windows NTFS 字母序 vs Linux ext4 创建序),
# 同代码异平台红绿不一致; 对钉死权威域的共享载体表覆盖推导值 (2026-12-16 固资数据权限刀)。
owner_path = os.path.join(root, "config/cross-domain-sql-owner.txt")
if os.path.exists(owner_path):
    for line in open(owner_path, encoding="utf-8"):
        parts = line.split("#", 1)[0].split()
        if len(parts) == 2:
            table_dom[parts[0]] = parts[1]

def scan_text(md, fname, text):
    """返回 (须登记的跨域读表, 跨域写表); 钦定投影形态 (三条件) 与 stats 豁免段的读免登记。"""
    text = strip_comments(text)
    reads, agg_reads, writes = set(), set(), set()
    for lit in string_literals(text):
        agg = AGG_RE.search(lit) is not None
        for t in READ_RE.findall(lit):
            td = table_dom.get(t)
            if td and td != md:
                reads.add(t)
                if agg:
                    agg_reads.add(t)
        for t in WRITE_RE.findall(lit):
            td = table_dom.get(t)
            if td and td != md:
                writes.add(t)
    if md == STATS_DOMAIN:
        return set(), writes
    if fname.endswith(REF_SUFFIX) and not writes:
        return agg_reads, writes
    return reads, writes

def write_hint(md):
    return "stats 报表域只读, 跨域写不可登记" if md == STATS_DOMAIN else "改走归属域写服务"

def g2_unpaired_additions():
    """G2: 对共同祖先..工作区新增的基线行须有同类同表删行抵消 (行搬家); 返回孤立新增行 (首次登记不查)。
    rev:path 必须写 ./ 前缀才按 server/ 解析 —— 无前缀按仓根解析恒查无, 期①前 G2 即因此静默失效。"""
    git = ["git", "-C", root]
    if subprocess.run(git + ["cat-file", "-e", f"{base_commit}:./{BASELINE_REL}"], capture_output=True).returncode != 0:
        return []
    diff = subprocess.run(
        git + ["-c", "core.quotepath=false", "diff", base_commit, "--", BASELINE_REL],
        capture_output=True, text=True).stdout
    added, removed = [], Counter()
    for ln in diff.splitlines():
        if not ln or ln[0] not in "+-" or ln.startswith(("+++", "---")):
            continue
        row = ln[1:].strip()
        if not row or row.startswith("#"):
            continue
        parts = row.split()
        key = (parts[0], parts[-1])
        if ln[0] == "+":
            added.append((key, row))
        else:
            removed[key] += 1
    unpaired = []
    for key, row in added:
        if removed[key] > 0:
            removed[key] -= 1
        else:
            unpaired.append(row)
    return unpaired

def load_named():
    """特批名单: 返回 ({行: 理由}, 格式错误行); 行 = "W|R <相对路径> <表>", "#" 后为理由 (必填)。"""
    named, bad = {}, []
    path = os.path.join(root, NAMED_REL)
    if not os.path.exists(path):
        return named, bad
    for no, ln in enumerate(open(path, encoding="utf-8"), 1):
        s = ln.strip()
        if not s or s.startswith("#"):
            continue
        row, _, reason = s.partition("#")
        row = " ".join(row.split())
        if NAMED_ROW_RE.match(row) and reason.strip():
            named[row] = reason.strip()
        else:
            bad.append(f"L{no}: {s}")
    return named, bad

if check_file:
    content = open(check_file, encoding="utf-8").read()
    pm = PKG_RE.search(content)
    md = domain_of(pm.group(1)) if pm else None
    if md is None:
        print(f"✘ check-cross-domain-sql: {check_file} 无 com.jc.oa package 声明, 无法判域")
        sys.exit(1)
    reads, writes = scan_text(md, os.path.basename(check_file), content)
    if reads or writes:
        print(f"✘ check-cross-domain-sql: {check_file} 须登记的跨域 SQL 引用 (读 {len(reads)} / 写 {len(writes)}):")
        for t in sorted(writes):
            print(f"  W {t} —— 跨域写, {write_hint(md)} (总纲 19b)")
        for t in sorted(reads):
            print(f"  R {t} —— 跨域读须登记: 非钦定投影形态 (非 *RefMapper / 文件含跨域写 / 聚合语句), 有口径走归属域门面 (总纲 19b)")
        sys.exit(1)
    print(f"✔ check-cross-domain-sql: {check_file} 通过 (0 处)")
    sys.exit(0)

violations = {}   # rel -> (须登记读表, 跨域写表)
stats_writes = []
for dp, _, fns in sorted(os.walk(src_root)):
    segs = os.path.relpath(dp, src_root).replace(os.sep, "/").split("/")
    for fn in sorted(fns):
        # 2026-11-07 从严刀: 射程 = mapper 目录段全部 java + 目录外文件名 *Mapper.java
        # (收编共享内核 datascope 的 OrgScopeRefMapper: 钦定投影形态免登记, 写聚合/跨域写即红)。
        if not fn.endswith(".java") or ("mapper" not in segs and not fn.endswith("Mapper.java")):
            continue
        path = os.path.join(dp, fn)
        rel = "src/main/java/com/jc/oa/" + os.path.relpath(path, src_root).replace(os.sep, "/")
        md = domain_of(rel[len("src/main/java/"):-5].replace("/", "."))
        reads, writes = scan_text(md, fn, open(path, encoding="utf-8").read())
        if reads or writes:
            violations[rel] = (reads, writes)
        if md == STATS_DOMAIN:
            stats_writes += [(rel, t) for t in sorted(writes)]

if update:
    named, bad = load_named()
    if bad or stats_writes:
        if bad:
            print(f"✘ check-cross-domain-sql: 特批名单格式错 {len(bad)} 行 (格式 'W|R <相对路径> <表>  # 理由', 理由必填), 未更新:")
            for b in bad:
                print(f"  {b}")
        if stats_writes:
            print(f"✘ check-cross-domain-sql: stats 报表域跨域写 {len(stats_writes)} 处不可登记基线 (总纲 19b), 未更新:")
            for f, t in stats_writes:
                print(f"  W {f} {t}")
        sys.exit(1)
    os.makedirs(os.path.dirname(baseline_path), exist_ok=True)
    with open(baseline_path, "w", encoding="utf-8") as fh:
        fh.write("# 跨域 SQL 闸基线 (check-cross-domain-sql.sh): W <文件> <表> = 跨域写契约存量 / R <文件> <表> = 跨域读投影登记\n")
        fh.write("# 只减不增; 收编后 bash .agents/scripts/check-cross-domain-sql.sh --update 重生成 (特批名单行不进基线)\n")
        for f in sorted(violations):
            for t in sorted(violations[f][1]):
                if f"W {f} {t}" not in named:
                    fh.write(f"W {f} {t}\n")
        for f in sorted(violations):
            for t in sorted(violations[f][0]):
                if f"R {f} {t}" not in named:
                    fh.write(f"R {f} {t}\n")
    tw = sum(len(v[1]) for v in violations.values())
    tr = sum(len(v[0]) for v in violations.values())
    tw -= sum(len([t for t in violations[f][1] if f"W {f} {t}" in named]) for f in violations)
    tr -= sum(len([t for t in violations[f][0] if f"R {f} {t}" in named]) for f in violations)
    print(f"check-cross-domain-sql: 基线已更新 ({len(violations)} 文件 / W {tw} / R {tr}; 特批名单 {len(named)} 行不进基线)")
    sys.exit(0)

base = set()
if os.path.exists(baseline_path):
    for ln in open(baseline_path, encoding="utf-8"):
        ln = ln.strip()
        if ln and not ln.startswith("#"):
            base.add(ln)
named, named_bad = load_named()

need = set()
for f, (reads, writes) in violations.items():
    need |= {f"W {f} {t}" for t in writes} | {f"R {f} {t}" for t in reads}
stats_rows = {f"W {f} {t}" for f, t in stats_writes}
named_set = set(named)
fresh = sorted((need - base - named_set) | (stats_rows - named_set))
stale = sorted((base - need) | (base & named_set) | (named_set - need) | (named_set & stats_rows))
unpaired = g2_unpaired_additions()
if named_bad or fresh or stale or unpaired:
    if named_bad:
        print(f"✘ check-cross-domain-sql: 特批名单格式错 {len(named_bad)} 行 (格式 'W|R <相对路径> <表>  # 理由', 理由必填):")
        for b in named_bad:
            print(f"  {b}")
    if unpaired:
        print(f"✘ check-cross-domain-sql: 基线只减不增 (G2), 孤立新增 {len(unpaired)} 行 (无同类同表删行抵消, 不是行搬家):")
        for row in unpaired:
            print(f"  {row} —— 有业务口径走归属域门面; 纯投影走消费域 RefMapper 钦定形态 (免登记); 契约例外进特批名单 {NAMED_REL}")
    if fresh:
        print(f"✘ check-cross-domain-sql: 新增须登记的跨域 SQL 引用 {len(fresh)} 处 (总纲 19b):")
        for row in fresh:
            if row in stats_rows:
                hint = f"跨域写: {write_hint(STATS_DOMAIN)}"
            elif row.startswith("W "):
                hint = f"跨域写: {write_hint(None)}; 契约裁定例外进特批名单 {NAMED_REL} (带理由)"
            else:
                hint = "跨域读: 消费域 RefMapper 钦定投影形态免登记; 聚合/有口径走归属域门面"
            print(f"  {row} —— {hint}")
    if stale:
        print(f"✘ check-cross-domain-sql: 陈旧/冲突行 {len(stale)} 行, 同 commit 清行 (基线跑 --update, 特批名单手删):")
        for row in stale:
            if row in named_set and row in stats_rows:
                tag = " [特批] —— stats 报表域跨域写不可特批, 删行改代码"
            elif row in named_set and row in base:
                tag = " [基线与特批重复] —— 跑 --update 清基线行"
            elif row in named_set:
                tag = " [特批] —— 引用已消失, 删特批行"
            else:
                tag = " —— 引用已收编或已转钦定投影形态"
            print(f"  {row}{tag}")
    sys.exit(1)
print(f"✔ check-cross-domain-sql 通过 (基线 {len(base)} 行, 特批 {len(named)} 行, 新增 0, 陈旧 0)")
PYEOF
