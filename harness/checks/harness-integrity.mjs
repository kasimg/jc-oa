import fs from "node:fs";
import path from "node:path";
import { ROOT, fail, parseCheckArgs, pass, runCommand } from "../lib/core.mjs";

const RULE = "root.harness.integrity";
const args = parseCheckArgs(process.argv.slice(2));

if (args.help) {
  console.log("用法: node harness/checks/harness-integrity.mjs [--self-test]");
  process.exit(0);
}

const PYTHON_MATRIX = String.raw`
import json
import os
import subprocess
import sys
import tempfile
from pathlib import Path

bash_guard, write_guard = sys.argv[1], sys.argv[2]
bad = 0
# 钩子在 pre-commit 里被调时会注入 GIT_DIR/GIT_WORK_TREE/GIT_INDEX_FILE, 不剥干净会让
# 临时仓库的 git 命令错用外层索引 (2026-11-14 实测: detached 仓库 commit 报 invalid object / Error building trees)
GIT_KEYS = ("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE")
GIT_ENV = {k: v for k, v in os.environ.items() if k not in GIT_KEYS}


def run(guard, payload):
    return run_raw(guard, json.dumps(payload))


def run_raw(guard, raw):
    # 每次现取 os.environ: 矩阵内子进程需看到当次环境, 不能沿用旧快照
    env = {k: v for k, v in os.environ.items() if k not in GIT_KEYS}
    return subprocess.run([sys.executable, guard], input=raw.encode(), capture_output=True, env=env).returncode


def expect(guard, payload, want, label):
    expect_code(run(guard, payload), want, label)


def expect_raw(guard, raw, want, label):
    expect_code(run_raw(guard, raw), want, label)


def expect_code(code, want, label):
    global bad
    if code != want:
        action = "应拦未拦" if want == 2 else "误拦"
        print(f"{action} (exit {code}): {label}")
        bad += 1


def make_repo(base, name, branch):
    repo = Path(base) / name
    repo.mkdir()
    subprocess.run(
        ["git", "init", "-q", "-b", branch, str(repo)],
        check=True,
        capture_output=True,
        env=GIT_ENV,
    )
    return repo


with tempfile.TemporaryDirectory() as tmp:
    main_repo = make_repo(tmp, "main-repo", "main")
    feature_repo = make_repo(tmp, "feature-repo", "feature")
    feature_cwd = str(feature_repo)
    # detached HEAD 上的提交必须拦——原版只看 main, detached 直通
    detached_repo = make_repo(tmp, "detached-repo", "feature")
    subprocess.run(["git", "-C", str(detached_repo), "-c", "user.email=t@t", "-c", "user.name=t", "commit", "-q", "--allow-empty", "-m", "seed"], check=True, capture_output=True, env=GIT_ENV)
    subprocess.run(["git", "-C", str(detached_repo), "checkout", "-q", "--detach"], check=True, capture_output=True, env=GIT_ENV)
    detached_cwd = str(detached_repo)
    blocked = [
        "cd web && pnpm dev",
        "pnpm run dev",
        "npm run dev:portal",
        "pnpm --filter web dev",
        "npx vite",
        "mvn spring-boot:run",
        'bash -c "npm run dev"',
        "git push --force origin main",
        "git push --force-with-lease",
        "git push -uf origin main",
        "git commit --no-verify -m x",
        "git commit -n -m x",
        # 2026-11-12 刀 A: +refspec 强推与命令替换体此前实测直通 (TODO L233 盲区收口)
        "git push origin +feat/x",
        "echo $(git push --force origin main)",
        "BRANCH=$(git push -f origin x)",
        "echo \`git commit --no-verify -m x\`",
        # 2026-11-09 fail-closed 刀：规整器之前以下写法全部静默漏拦 / 异常放行
        "cd /tmp\ngit push --force origin x",
        "git status;git push --force origin x",
        "true&&git push -f origin x",
        "git push --force origin x && cat <<'EOF'\ndon't\nEOF",
        "cat <<'EOF'\ndon't\nEOF\ngit push --force origin x",
        "echo 'unterminated",
        'bash -c "echo \'x"',
    ]
    allowed = [
        "bash scripts/dev.sh start web --slot 2",
        "bash scripts/dev.sh status",
        "pnpm build",
        "vite build",
        "git push origin main",
        "git commit -m fix",
        "git commit -am fix",
        "git log -n 5",
        "mvn test",
        "rg pnpm dev",
        "git reset --hard HEAD",
        "git clean -fd",
        # fail-closed 不许误伤的常见写法：heredoc 正文 / 注释里的撇号、ANSI-C 引号、重定向、引号内分隔符、续行、算术移位
        "cat <<'EOF'\ndon't\nEOF",
        "cat <<EOF | grep x\nit's ok\nEOF\necho done",
        "cat <<-EOF\n\tdon't\n\tEOF\necho done",
        "ls # don't worry",
        "echo $'it\\'s'",
        "git log -1 2>&1 | tail -5",
        "echo 'a;b' && git log -1",
        "git commit -m \"it's\"",
        "git commit -m 'line1\nline2'",
        "echo a \\\n  && git log -1",
        "echo $((1 << 2))\ngit log -1",
        # 命令替换提取不许误伤的日常写法
        "echo $(date +%F)",
        "STAT=$(git status --porcelain) && echo ok",
        # finish.sh 自动收工不拦: 无参/只读实况 (2026-12-15 起收工改自动流程, 无 token 确认闸)
        "bash scripts/finish.sh",
        "bash scripts/finish.sh --status",
    ]
    for cmd in blocked:
        expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": cmd}, "cwd": feature_cwd}, 2, cmd)
    for cmd in allowed:
        expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": cmd}, "cwd": feature_cwd}, 0, cmd)

    expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": "git commit -m x"}, "cwd": str(main_repo)}, 2, "main 上提交")
    expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": "git merge feature"}, "cwd": str(main_repo)}, 2, "main 上直接合并")
    expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": "git merge main"}, "cwd": feature_cwd}, 0, "feature 同步 main")
    expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": "git commit -m x"}, "cwd": detached_cwd}, 2, "detached HEAD 上提交")
    expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": "git status"}, "cwd": detached_cwd}, 0, "detached HEAD 上只读命令")
    expect(
        bash_guard,
        {"tool_name": "Bash", "tool_input": {"command": f"cd {feature_repo} && git commit -m x"}, "cwd": str(main_repo)},
        0,
        "cd 到分支工作区后提交",
    )
    expect(
        bash_guard,
        {"tool_name": "Bash", "tool_input": {"command": f"cd {main_repo} && git commit -m x"}, "cwd": feature_cwd},
        2,
        "cd 回 main 后提交",
    )
    expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": f"cd {main_repo}\ngit commit -m x"}, "cwd": feature_cwd}, 2, "多行：cd 回 main 后提交")
    expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": f"cd {feature_repo}\ngit commit -m x"}, "cwd": str(main_repo)}, 0, "多行：cd 到分支工作区后提交")
    expect(bash_guard, {"tool_name": "Bash", "tool_input": {"command": "git commit -m 'a\nb'"}, "cwd": str(main_repo)}, 2, "main 上多行提交信息")
    expect_raw(bash_guard, "not json", 2, "Bash 闸：坏 JSON（fail-closed）")
    expect_raw(bash_guard, "[1, 2]", 2, "Bash 闸：JSON 非对象（fail-closed）")
    expect_raw(bash_guard, "", 0, "Bash 闸：空输入放行")

    main_file = str(main_repo / "a.txt")
    feature_file = str(feature_repo / "a.txt")
    expect(write_guard, {"tool_name": "Edit", "tool_input": {"file_path": main_file}, "cwd": str(main_repo)}, 2, "main 上 Edit")
    expect(write_guard, {"tool_name": "Write", "tool_input": {"file_path": main_file}, "cwd": str(main_repo)}, 2, "main 上 Write")
    expect(write_guard, {"tool_name": "Edit", "tool_input": {"file_path": feature_file}, "cwd": feature_cwd}, 0, "分支上 Edit")
    expect(write_guard, {"tool_name": "Edit", "tool_input": {"file_path": "/tmp/jc-oa-outside-repo.txt"}, "cwd": "/tmp"}, 0, "仓外 Edit")
    expect(write_guard, {"tool_name": "ApplyPatch", "tool_input": {"file_path": main_file}, "cwd": str(main_repo)}, 2, "main 上 ApplyPatch（写入别名）")
    expect(write_guard, {"tool_name": "ApplyPatch", "tool_input": {"file_path": feature_file}, "cwd": feature_cwd}, 0, "分支上 ApplyPatch（写入别名）")
    expect(write_guard, {"tool_name": "MultiEdit", "tool_input": {"file_path": main_file}, "cwd": str(main_repo)}, 2, "main 上 MultiEdit")
    expect(write_guard, {"tool_name": "NotebookEdit", "tool_input": {"notebook_path": main_file}, "cwd": str(main_repo)}, 2, "main 上 NotebookEdit")
    expect(write_guard, {"tool_name": "Read", "tool_input": {"file_path": main_file}, "cwd": str(main_repo)}, 0, "main 上 Read 放行")
    expect(write_guard, {"tool_name": "Write", "tool_input": {"file_path": str(main_repo / "no-such-dir" / "x.md")}, "cwd": str(main_repo)}, 2, "main 上往不存在的目录新建文件")
    expect(write_guard, {"tool_name": "Write", "tool_input": {"file_path": str(feature_repo / "no-such-dir" / "x.md")}, "cwd": feature_cwd}, 0, "分支上往不存在的目录新建文件")
    expect(write_guard, {"tool_name": "Write", "tool_input": {"file_path": "rel/x.md"}, "cwd": str(main_repo)}, 2, "main 上相对路径按 cwd 解析")
    expect(write_guard, {"tool_name": "Write", "tool_input": "oops", "cwd": str(main_repo)}, 2, "main 上 tool_input 非对象按 cwd 判")
    expect(write_guard, {"tool_name": "ApplyPatch", "tool_input": {"patch": "x"}, "cwd": str(main_repo)}, 2, "main 上 ApplyPatch 无 file_path 按 cwd 判")
    expect(write_guard, {"tool_name": "apply_patch", "tool_input": {"command": "*** Begin Patch\n*** Add File: rel.txt\n+x\n*** End Patch"}, "cwd": str(main_repo)}, 2, "main 上 Codex apply_patch（相对路径）")
    expect(write_guard, {"tool_name": "apply_patch", "tool_input": {"command": "*** Begin Patch\n*** Update File: " + feature_file + "\n+x\n*** End Patch"}, "cwd": feature_cwd}, 0, "分支上 Codex apply_patch")
    expect(write_guard, {"tool_name": "apply_patch", "tool_input": {"command": "*** Begin Patch\n*** Update File: " + feature_file + "\n+x\n*** End Patch"}, "cwd": str(main_repo)}, 0, "main cwd 但 apply_patch 目标在分支工作区")
    expect(write_guard, {"tool_name": "apply_patch", "tool_input": {"command": "*** Begin Patch\n*** Update File: " + feature_file + "\n*** Add File: " + main_file + "\n+x\n*** End Patch"}, "cwd": feature_cwd}, 2, "apply_patch 多目标含 main 目标")
    expect(write_guard, {"tool_name": "Write", "tool_input": {"file_path": "/tmp/jc-oa-no-such-dir/x.md"}, "cwd": "/tmp"}, 0, "仓外不存在目录放行")
    expect(write_guard, {"tool_name": "Edit", "tool_input": {"file_path": str(feature_repo / "harness" / "rules" / "x.json")}, "cwd": feature_cwd}, 0, "分支上改 harness/rules 放行")
    expect_raw(write_guard, "not json", 2, "写入闸：坏 JSON（fail-closed）")
    expect_raw(write_guard, "", 0, "写入闸：空输入放行")

raise SystemExit(1 if bad else 0)
`;

function runMatrix() {
  const bashGuard = path.join(ROOT, "harness/hooks/guard-bash.py");
  const writeGuard = path.join(ROOT, "harness/hooks/guard-main-write.py");
  const result = runCommand("python3", ["-c", PYTHON_MATRIX, bashGuard, writeGuard], {
    timeoutMs: 60000,
  });
  if (result.error) {
    fail(`${RULE}: 无法运行 python3 守卫矩阵: ${result.error.message}`, 1);
  }
  if (result.code !== 0) {
    console.error(result.stdout.trim());
    console.error(result.stderr.trim());
    fail(`${RULE}: 守卫行为矩阵未通过`, 2);
  }
}

if (args.selfTest) {
  runMatrix();
  pass(`${RULE}: 守卫行为矩阵自检通过（手点 dev server / 强推（含 +refspec）/ 跳门禁 / main 写入、提交、合并；含 ApplyPatch/apply_patch/MultiEdit 写入别名；多行/紧贴控制符/heredoc/命令替换写法与坏输入 fail-closed）`);
  process.exit(0);
}

const errors = [];

// 主入口与端侧红线文档字节钳制：只减不增，防 always-on 文档回胀。
// 正当加内容须显式上调上限（review 可见）。
for (const [rel, cap] of [
  ["AGENTS.md", 4800],
  ["web/AGENTS.md", 4400],
  ["app/AGENTS.md", 2600],
  ["server/.agents/rules/红线总纲.md", 3600],
  ["web/.agents/rules/红线总纲.md", 2800],
  ["app/.agents/rules/红线总纲.md", 1800],
]) {
  const file = path.join(ROOT, rel);
  if (!fs.existsSync(file)) {
    errors.push(`主入口文档缺位: ${rel}`);
    continue;
  }
  const size = fs.statSync(file).size;
  if (size > cap) {
    errors.push(`${rel} ${size} 字节，超过钳制上限 ${cap}（always-on 文档防回胀；正当扩容须显式上调上限）`);
  }
}

const skillsSourceDir = path.join(ROOT, ".agents/skills");
const skillsLinkDir = path.join(ROOT, ".claude/skills");
if (!fs.existsSync(path.join(skillsSourceDir, "oa-dev", "SKILL.md"))) {
  errors.push("技能单源缺位: .agents/skills/oa-dev/SKILL.md");
}
// Windows: git core.symlinks=false 时 symlink 被检出成「装着目标相对路径的文本 stub」,
// lstat().isSymbolicLink() 恒 false —— stub 解析后指向同一目标时同样算接线在位。
function skillLinkResolvesToSource(link, source) {
  if (!fs.existsSync(link)) return false;
  if (fs.lstatSync(link).isSymbolicLink()) {
    return fs.realpathSync(link) === fs.realpathSync(source);
  }
  if (!fs.statSync(link).isFile()) return false;
  const stub = fs.readFileSync(link, "utf8").trim();
  if (!stub) return false;
  const target = path.resolve(path.dirname(link), stub);
  return fs.existsSync(target) && fs.realpathSync(target) === fs.realpathSync(source);
}
// 技能软链自动跟随闸：.agents/skills 每个技能目录都必须在 .claude/skills 有对应软链，
// 新技能漏链即红（2026-11-12 Claude 引擎接线刀从「只钉 oa-dev 一条」升级）。
if (!fs.existsSync(skillsSourceDir)) {
  errors.push("技能单源缺位: .agents/skills/");
} else {
  for (const name of fs.readdirSync(skillsSourceDir)) {
    const source = path.join(skillsSourceDir, name);
    if (!fs.statSync(source).isDirectory()) continue;
    if (!skillLinkResolvesToSource(path.join(skillsLinkDir, name), source)) {
      errors.push(`.claude/skills/${name} 应是指向 .agents/skills/${name} 的软链（技能单源自动跟随）`);
    }
  }
}

// 引擎接线层（.qoder / .claude / .codex）：删除或降级须用户点名，口径登记在 root.harness.integrity；ZCode 专属钩子已由 Orca 编排替代并移除。
const GUARDS = ["harness/hooks/guard-bash.py", "harness/hooks/guard-main-write.py"];
const writeGuardSource = fs.readFileSync(path.join(ROOT, "harness/hooks/guard-main-write.py"), "utf8");
const writeToolsBlock = writeGuardSource.match(/WRITE_TOOLS\s*=\s*\{([^}]*)\}/);
const writeTools = (writeToolsBlock?.[1].match(/"([^"]+)"/g) ?? []).map((quoted) => quoted.slice(1, -1));
if (writeTools.length === 0) {
  errors.push("无法从 guard-main-write.py 解析 WRITE_TOOLS（matcher 覆盖面无从校验）");
}

function covers(entries, toolName) {
  return entries.some((entry) => {
    if (!entry?.matcher) {
      return true;
    }
    try {
      return new RegExp(entry.matcher).test(toolName);
    } catch {
      return false;
    }
  });
}

// 守卫命令必须在运行期取仓根（linked worktree 才跑对脚本），且不写死本机绝对路径。
function checkEngineWiring(label, entries) {
  const commands = entries.flatMap((entry) => entry.hooks ?? []).map((hook) => hook.command ?? "");
  for (const guard of GUARDS) {
    if (!commands.some((command) => command.includes(guard))) {
      errors.push(`${label} PreToolUse 未挂 ${guard}`);
    }
  }
  for (const tool of ["Bash", ...writeTools]) {
    if (!covers(entries, tool)) {
      errors.push(`${label} PreToolUse matcher 未覆盖工具 ${tool}（守卫脚本认得它，接线漏了等于静默放行）`);
    }
  }
  for (const command of commands.filter((item) => GUARDS.some((guard) => item.includes(guard)))) {
    if (!command.includes("git rev-parse --show-toplevel") && !command.includes("QODER_PROJECT_DIR")) {
      errors.push(`${label} 守卫命令未在运行期取仓根（worktree 会跑错脚本）: ${command}`);
    }
    if (/(^|["'\s])\/(Users|home)\//.test(command)) {
      errors.push(`${label} 守卫命令写死了本机绝对路径: ${command}`);
    }
  }
}

const qoderSettingsFile = path.join(ROOT, ".qoder/settings.json");
if (!fs.existsSync(qoderSettingsFile)) {
  errors.push("缺 .qoder/settings.json（Qoder 钩子接线）");
} else {
  try {
    const qoder = JSON.parse(fs.readFileSync(qoderSettingsFile, "utf8"));
    checkEngineWiring("Qoder", qoder.hooks?.PreToolUse ?? []);
  } catch (error) {
    errors.push(`.qoder/settings.json 不可解析: ${error.message}`);
  }
}

const claudeSettingsFile = path.join(ROOT, ".claude/settings.json");
if (!fs.existsSync(claudeSettingsFile)) {
  errors.push("缺 .claude/settings.json（Claude 钩子接线）");
} else {
  try {
    const claude = JSON.parse(fs.readFileSync(claudeSettingsFile, "utf8"));
    checkEngineWiring("Claude", claude.hooks?.PreToolUse ?? []);
  } catch (error) {
    errors.push(`.claude/settings.json 不可解析: ${error.message}`);
  }
}

const codexHooksFile = path.join(ROOT, ".codex/hooks.json");
if (!fs.existsSync(codexHooksFile)) {
  errors.push("缺 .codex/hooks.json（Codex 钩子接线）");
} else {
  try {
    const codex = JSON.parse(fs.readFileSync(codexHooksFile, "utf8"));
    checkEngineWiring("Codex", codex.hooks?.PreToolUse ?? []);
  } catch (error) {
    errors.push(`.codex/hooks.json 不可解析: ${error.message}`);
  }
}

// 守卫是 fail-open（脚本异常一律放行），所以「跑得起来」这件事交给门禁兜底。
const pythonProbe = runCommand("python3", ["--version"], { timeoutMs: 5000 });
if (pythonProbe.error || pythonProbe.code !== 0) {
  errors.push("python3 不可用：守卫会 fail-open 静默放行，先装好 python3");
}

for (const guard of ["harness/hooks/guard-bash.py", "harness/hooks/guard-main-write.py"]) {
  const file = path.join(ROOT, guard);
  if (!fs.existsSync(file)) {
    errors.push(`缺守卫脚本: ${guard}`);
  } else {
    try {
      fs.accessSync(file, fs.constants.X_OK);
    } catch {
      errors.push(`守卫脚本不可执行: ${guard}`);
    }
  }
}

const selfTestsSkipped = process.env.HARNESS_UNCHANGED === "1";
const matrixCovered = process.env.HARNESS_MATRIX_COVERED === "1";

if (errors.length > 0) {
  for (const error of errors) {
    console.error(`  ${error}`);
  }
  fail(`${RULE}: 适配层自检失败 ${errors.length} 项`, 2);
}

if (!selfTestsSkipped && !matrixCovered) {
  runMatrix();
}
pass(`${RULE}: 回答风格指针 / 技能软链全量自动跟随 / Qoder+Claude+Codex hooks 接线与 matcher 覆盖面 / 主入口字节钳制 / 守卫行为全部通过${selfTestsSkipped ? "（钩子自测跳过: harness 未改动）" : ""}`);
