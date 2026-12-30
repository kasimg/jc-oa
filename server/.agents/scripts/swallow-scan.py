#!/usr/bin/env python3
# swallow-scan.py — 吞异常机械形全量拦扫描器 (check-standards.sh SWALLOW 段调用, 异常卫生刀)
# 口径 (红线总纲 10): src/main 的 catch 块体既不 throw、不 log.、也不消费异常 (getMessage()
# 形, 批量导入逐行收集族) → 判吞, 即红。
# 豁免: 块内或 catch 行挂行注释 `// swallow-ok: 理由` 登记制 (真 best-effort 降级面, 陈旧登记即红);
# 解析回退优先收敛 OaTexts.num/OaTime.parseDate 等单点, 收不掉的才登记。
# 注释/字符串/文本块归一化走 code-only.code_only, 判定只在代码态; 文件清单走 stdin。
# 命中/陈旧登记 → 明细 + exit 1; 无命中 exit 0。
import re
import sys
from importlib.machinery import SourceFileLoader

import os

_SCAN = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'code-only.py')
code_only = SourceFileLoader('code_only', _SCAN).load_module().code_only

CATCH_RE = re.compile(r'\bcatch\s*\(')
CLEAN_RE = re.compile(r'\bthrow\b|\blog\.\b|getMessage\(')
MARKER = 'swallow-ok'
# 兜底单点本体 (OaTexts.num/outNum 与 OaTime.parseDate 的内部 catch 就是收敛出口本身, 类注释明载)
DEF_FILES = ('/common/base/OaTexts.java', '/common/base/OaTime.java')


def scan_file(path):
    if any(path.endswith(d) for d in DEF_FILES):
        return [], []
    with open(path, encoding='utf-8', errors='replace') as f:
        raw_lines = f.read().splitlines()
    raw = '\n'.join(raw_lines) + '\n'
    code = code_only(raw)

    def line_of(pos):
        return raw.count('\n', 0, pos) + 1

    hits, stale = [], []
    used_marker_lines = set()
    i = 0
    while True:
        m = CATCH_RE.search(code, i)
        if m is None:
            break
        j = code.find(')', m.start())
        if j == -1:
            break
        k = j + 1
        while k < len(code) and code[k] in ' \t\r\n':
            k += 1
        if k >= len(code) or code[k] != '{':
            i = m.end()
            continue
        depth, e = 0, k
        while e < len(code):
            if code[e] == '{':
                depth += 1
            elif code[e] == '}':
                depth -= 1
                if depth == 0:
                    break
            e += 1
        body = code[k + 1:e]
        start_ln = line_of(m.start())
        end_ln = line_of(e)
        if not CLEAN_RE.search(body):
            block_lines = raw_lines[start_ln - 1:end_ln]
            marked = any(MARKER in line for line in block_lines)
            if marked:
                for ln in range(start_ln, end_ln + 1):
                    if MARKER in raw_lines[ln - 1]:
                        used_marker_lines.add(ln)
            else:
                line = raw_lines[start_ln - 1].strip() if start_ln - 1 < len(raw_lines) else ''
                hits.append((start_ln, line.strip()[:150]))
        i = e + 1
    for ln, line in enumerate(raw_lines, 1):
        if MARKER in line and ln not in used_marker_lines:
            stale.append((ln, line.strip()[:150]))
    return hits, stale


def main():
    problems = []
    for p in [line.strip() for line in sys.stdin if line.strip()]:
        try:
            hits, stale = scan_file(p)
        except OSError as e:
            problems.append(f'{p}:0: [swallow-scan 读取失败] {e}')
            continue
        for ln, line in hits:
            problems.append(f'{p}:{ln}: [catch 块吞异常 — throw/log/getMessage 均无; 收敛单点或挂 // swallow-ok: 理由] {line}')
        for ln, line in stale:
            problems.append(f'{p}:{ln}: [swallow-ok 登记陈旧 — 块已非吞形, 摘除] {line}')
    if problems:
        print('✘ 吞异常机械形 (全根包全量拦; 例外: throw/log/getMessage 消费形 + // swallow-ok 登记):')
        print('\n'.join(problems))
        sys.exit(1)
    sys.exit(0)


if __name__ == '__main__':
    main()
