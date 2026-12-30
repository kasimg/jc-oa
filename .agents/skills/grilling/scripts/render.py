#!/usr/bin/env python3
"""Read one JSON question array on stdin and print an Orca inline visual directive."""
import json
import os
import sys
from html import escape
from pathlib import Path
from string import ascii_uppercase
from tempfile import NamedTemporaryFile

HEADER = """<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>访谈</title>
<style>
*{box-sizing:border-box}
body{margin:0;background:var(--background,#fff);color:var(--foreground,#171717);
  font:16px/1.75 var(--font-sans,system-ui),sans-serif;overflow-wrap:anywhere}
article{
  --ink:var(--foreground,#191919);--paper:var(--background,#fff);--r:var(--radius,10px);
  --q:light-dark(#b44133,#ff9582);--key:light-dark(#275eb3,#91baff);
  --good:light-dark(#006748,#68e3b8);--note:light-dark(#935500,#ffc573);
  --surface:color-mix(in srgb,var(--ink) 5%,var(--paper));
  background:var(--surface);padding:clamp(16px,3vw,24px);border-radius:calc(var(--r) + 5px);
  box-shadow:inset 0 0 0 1px color-mix(in srgb,var(--ink) 9%,transparent)}
article+article{margin-top:22px}
h2{font-size:19px;line-height:1.55;margin:0 0 15px;font-weight:650;letter-spacing:.01em}
h2 b{color:var(--q);font:700 16px var(--font-mono,monospace);padding-right:14px;
  border-right:1px solid color-mix(in srgb,var(--ink) 18%,transparent)}
p{margin:0 0 7px;font-size:15px;color:color-mix(in srgb,var(--ink) 78%,var(--paper))}
p:last-of-type{font-size:16px;font-weight:550;color:inherit;margin:0}
ul{list-style:none;margin:16px 0;padding:6px;box-shadow:inset 0 1px 3px #0002;
  background:var(--paper);border-radius:var(--r)}
li{display:flex;align-items:baseline;gap:12px;padding:10px 14px;line-height:1.65;
  white-space:pre-line;border-radius:8px;background:color-mix(in srgb,var(--ink) 9%,var(--paper));
  color:color-mix(in srgb,var(--ink) 90%,var(--paper))}
li+li{margin-top:5px}
li b{flex:none;display:grid;place-items:center;font:650 14px var(--font-mono,monospace);
  width:25px;height:25px;border-radius:7px;color:var(--key);background:color-mix(in srgb,var(--key) 13%,transparent)}
.chosen{border-radius:9px;background:color-mix(in srgb,var(--good) 14%,var(--surface));
  box-shadow:inset 0 0 0 1px color-mix(in srgb,var(--good) 20%,transparent);
  font-weight:600;color:color-mix(in srgb,var(--ink) 70%,var(--good))}
.chosen b{background:var(--good);color:var(--paper)}
.chosen small{color:var(--good);margin-left:auto;white-space:nowrap;font-size:12px;align-self:center}
@media(max-width:480px){li{gap:9px}.chosen small span{display:none}}
@media(max-width:430px){li{padding:9px 8px}}
.rec,footer{display:flex;gap:.55em;align-items:baseline}
svg{width:1.15em;height:1.15em;flex:none;align-self:flex-start;margin-top:.25em;
  stroke:currentColor;stroke-width:1.9;stroke-linecap:round;stroke-linejoin:round;fill:none}
.rec{padding-top:1px;font-size:15px;line-height:1.72;color:color-mix(in srgb,var(--ink) 88%,var(--paper))}
.rec svg,.rec b{color:var(--note)}
footer{margin-top:12px;font-size:13px;line-height:1.65;color:var(--muted-foreground,#606673)}
footer svg{width:1.1em;height:1.1em}
pre{white-space:pre-wrap;padding:16px;background:var(--muted,#f5f5f5);
  font:14px/1.55 var(--font-mono,monospace);border-radius:var(--radius,8px)}
</style>
</head>
<body><main>
"""

BULB = '<path d="M9 17c0-4-4-4-4-9a7 7 0 1 1 14 0c0 5-4 5-4 9zM10 21h4"/>'
DOC = '<path d="M14 2H5v20h14V7zM9 12h6M9 16h4M14 2v5h5"/>'


def icon(shape):
    return f'<svg viewBox="0 0 24 24" aria-hidden="true">{shape}</svg>'


def text(value, field):
    if not isinstance(value, str) or not value.strip():
        raise ValueError(f"{field} 需要非空文本")
    return escape(value if field == "code" else value.strip())


def question(q):
    n = q["n"]
    title = text(q.get("title"), "title")
    body = "".join(f"<p>{line}</p>" for line in text(q.get("body"), "body").splitlines() if line.strip())
    options = q.get("options")
    if not isinstance(options, list) or not 2 <= len(options) <= 26:
        raise ValueError("options 需要 2 至 26 个选项")
    labels = ascii_uppercase[:len(options)]
    pick = text(q.get("pick"), "pick").upper()
    if len(pick) != 1 or pick not in labels:
        raise ValueError(f"推荐项必须是 {labels} 中的一个字母")
    items = []
    for key, value in zip(labels, options):
        style = ' class="chosen"' if key == pick else ""
        badge = '<small aria-label="推荐">✓<span> 推荐</span></small>' if key == pick else ""
        items.append(f'<li{style}><b>{key}</b><span>{text(value, key)}</span>{badge}</li>')
    reason = text(q.get("reason"), "reason")
    basis = text(q.get("basis", "无现成依据，需新拍板。"), "basis")
    code = f'<pre><code>{text(q["code"], "code")}</code></pre>' if "code" in q else ""
    before, after = (code, "") if q.get("code_after") is not True else ("", code)
    return f"""<article>
<h2><b>Q{n}</b>　{title}</h2>
{body}
{before}<ul>{"".join(items)}</ul>{after}
<div class="rec">{icon(BULB)}<span><b>建议理由　</b>{reason}</span></div>
<footer>{icon(DOC)}<span>依据　{basis}</span></footer>
</article>
"""


def render(questions):
    if not isinstance(questions, list) or not questions:
        raise ValueError("输入应为本轮问题组成的非空 JSON 数组")
    parts = [HEADER]
    seen = set()
    for i, q in enumerate(questions, 1):
        n = q.get("n") if isinstance(q, dict) else None
        if type(n) is not int or n <= 0 or n in seen:
            raise ValueError(f"第 {i} 题的 n 应为不重复的正整数")
        seen.add(n)
        try:
            parts.append(question(q))
        except ValueError as exc:
            raise ValueError(f"Q{n} {exc}") from exc
    parts.append("</main></body></html>\n")
    page = "".join(parts).encode("utf-8")
    if len(page) >= 512_000:
        raise ValueError("本轮内容超出 Orca 内嵌大小限制")
    return page


def main():
    directory = os.environ.get("ORCA_CHAT_SCRATCH_DIR")
    if not directory:
        sys.exit("没有 Orca 聊天目录，请使用 Markdown。")
    try:
        page = render(json.load(sys.stdin))
        with NamedTemporaryFile(dir=directory, prefix="grilling-", suffix=".html", delete=False) as f:
            f.write(page)
    except (ValueError, OSError) as exc:
        sys.exit(f"无法生成访谈页：{exc}")
    print(f'::orca-visual{{file="{Path(f.name).name}" title="访谈"}}')


if __name__ == "__main__":
    main()
