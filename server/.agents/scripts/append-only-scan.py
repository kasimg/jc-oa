#!/usr/bin/env python3
# append-only-scan.py — append-only 表删除/更新全量拦扫描器 (定时任务刀收尾刀, 2026-11-14)
# 口径 (红线总纲 18): 继承 AppendOnlyEntity 的实体 (表列仅 id/created_by/created_at, 无 updated_*/deleted)
#   只许 insert; 对它们的 MyBatis-Plus 链式 delete*/update 调用 = 红。
#
# 为什么要有: check-standards.sh 的 append-only 规则正则只认手写 SQL 串 (`delete from xxx_log`),
#   而本仓强制走链式 mapper 写法 —— 表名藏在实体 @TableName 注解里, 正则看不见。定时任务刀
#   sys_op_log (留 180 天) / sys_job_run (留 100 条) 两处保留期删除即落在该盲区。
# 判据: 字段名 -> mapper 类型 (声明形 / 构造参数形) -> BaseMapper<实体> -> 实体 extends AppendOnlyEntity。
#   任一环断裂即跳过 (不猜): 别名 / CTE / 无实体表天然出射程。
# 豁免: 调用行或紧邻上一行挂 `// append-only-ok: 理由` 登记制 (陈旧登记即红, 同 swallow-ok 口径)。
# 注释/字符串归一化走 code-only.code_only (判定只在代码态)。文件清单走 stdin; --check F 单文件模式。
# 命中/陈旧登记 → 明细 + exit 1; 无命中 exit 0。
import os
import re
import sys
from importlib.machinery import SourceFileLoader

_SCAN = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'code-only.py')
code_only = SourceFileLoader('code_only', _SCAN).load_module().code_only

MARKER = 'append-only-ok'
SRC_ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))),
                         'src/main/java')
DELETE_RE = re.compile(r'\b(\w+)\.(delete|deleteById|deleteBatchIds|deleteByMap)\s*\(')
UPDATE_RE = re.compile(r'\b(\w+)\.(update|updateById)\s*\(')
MAPPER_FIELD_RE = re.compile(r'\b(\w*Mapper)\s+(\w+)\s*[;,)]')
ANN_RE = re.compile(r'@(Delete|Update)\b')
BASE_MAPPER_RE = re.compile(r'BaseMapper\s*<\s*(\w+)\s*>')
INTERFACE_RE = re.compile(r'interface\s+(\w+)(?:<[^>]*>)?\s+extends\s+([^{]+)\{')
CLASS_RE = re.compile(r'\bclass\s+(\w+)')
TABLE_RE = re.compile(r'@TableName\(\s*(?:value\s*=\s*)?"([^"]+)"')


def java_files(root):
    for dp, _, fns in os.walk(root):
        for fn in sorted(fns):
            if fn.endswith('.java'):
                yield os.path.join(dp, fn)


def build_maps(root):
    """返回 (mapper名 -> 实体名, 实体名 -> 表名, append-only 实体名集合, append-only 且带 @Delete/@Update 的 mapper 文件)。"""
    mapper_to_entity, entity_to_table, append_only, ann_mappers = {}, {}, set(), []
    for path in java_files(root):
        with open(path, encoding='utf-8', errors='replace') as f:
            text = f.read()
        cls = CLASS_RE.search(text)
        if cls:
            table = TABLE_RE.search(text)
            if table:
                entity_to_table[cls.group(1)] = table.group(1)
            if re.search(r'extends\s+AppendOnlyEntity\b', text):
                append_only.add(cls.group(1))
        iface = INTERFACE_RE.search(text)
        if not iface:
            continue
        entity = BASE_MAPPER_RE.search(iface.group(2))
        if not entity:
            continue
        mapper_to_entity[iface.group(1)] = entity.group(1)
        if ANN_RE.search(code_only(text)):
            ann_mappers.append((path, iface.group(1), entity.group(1)))
    return mapper_to_entity, entity_to_table, append_only, ann_mappers


def scan_file(path, mapper_to_entity, entity_to_table, append_only):
    with open(path, encoding='utf-8', errors='replace') as f:
        raw_lines = f.read().splitlines()
    raw = '\n'.join(raw_lines) + '\n'
    code = code_only(raw)
    code_lines = code.splitlines()

    fields = {}
    for m in MAPPER_FIELD_RE.finditer(code):
        fields[m.group(2)] = m.group(1)

    hits, marked = [], set()
    for idx, line in enumerate(code_lines):
        ln = idx + 1
        m = DELETE_RE.search(line) or UPDATE_RE.search(line)
        if not m:
            continue
        var = m.group(1)
        mapper = fields.get(var) or (var if var in mapper_to_entity else None)
        entity = mapper_to_entity.get(mapper) if mapper else None
        if entity not in append_only:
            continue
        if MARKER in raw_lines[idx] or (idx > 0 and MARKER in raw_lines[idx - 1]):
            # 记「标记所在行」(1-based), 陈旧判定按它比对 —— 记命中行会与标记行错位
            marked.add(idx + 1 if MARKER in raw_lines[idx] else idx)
            continue
        hits.append((ln, entity_to_table.get(entity, '?'), raw_lines[idx].strip()[:140]))

    stale = []
    for ln, line in enumerate(raw_lines, 1):
        if MARKER in line and ln not in marked:
            stale.append((ln, line.strip()[:140]))
    return hits, stale


def scan_mapper_annotations(mapper_to_entity, entity_to_table, append_only):
    """mapper 接口上的 @Delete/@Update 注解 = 同口径 (注解 SQL 也动表)。"""
    hits = []
    for name, entity in mapper_to_entity.items():
        if entity not in append_only:
            continue
        hits.append((name, entity_to_table.get(entity, '?')))
    return hits


def main():
    check_mode = len(sys.argv) > 2 and sys.argv[1] == '--check'
    files = [sys.argv[2]] if check_mode else [line.strip() for line in sys.stdin if line.strip()]

    mapper_to_entity, entity_to_table, append_only, ann_mappers = build_maps(SRC_ROOT)

    problems = []
    for path in files:
        try:
            hits, stale = scan_file(path, mapper_to_entity, entity_to_table, append_only)
        except OSError as e:
            problems.append(f'{path}:0: [append-only-scan 读取失败] {e}')
            continue
        for ln, table, code_line in hits:
            problems.append(
                f'{path}:{ln}: [append-only 表 {table} 被 delete/update — 红线 18: 只增不改; '
                f'确需保留期治理挂 // {MARKER}: 理由 登记] {code_line}')
        for ln, line in stale:
            problems.append(f'{path}:{ln}: [{MARKER} 登记陈旧 — 该行已无命中, 摘除] {line}')

    if check_mode:
        for path, mapper, entity in ann_mappers:
            if entity in append_only:
                problems.append(
                    f'{path}:0: [append-only 表 {entity_to_table.get(entity, "?")} 的 mapper 带 '
                    f'@Delete/@Update 注解 — 注解 SQL 同口径, 删除走归属域写服务] {mapper}')

    if problems:
        print('✘ append-only 表 delete/update (全量拦; 例外 = 行内 // append-only-ok: 理由 登记, 陈旧即红):')
        print('\n'.join(problems))
        sys.exit(1)
    sys.exit(0)


if __name__ == '__main__':
    main()
