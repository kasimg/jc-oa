#!/usr/bin/env python3
"""PreToolUse 写入闸（引擎适配单源，Claude/Qoder/Codex 接线）：main 分支上禁止写入类工具。

覆盖 Edit/Write/MultiEdit/NotebookEdit，外加 ApplyPatch 别名与 Codex 的 apply_patch
（matcher 按别名匹配，payload 可能带原名；Codex patch 文本里解析目标路径）。
按目标文件所在 worktree 的 HEAD 判分支（linked worktree 各自独立）。
fail-closed（2026-11-09 拍板）：输入不是 JSON / 守卫自身异常一律 exit 2；判不出目标文件按 cwd 判分支。
行为矩阵钉在 harness/checks/harness-integrity.mjs。
真值单源 = AGENTS.md「分支与收工循环」；本脚本只保证正常写入路径过不去 main。
"""
from __future__ import annotations

import json
import os
import re
import subprocess
import sys

WRITE_TOOLS = {"Edit", "Write", "MultiEdit", "NotebookEdit", "ApplyPatch", "apply_patch"}
FAIL_CLOSED_HINT = (
    "守卫 fail-closed：判不了就不放。守卫自身故障 → 修 harness/hooks/guard-main-write.py，"
    "或临时在 .claude/settings.json / .qoder/settings.json / .codex/hooks.json 摘该钩子后重启会话"
)
_PATCH_TARGET = re.compile(r"^\*\*\* (?:Add File|Update File|Delete File|Move to):\s*(.+?)\s*$", re.MULTILINE)


def git_env() -> dict[str, str]:
    # hook 会注入 GIT_DIR/GIT_WORK_TREE, 不剥离会让 git -C 指向外层仓库而非目标仓库
    env = os.environ.copy()
    env.pop("GIT_DIR", None)
    env.pop("GIT_WORK_TREE", None)
    return env


def git_output(args: list[str]) -> str | None:
    try:
        result = subprocess.run(
            ["git", *args],
            capture_output=True,
            text=True,
            timeout=5,
            env=git_env(),
        )
    except (OSError, subprocess.TimeoutExpired):
        return None
    if result.returncode != 0:
        return None
    return result.stdout.strip()


def repo_top(path: str) -> str | None:
    start = path if os.path.isdir(path) else os.path.dirname(path) or "."
    # Write 会连父目录一起建：目标目录还不存在时上溯到最近的已存在祖先，
    # 否则 git -C 失败被当成「不在仓库」放行（2026-11-09 实测漏口）
    while not os.path.isdir(start):
        parent = os.path.dirname(start)
        if not parent or parent == start:
            break
        start = parent
    return git_output(["-C", start, "rev-parse", "--show-toplevel"])


def branch_of(path: str) -> str | None:
    top = repo_top(path)
    if not top:
        return None
    # symbolic-ref 对未出生的 main（裸 git init）也有效；rev-parse 兜底 detached HEAD
    return git_output(["-C", top, "symbolic-ref", "--short", "HEAD"]) or git_output(
        ["-C", top, "rev-parse", "--abbrev-ref", "HEAD"]
    )


def repo_rel(repo: str, target: str) -> str:
    rel = os.path.relpath(os.path.realpath(target), os.path.realpath(repo))
    return rel.replace(os.sep, "/") if os.sep != "/" else rel




def deny(reason: str) -> int:
    print(f"[jc-oa guard] {reason}", file=sys.stderr)
    return 2


def judge(raw: str) -> int:
    try:
        payload = json.loads(raw) if raw.strip() else {}
    except json.JSONDecodeError:
        return deny(f"钩子输入不是 JSON——{FAIL_CLOSED_HINT}")
    if not isinstance(payload, dict):
        return deny(f"钩子输入不是 JSON 对象——{FAIL_CLOSED_HINT}")
    if payload.get("tool_name") not in WRITE_TOOLS:
        return 0
    tool_input = payload.get("tool_input")
    if not isinstance(tool_input, dict):
        tool_input = {}  # 判不出目标文件就按 cwd 判分支，不整体放行
    cwd = str(payload.get("cwd") or os.getcwd())
    raw_targets = [str(tool_input.get("file_path") or tool_input.get("notebook_path") or "")]
    if not raw_targets[0] and payload.get("tool_name") in {"ApplyPatch", "apply_patch"}:
        patch = tool_input.get("command") or tool_input.get("patch")
        if isinstance(patch, str):
            raw_targets = [match.strip().strip("\"'") for match in _PATCH_TARGET.findall(patch)]
    targets = []
    for item in raw_targets or [cwd]:
        if not item:
            continue
        targets.append(item if os.path.isabs(item) else os.path.join(cwd, item))
    if not targets:
        targets = [cwd]
    for target in targets:
        if branch_of(target) == "main":
            return deny(
                "当前在 main 分支：先建分支工作区（git worktree add ../jc-oa-<任务> -b <分支>）再改文件；完成后等用户确认合并+三删"
            )
    return 0


def main() -> int:
    try:
        return judge(sys.stdin.read())
    except Exception as exc:  # 守卫自身出错同样不放行 (fail-closed)
        return deny(f"守卫自检异常 {type(exc).__name__}: {exc}——{FAIL_CLOSED_HINT}")


if __name__ == "__main__":
    sys.exit(main())
