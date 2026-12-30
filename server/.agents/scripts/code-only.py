#!/usr/bin/env python3
# code-only.py — 注释/字符串/char/文本块归一化共享工具 (判定只在代码态)。
# 由 append-only-scan.py / swallow-scan.py 复用 code_only(text)。
def code_only(text):
    """归一化: 注释/字符串/char/文本块逐字符替换为空格, 保留换行与行列结构。"""
    out = []
    i, n = 0, len(text)
    state = 'code'
    while i < n:
        c = text[i]
        if state == 'code':
            if c == '/' and text.startswith('//', i):
                state = 'line'
                out.append('  ')
                i += 2
                continue
            if c == '/' and text.startswith('/*', i):
                state = 'block'
                out.append('  ')
                i += 2
                continue
            if c == '"':
                if text.startswith('"""', i):
                    state = 'text'
                    out.append('   ')
                    i += 3
                    continue
                state = 'str'
                out.append(' ')
                i += 1
                continue
            if c == "'":
                state = 'chr'
                out.append(' ')
                i += 1
                continue
            out.append(c)
            i += 1
            continue
        if state == 'line':
            if c == '\n':
                state = 'code'
                out.append('\n')
            else:
                out.append(' ')
            i += 1
            continue
        if state == 'block':
            if text.startswith('*/', i):
                state = 'code'
                out.append('  ')
                i += 2
                continue
            out.append('\n' if c == '\n' else ' ')
            i += 1
            continue
        if state in ('str', 'chr'):
            if c == '\\':
                out.append('  ')
                i += 2
                continue
            if (state == 'str' and c == '"') or (state == 'chr' and c == "'"):
                state = 'code'
                out.append(' ')
                i += 1
                continue
            out.append('\n' if c == '\n' else ' ')
            i += 1
            continue
        # text
        if text.startswith('"""', i):
            state = 'code'
            out.append('   ')
            i += 3
            continue
        out.append('\n' if c == '\n' else ' ')
        i += 1
    return ''.join(out)
