#!/usr/bin/env python3
"""PreToolUse Bash 闸（引擎适配单源，Claude/Qoder/Codex 接线）：拦截绕过 harness 的命令。

命中 -> exit 2（引擎拦下命令，stderr 作为反馈交给模型）；未命中 -> exit 0。
fail-closed（2026-11-09 拍板）：判不了就不放——输入不是 JSON、命令切不开、守卫自身异常一律 exit 2；
非 Bash 工具 / 空命令照常放行。行为矩阵钉在 harness/checks/harness-integrity.mjs。
真值单源仍是 scripts/dev.sh、.githooks/pre-commit 与 AGENTS.md，本脚本只挡「手点命令」。
"""
from __future__ import annotations

import json
import os
import re
import shlex
import subprocess
import sys

CONTROL = {";", "&&", "||", "|", "&"}
SHELLS = {"sh", "bash", "zsh", "dash"}
WRAPPERS = {"sudo", "env", "time", "nohup", "command", "exec", "builtin"}
PACKAGE_MANAGERS = {"npm", "pnpm", "yarn", "bun"}
MAVEN = {"mvn", "mvnw", "mvn.cmd"}

# Windows 绝对路径含反斜杠, shlex.split 会把它当转义符吃掉
# (cd C:\Users\x\repo → token 变成 C:Usersxrepo) → cd 目标认不出, main 上的提交就漏拦。
# 切分前把这类路径换成占位符, 切分后再还原 (只动路径, 不动命令其余部分)。
_WIN_ABS_PATH = re.compile(r"[A-Za-z]:[\\/][^\s'\"`|;&<>()]+")

_HEREDOC = re.compile(r"<<(-?)[ \t]*(['\"]?)([A-Za-z_][A-Za-z0-9_]*)\2")
_OPERATORS = ("&&", "||", ";", "|", "&")  # 长的在前
_WORD_START = " \t;&|("
FAIL_CLOSED_HINT = (
    "守卫 fail-closed：判不了就不放。命令写法问题 → 改写成能解析的形式（长文本走 heredoc 或文件）；"
    "守卫自身故障 → 修 harness/hooks/guard-bash.py，或临时在 .claude/settings.json / .qoder/settings.json / .codex/hooks.json 摘该钩子后重启会话"
)


def _skip_heredoc_bodies(command: str, i: int, pending: list[tuple[str, bool]]) -> int:
    """从 i（标记行之后的行首）起按登记顺序跳过各 heredoc 正文，返回其后的位置。"""
    for name, dash in pending:
        while i < len(command):
            end = command.find("\n", i)
            line = command[i:] if end < 0 else command[i:end]
            i = len(command) if end < 0 else end + 1
            if (line.lstrip("\t") if dash else line) == name:
                break
    return i


def _ansi_c(command: str, i: int) -> tuple[str, int]:
    """$'...'（ANSI-C 引号，反斜杠转义）→ 去转义后重新单引号化，shlex 才切得动；i 指向 $。"""
    j, buf = i + 2, []
    while j < len(command):
        ch = command[j]
        if ch == "\\" and j + 1 < len(command):
            buf.append(command[j + 1])  # 只为切词：\n 之类按字面字符留着就够
            j += 2
            continue
        if ch == "'":
            return shlex.quote("".join(buf)), j + 1
        buf.append(ch)
        j += 1
    raise ValueError("$'...' 引号不闭合")


def normalize(command: str) -> str:
    """把 bash 命令规整成 shlex 能按段切开的形态（守卫只看命令骨架，不看数据）：
    ① 引号外换行 → 段分隔 ;（多行命令逐行成段），反斜杠续行并回一行；
    ② 引号外控制符 ; && || | & 两侧补空格（a;b、a&&b 紧贴写法也切得开）；
    ③ 引号外词首 # 起到行尾是注释，剔掉（注释里的撇号不再搅乱切词）；
    ④ heredoc 正文整段剔除（<<EOF / <<'EOF' / <<-EOF：正文是数据不是命令，shlex 也不认）；
    ⑤ $'...' 去转义后重新引号化。
    2026-11-09 实测前四类写法都能让强推/main 提交静默漏拦。引号不闭合抛 ValueError（上层 fail-closed 拦）。"""
    out: list[str] = []
    pending: list[tuple[str, bool]] = []
    quote: str | None = None
    prev, arith = " ", 0
    i, n = 0, len(command)
    while i < n:
        ch = command[i]
        if quote:
            if ch == "\\" and quote == '"' and i + 1 < n:
                out.append(command[i : i + 2])
                i += 2
                continue
            out.append(ch)
            if ch == quote:
                quote = None
            prev = ch
            i += 1
            continue
        if ch == "\\":
            if command.startswith("\n", i + 1):  # 续行
                i += 2
                continue
            out.append(command[i : i + 2])
            prev = "a"
            i += 2
            continue
        if ch == "$" and command.startswith("'", i + 1):
            quoted, i = _ansi_c(command, i)
            out.append(quoted)
            prev = "'"
            continue
        if ch in "'\"":
            quote = ch
            out.append(ch)
            prev = ch
            i += 1
            continue
        if ch == "#" and prev in _WORD_START:
            end = command.find("\n", i)
            i = n if end < 0 else end
            continue
        if ch == "\n":
            out.append(" ; ")
            prev = " "
            i = _skip_heredoc_bodies(command, i + 1, pending)
            pending = []
            continue
        if command.startswith("((", i):  # 算术 (( )) / $(( )) 里的 << 是移位不是 heredoc
            arith += 1
        elif command.startswith("))", i) and arith:
            arith -= 1
        if arith == 0 and command.startswith("<<", i) and not command.startswith("<<<", i):
            match = _HEREDOC.match(command, i)
            if match:
                pending.append((match.group(3), match.group(1) == "-"))
                out.append(" ")
                prev = " "
                i = match.end()
                continue
        op = next((o for o in _OPERATORS if command.startswith(o, i)), None)
        if op:
            out.append(f" {op} ")
            prev = " "
            i += len(op)
            continue
        out.append(ch)
        prev = ch
        i += 1
    if quote:
        raise ValueError("引号不闭合")
    return "".join(out)


def split_command(command: str) -> list[str]:
    saved: list[str] = []

    def _stash(match: re.Match) -> str:
        saved.append(match.group(0))
        return f"\x00P{len(saved) - 1}\x00"

    tokens = shlex.split(_WIN_ABS_PATH.sub(_stash, normalize(command)))
    if not saved:
        return tokens

    def _restore(token: str) -> str:
        for idx, original in enumerate(saved):
            token = token.replace(f"\x00P{idx}\x00", original)
        return token

    return [_restore(tok) for tok in tokens]

GIT_OPTIONS_WITH_ARG = {
    "-C",
    "-c",
    "--git-dir",
    "--work-tree",
    "--namespace",
    "--exec-path",
    "--config-env",
}
COMMIT_OPTIONS_WITH_ARG = {
    "-m",
    "--message",
    "-F",
    "--file",
    "-C",
    "--reuse-message",
    "--author",
    "--date",
    "-S",
}
PM_OPTIONS_WITH_ARG = {"--prefix", "--dir", "-C", "--filter", "-F", "--reporter", "--loglevel"}
VITE_ALLOW = {"build", "preview", "optimize", "--version", "-v", "--help", "-h"}


def is_flag(tok: str) -> bool:
    return tok.startswith("-") and tok != "-"


def short_cluster_has(tok: str, ch: str) -> bool:
    return tok.startswith("-") and not tok.startswith("--") and ch in tok[1:]


def basename(tok: str) -> str:
    return tok.rsplit("/", 1)[-1]


def split_segments(tokens: list[str]) -> list[list[str]]:
    segments: list[list[str]] = []
    current: list[str] = []
    for tok in tokens:
        if tok in CONTROL:
            if current:
                segments.append(current)
            current = []
        else:
            current.append(tok)
    if current:
        segments.append(current)
    return segments


def first_non_flag(args: list[str], with_arg: set[str]) -> tuple[str | None, list[str]]:
    i = 0
    while i < len(args):
        tok = args[i]
        if is_flag(tok):
            i += 2 if tok in with_arg else 1
            continue
        return tok, args[i + 1 :]
    return None, []


def git_env() -> dict[str, str]:
    # hook 会注入 GIT_DIR/GIT_WORK_TREE, 不剥离会让 git -C 指向外层仓库而非目标仓库
    env = os.environ.copy()
    env.pop("GIT_DIR", None)
    env.pop("GIT_WORK_TREE", None)
    return env


def current_branch(repo_dir: str) -> str | None:
    for argv in (["symbolic-ref", "--short", "HEAD"], ["rev-parse", "--abbrev-ref", "HEAD"]):
        try:
            result = subprocess.run(
                ["git", "-C", repo_dir, *argv],
                capture_output=True,
                text=True,
                timeout=5,
                env=git_env(),
            )
        except (OSError, subprocess.TimeoutExpired):
            return None
        if result.returncode == 0 and result.stdout.strip():
            return result.stdout.strip()
    return None


def repo_dir_for(args: list[str], cwd: str) -> str:
    for i, tok in enumerate(args):
        if tok == "-C" and i + 1 < len(args):
            target = args[i + 1]
            return target if os.path.isabs(target) else os.path.join(cwd, target)
    return cwd


def check_git(args: list[str], cwd: str) -> str | None:
    sub, rest = first_non_flag(args, GIT_OPTIONS_WITH_ARG)
    if sub == "push":
        for tok in rest:
            if tok.startswith("--force") or tok == "-f" or short_cluster_has(tok, "f"):
                return "禁止强推（--force / --force-with-lease / -f）：合并只走 scripts/finish.sh"
            if tok.startswith("+") and len(tok) > 1:
                # +refspec 前缀 = 该引用强制推送 (git push origin +feat/x)，2026-11-12 实测原版直通
                return "禁止 +refspec 强推（git push origin +分支 = 对该分支强推）：强推一律禁止，合并只走 scripts/finish.sh"
    if sub == "commit":
        i = 0
        while i < len(rest):
            tok = rest[i]
            if tok in COMMIT_OPTIONS_WITH_ARG:
                i += 2
                continue
            if tok == "--no-verify" or short_cluster_has(tok, "n"):
                return "禁止跳过 pre-commit 门禁（--no-verify / -n）：门禁红了就修，修不了停下来问用户"
            i += 1
        if current_branch(repo_dir_for(args, cwd)) == "HEAD":
            return "HEAD 处于 detached 状态（worktree 池的空闲位）：先 git checkout -b <type>/名 再提交；撞脏位停下问用户"
    if sub in {"commit", "merge"} and current_branch(repo_dir_for(args, cwd)) == "main":
        if sub == "commit":
            return "当前在 main 分支：先建分支工作区再提交；完成后跑 bash scripts/finish.sh 自动收工"
        return "禁止在 main 上直接合并：收工合并走 bash scripts/finish.sh"
    return None


def check_vite(args: list[str]) -> str | None:
    if any(tok in VITE_ALLOW for tok in args):
        return None
    return "禁止直接跑 vite dev server：一律 bash scripts/dev.sh start web|portal [--slot 1-3]"


def check_package_manager(name: str, args: list[str]) -> str | None:
    sub, rest = first_non_flag(args, PM_OPTIONS_WITH_ARG)
    if sub is None:
        return None
    if sub in {"run", "run-script"}:
        script, script_args = first_non_flag(rest, PM_OPTIONS_WITH_ARG)
    elif sub in {"exec", "dlx"}:
        script, script_args = first_non_flag(rest, set())
        if script == "vite":
            return check_vite(script_args)
        return None
    else:
        script, script_args = sub, rest
    if script == "vite":
        return check_vite(script_args)
    if script == "dev" or script.startswith("dev:"):
        return f"禁止手点 {name} 起 dev server：一律 bash scripts/dev.sh start web|portal [--slot 1-3]"
    return None


def check_finish(args: list[str]) -> str | None:
    """收工链已改自动流程，finish.sh 参数不再拦（仅保留函数位防旧引用）。"""
    return None


def analyze_segment(segment: list[str], cwd: str, depth: int) -> str | None:
    i = 0
    while i < len(segment):
        tok = segment[i]
        if "=" in tok and not tok.startswith("=") and tok.split("=", 1)[0].isidentifier():
            i += 1
            continue
        if basename(tok) in WRAPPERS:
            i += 1
            while i < len(segment) and (is_flag(segment[i]) or "=" in segment[i]):
                i += 1
            continue
        break
    if i >= len(segment):
        return None
    name = basename(segment[i])
    args = segment[i + 1 :]

    if name in SHELLS:
        for j, tok in enumerate(args):
            if tok in {"-c", "-lc", "-ic"} or (tok.startswith("-") and tok.endswith("c")):
                script = " ".join(args[j + 1 :])
                if not script:
                    return None
                if depth >= 3:
                    raise ValueError("嵌套 shell 超过 3 层")
                # 内层切不开同样 fail-closed：ValueError 上抛到 judge 统一拦
                return analyze_tokens(split_command(script), cwd, depth + 1)
        # bash 直接执行 finish.sh 的形态 (bash scripts/finish.sh ...): -c 嵌套形态由上面递归覆盖
        return check_finish(args)
    if name == "git":
        return check_git(args, cwd)
    if name == "finish.sh":
        return check_finish(args)
    if name in PACKAGE_MANAGERS:
        return check_package_manager(name, args)
    if name in {"npx", "bunx"}:
        binary, binary_args = first_non_flag(args, set())
        if binary == "vite":
            return check_vite(binary_args)
        return None
    if name == "vite":
        return check_vite(args)
    if name in MAVEN:
        if any(tok == "spring-boot:run" for tok in args):
            return "禁止手点 mvn spring-boot:run：一律 bash scripts/dev.sh start api [--slot 1-3]"
    return None


def cd_target(segment: list[str], cwd: str) -> str | None:
    """识别 `cd <目录>` 段并返回切换后的目录；payload cwd 是工作区根，
    不解析命令里的 cd 会把 linked worktree 里的提交误判成外层 main 提交。"""
    i = 0
    while i < len(segment):
        tok = segment[i]
        if "=" in tok and not tok.startswith("=") and tok.split("=", 1)[0].isidentifier():
            i += 1
            continue
        if basename(tok) in WRAPPERS:
            i += 1
            while i < len(segment) and (is_flag(segment[i]) or "=" in segment[i]):
                i += 1
            continue
        break
    if i >= len(segment) or basename(segment[i]) != "cd":
        return None
    target = segment[i + 1] if i + 1 < len(segment) else os.path.expanduser("~")
    if not target or target == "-":
        return cwd
    return target if os.path.isabs(target) else os.path.join(cwd, target)


def analyze_tokens(tokens: list[str], cwd: str, depth: int = 0) -> str | None:
    for segment in split_segments(tokens):
        switched = cd_target(segment, cwd)
        if switched is not None:
            cwd = switched
            continue
        reason = analyze_segment(segment, cwd, depth)
        if reason:
            return reason
    return None


# 命令替换体（$() / 反引号）shlex 切不开（token 被撕碎, git 名拼不出）→ 单独提出整段再分析。
# 嵌套写法 $(echo $(git push -f)) 的外层提取不到, 但内层总会被单层正则单独捕到;
# $(( )) 算术替换因 "$((" 后紧跟 "(" 不匹配 \$\(([^()]*)\) 天然豁免。子 shell 括号 ( ) 不分析（shortcut: 罕见写法, 靠门禁兜底）。
_SUBSTITUTIONS = (re.compile(r"`([^`]*)`"), re.compile(r"\$\(([^()]*)\)"))


def extract_substitutions(command: str) -> list[str]:
    snippets: list[str] = []
    for pattern in _SUBSTITUTIONS:
        snippets.extend(match.group(1) for match in pattern.finditer(command))
    return [snippet for snippet in snippets if snippet.strip()]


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
    if payload.get("tool_name") != "Bash":
        return 0
    tool_input = payload.get("tool_input")
    command = tool_input.get("command", "") if isinstance(tool_input, dict) else ""
    if not command:
        return 0
    cwd = payload.get("cwd") or os.getcwd()
    try:
        tokens = split_command(command)
        reason = analyze_tokens(tokens, str(cwd))
        if not reason:
            for snippet in extract_substitutions(command):
                reason = analyze_tokens(split_command(snippet), str(cwd))
                if reason:
                    break
    except ValueError as exc:
        return deny(f"命令切不开（{exc}）——{FAIL_CLOSED_HINT}")
    return deny(reason) if reason else 0


def main() -> int:
    try:
        return judge(sys.stdin.read())
    except Exception as exc:  # 守卫自身出错同样不放行 (fail-closed)
        return deny(f"守卫自检异常 {type(exc).__name__}: {exc}——{FAIL_CLOSED_HINT}")


if __name__ == "__main__":
    sys.exit(main())
