// 临时 Git 仓行为自测：统一比较起点/中文原文路径/检查脚本跨提交比较/triggerPaths 分流/轻量收工链。
// 不调用 verify/meta-check/finish 的真实门禁，避免递归；由 meta-check 在 harness 或检查脚本/finish.sh 改动时触发。
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { loadRules } from "./core.mjs";
import { resolveChangeBase, changedFiles } from "./change-base.mjs";
import { scopeTouched } from "./rule-scope.mjs";
import { touchesHarness } from "../verify.mjs";

const HERE = path.dirname(fileURLToPath(import.meta.url));
const REPO = path.dirname(path.dirname(HERE));
const failures = [];
const check = (cond, name) => {
  if (!cond) failures.push(name);
};

function expectedFastRuleIds(paths) {
  return loadRules()
    .filter((rule) => rule.tier === "fast" && scopeTouched(rule, paths))
    .map((rule) => rule.id)
    .sort();
}

const GIT_ENV = { ...process.env };
delete GIT_ENV.GIT_DIR;
delete GIT_ENV.GIT_WORK_TREE;
delete GIT_ENV.GIT_INDEX_FILE;

function run(command, args, { cwd, env } = {}) {
  return spawnSync(command, args, {
    cwd,
    env: { ...GIT_ENV, ...(env ?? {}) },
    encoding: "utf8",
    timeout: 60000,
  });
}

function git(cwd, ...args) {
  const result = run("git", ["-C", cwd, ...args]);
  if (result.status !== 0) {
    throw new Error(`git ${args.join(" ")} 失败: ${result.stderr}`);
  }
  return result.stdout.trim();
}

function write(root, rel, content) {
  const file = path.join(root, rel);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, content);
}

function initRepo(root, branch = "main") {
  git(root, "init", "-q", "-b", branch);
  git(root, "config", "user.email", "t@t");
  git(root, "config", "user.name", "t");
}

function commitAll(root, message) {
  git(root, "add", "-A");
  git(root, "commit", "-qm", message);
}

const tmpRoots = [];

try {
  // 1. 统一比较起点 = 共同祖先，比较到工作区（含已提交/暂存/未暂存/未跟踪），中文路径保持原文
  {
    const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "scope-base-"));
    tmpRoots.push(tmp);
    initRepo(tmp);
    write(tmp, "中文原文件.txt", "base\n");
    write(tmp, "待删.txt", "del\n");
    write(tmp, "工作区文件.txt", "base\n");
    write(tmp, "main独有.txt", "main\n");
    commitAll(tmp, "base");
    const baseSha = git(tmp, "rev-parse", "HEAD");
    git(tmp, "checkout", "-q", "-b", "feat/demo");
    write(tmp, "中文新增.txt", "add\n");
    git(tmp, "mv", "中文原文件.txt", "改名后.txt");
    git(tmp, "rm", "-q", "待删.txt");
    commitAll(tmp, "feature");
    git(tmp, "checkout", "-q", "main");
    write(tmp, "main独有.txt", "main ahead\n");
    commitAll(tmp, "main ahead");
    git(tmp, "checkout", "-q", "feat/demo");
    write(tmp, "工作区文件.txt", "worktree\n");
    write(tmp, "docs/任务计划-中文未跟踪-2026-12-18.md", "plan\n");

    const resolved = resolveChangeBase("main", { cwd: tmp });
    check(resolved.ok && resolved.commit === baseSha, "比较起点应取共同祖先而非 main 新头或 HEAD");
    const changed = changedFiles(baseSha, { cwd: tmp });
    const files = changed.ok ? changed.files : [];
    check(files.includes("中文新增.txt"), "中文已提交新增路径应按原文出现");
    check(files.includes("改名后.txt"), "中文改名后的新路径应按原文出现");
    check(files.includes("待删.txt"), "中文删除路径应出现");
    check(files.includes("工作区文件.txt"), "未暂存工作区改动应出现");
    check(files.includes("docs/任务计划-中文未跟踪-2026-12-18.md"), "中文未跟踪计划应按原文出现");
    check(!files.includes("main独有.txt"), "main 独有改动不应算入共同祖先到工作区");
    const bad = resolveChangeBase("不存在的基线", { cwd: tmp });
    check(!bad.ok, "基线解析失败应直接报错不放行");
  }

  // 2. 检查脚本覆盖已提交改动 + 基线错误不放行
  {
    const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "scope-scripts-"));
    tmpRoots.push(tmp);
    initRepo(tmp);
    write(tmp, "web/package.json", '{"dependencies":{},"devDependencies":{}}\n');
    write(tmp, "web/src/a.ts", "export const a = 1;\n");
    write(tmp, "server/src/main/java/A.java", "package x;\npublic class A {}\n");
    write(tmp, "web/.agents/scripts/check-web.sh", fs.readFileSync(path.join(REPO, "web/.agents/scripts/check-web.sh"), "utf8"));
    write(tmp, "server/.agents/scripts/check-standards.sh", fs.readFileSync(path.join(REPO, "server/.agents/scripts/check-standards.sh"), "utf8"));
    commitAll(tmp, "base");
    const baseSha = git(tmp, "rev-parse", "HEAD");
    git(tmp, "checkout", "-q", "-b", "feat/demo");
    write(tmp, "web/src/a.ts", "export const a = 1;\nconst h = '<b v-html=\"x\"></b>';\n");
    write(tmp, "server/src/main/java/A.java", "package x;\npublic class A { void f() { new HashMap<>(); } }\n");
    commitAll(tmp, "committed violations");
    const worktreeClean = git(tmp, "status", "--porcelain") === "";
    check(worktreeClean, "行为测试仓库应为干净工作区");

    const web = run("bash", ["web/.agents/scripts/check-web.sh"], { cwd: tmp, env: { HARNESS_BASE: baseSha } });
    check(web.status === 2, `check-web 应拦住已提交违规（得到 ${web.status}）`);
    const standards = run("bash", ["server/.agents/scripts/check-standards.sh"], { cwd: tmp, env: { HARNESS_BASE: baseSha } });
    check(standards.status === 2, `check-standards 应拦住已提交违规（得到 ${standards.status}）`);
    const badBase = run("bash", ["web/.agents/scripts/check-web.sh"], { cwd: tmp, env: { HARNESS_BASE: "不存在的基线" } });
    check(badBase.status === 2, `基线无效时 check-web 应拒绝放行（得到 ${badBase.status}）`);
  }

  // 3. touchesHarness 与 triggerPaths 分流：harness 等门禁路径触发 meta/integrity，业务代码与文档跳过
  {
    check(touchesHarness(["scripts/finish.sh"]), "改 scripts/finish.sh 应触发 harness 自测");
    check(touchesHarness(["server/.agents/scripts/check-standards.sh"]), "改后端检查脚本应触发 harness 自测");
    check(touchesHarness(["web/.agents/scripts/check-web.sh"]), "改前端检查脚本应触发 harness 自测");
    check(!touchesHarness(["docs/任务计划-x.md"]), "纯文档改动不应触发 harness 自测");

    const cases = [
      ["harness/checks/branch-name.mjs", true, "harness 改动应触发 meta/integrity"],
      [".githooks/pre-commit", true, ".githooks 改动应触发 meta/integrity"],
      ["AGENTS.md", true, "根 AGENTS.md 改动应触发 meta/integrity"],
      ["scripts/finish.sh", true, "finish.sh 改动应触发 meta/integrity"],
      [".agents/rules/10-strict-rules.md", true, "根 .agents 改动应触发 meta/integrity"],
      [".claude/settings.json", true, ".claude 改动应触发 meta/integrity"],
      ["web/src/a.ts", false, "web/src 业务改动应跳过 meta/integrity"],
      ["server/src/main/java/A.java", false, "server 业务改动应跳过 meta/integrity"],
      ["docs/README.md", false, "纯文档改动应跳过 meta/integrity"],
    ];
    for (const [file, shouldTrigger, name] of cases) {
      const ids = expectedFastRuleIds([file]);
      const got = ids.includes("root.harness.meta") && ids.includes("root.harness.integrity");
      check(got === shouldTrigger, `${name}（${file} 得 ${got}）`);
    }
  }

  // 4. 轻量收工链：fetch/ff → merge --no-ff → main 单次 fast+migration-hygiene → push（失败回滚）→ 按改动面精准重启槽 1
  {
    const realFinish = fs.readFileSync(path.join(REPO, "scripts/finish.sh"), "utf8");
    const verifyStub = [
      'import fs from "node:fs";',
      'import { execFileSync } from "node:child_process";',
      "const args = process.argv.slice(2);",
      "const cwd = fs.realpathSync(process.cwd());",
      "const mainDir = fs.realpathSync(process.env.MAIN_DIR_PATH);",
      'const code = args[0] === "fast" && cwd === mainDir ? Number(process.env.FAST_RC || 0) : 0;',
      'let originMain = "";',
      'try { originMain = execFileSync("git", ["--git-dir", process.env.ORIGIN_BARE, "rev-parse", "main"], { encoding: "utf8" }).trim(); } catch {}',
      'fs.appendFileSync(process.env.VERIFY_LOG, JSON.stringify({ cwd, args, originMain, code }) + "\\n");',
      "process.exit(code);",
    ].join("\n");

    const scenario = ({ remoteAhead = false, fastRc = 0, failPush = false, featureFiles = { "README.md": "feature\n" } }) => {
      const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "scope-finish-"));
      tmpRoots.push(tmp);
      const origin = path.join(tmp, "origin.git");
      git(tmp, "init", "-q", "--bare", "-b", "main", origin);
      const seed = path.join(tmp, "seed");
      fs.mkdirSync(seed);
      initRepo(seed);
      write(seed, "README.md", "base\n");
      write(seed, "scripts/finish.sh", realFinish);
      write(seed, "harness/verify.mjs", verifyStub);
      commitAll(seed, "base");
      git(seed, "remote", "add", "origin", origin);
      git(seed, "push", "-q", "origin", "main");
      const mainDir = path.join(tmp, "main");
      git(tmp, "clone", "-q", origin, mainDir);
      git(mainDir, "config", "user.email", "t@t");
      git(mainDir, "config", "user.name", "t");
      const root = path.join(tmp, "root");
      git(mainDir, "worktree", "add", "-q", root, "-b", "feat/demo");
      for (const [rel, content] of Object.entries(featureFiles)) {
        write(root, rel, content);
      }
      commitAll(root, "feature");
      let remoteTip = git(origin, "rev-parse", "main");
      if (remoteAhead) {
        const other = path.join(tmp, "other");
        git(tmp, "clone", "-q", origin, other);
        git(other, "config", "user.email", "t@t");
        git(other, "config", "user.name", "t");
        write(other, "远端新增.txt", "remote\n");
        commitAll(other, "remote ahead");
        git(other, "push", "-q", "origin", "main");
        remoteTip = git(origin, "rev-parse", "main");
      }
      if (failPush) {
        const preReceive = path.join(origin, "hooks", "pre-receive");
        fs.writeFileSync(preReceive, "#!/usr/bin/env bash\necho 'simulated push reject' >&2\nexit 1\n");
        fs.chmodSync(preReceive, 0o755);
      }
      const state = path.join(tmp, "state");
      const logFile = path.join(tmp, "verify.log");
      const sshLogFile = path.join(tmp, "ssh.log");
      const binDir = path.join(tmp, "bin");
      fs.mkdirSync(binDir, { recursive: true });
      write(
        binDir,
        "orca",
        [
          "#!/usr/bin/env bash",
          'if [[ "$*" == *"worktree rm"* ]]; then',
          '  for a in "$@"; do',
          '    case "$a" in path:*) git -C "$PWD" worktree remove --force "${a#path:}" ;; esac',
          "  done",
          "fi",
          "exit 0",
        ].join("\n") + "\n",
      );
      fs.chmodSync(path.join(binDir, "orca"), 0o755);
      write(
        binDir,
        "ssh",
        `#!/usr/bin/env bash\nprintf '%s\\n' "$*" >> ${JSON.stringify(sshLogFile)}\nexit 0\n`,
      );
      fs.chmodSync(path.join(binDir, "ssh"), 0o755);
      const result = run("bash", [path.join(root, "scripts/finish.sh")], {
        cwd: root,
        env: {
          HARNESS_STATE_DIR: state,
          OA_FINISH_SSH: "dev-box",
          OA_FINISH_DIR: "/srv/jc-oa",
          PATH: `${binDir}:${process.env.PATH}`,
          MAIN_DIR_PATH: mainDir,
          ORIGIN_BARE: origin,
          VERIFY_LOG: logFile,
          FAST_RC: String(fastRc),
        },
      });
      // 等后台 ssh 桩落盘（毫秒级）
      const waitStart = Date.now();
      while (result.status === 0 && !fs.existsSync(sshLogFile) && Date.now() - waitStart < 2000) {
        Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 20);
      }
      const calls = fs.existsSync(logFile)
        ? fs
            .readFileSync(logFile, "utf8")
            .trim()
            .split("\n")
            .filter(Boolean)
            .map((line) => JSON.parse(line))
        : [];
      const sshCmd = fs.existsSync(sshLogFile) ? fs.readFileSync(sshLogFile, "utf8") : "";
      const mainDirReal = fs.realpathSync(mainDir);
      return {
        result,
        calls,
        sshCmd,
        state,
        remoteTip,
        mainAfter: git(mainDir, "rev-parse", "HEAD"),
        originAfter: git(origin, "rev-parse", "main"),
        mainFastCalls: calls.filter((c) => c.cwd === mainDirReal && c.args[0] === "fast"),
        hygieneCalls: calls.filter((c) => c.cwd === mainDirReal && c.args.includes("server.git.migration-hygiene")),
        branchWorktreeExists: fs.existsSync(root),
      };
    };

    // R1: 远端前进 + 纯文档改动 → 快进 main → 单次 fast --changed <remoteTip> + migration-hygiene → push → 仅 pull 不重启服务
    const r1 = scenario({ remoteAhead: true, featureFiles: { "docs/note.md": "doc\n" } });
    check(r1.result.status === 0, `远端前进时收工链应跑通 (exit ${r1.result.status}: ${(r1.result.stderr || "").trim().slice(-400)})`);
    check(r1.mainFastCalls.length === 1, `应在 MAIN_DIR 跑一次 fast（得到 ${r1.mainFastCalls.length} 次）`);
    check(r1.hygieneCalls.length === 1, `应在 MAIN_DIR 跑一次 migration-hygiene（得到 ${r1.hygieneCalls.length} 次）`);
    check(
      r1.mainFastCalls[0]?.args.includes(r1.remoteTip),
      `fast 应以快进后的 MAIN_BEFORE (${r1.remoteTip}) 为基线（实际 ${JSON.stringify(r1.mainFastCalls[0]?.args ?? [])}）`,
    );
    check(r1.mainFastCalls[0]?.originMain === r1.remoteTip && r1.originAfter === r1.mainAfter, "门禁应在 push 之前执行，通过后推送 origin/main");
    check(!r1.sshCmd.includes("dev.sh restart"), `纯文档改动不应重启槽 1 服务（实际 ssh: ${r1.sshCmd.trim()}）`);
    check(fs.existsSync(path.join(r1.state, "finish-restart-last.log")), "重启日志应写单文件 finish-restart-last.log");
    check(!r1.branchWorktreeExists, "收工后应移除分支工作树");

    // R2: 仅改 server/ + web/portal/ → 精准重启 api 与 portal，不重启 web
    const r2 = scenario({
      featureFiles: {
        "server/src/main/java/Demo.java": "class Demo {}\n",
        "web/portal/src/App.vue": "<template/>\n",
      },
    });
    check(r2.result.status === 0, `后端+门户改动收工应跑通 (exit ${r2.result.status})`);
    check(
      r2.sshCmd.includes("dev.sh restart api") &&
        r2.sshCmd.includes("dev.sh restart portal") &&
        !r2.sshCmd.includes("dev.sh restart web"),
      `仅改 server+portal 应精准重启 api+portal 不重启 web（实际 ssh: ${r2.sshCmd.trim()}）`,
    );

    // R3: 改 web/src/ 共享代码 → 重启 web + portal，不重启 api
    const r3 = scenario({ featureFiles: { "web/src/App.vue": "<template/>\n" } });
    check(r3.result.status === 0, `前端改动收工应跑通 (exit ${r3.result.status})`);
    check(
      r3.sshCmd.includes("dev.sh restart web") &&
        r3.sshCmd.includes("dev.sh restart portal") &&
        !r3.sshCmd.includes("dev.sh restart api"),
      `改 web/src 应重启 web+portal 不重启 api（实际 ssh: ${r3.sshCmd.trim()}）`,
    );

    // R4: fast 门禁红 → main reset 回快进后的 remoteTip，不 push，保留分支工作树
    const r4 = scenario({ remoteAhead: true, fastRc: 2 });
    check(r4.result.status !== 0, `fast 红时收工链应 die（得到 exit ${r4.result.status}）`);
    check(r4.mainAfter === r4.remoteTip, `fast 红时 main 应 reset 回 MAIN_BEFORE（实际 ${r4.mainAfter}，期望 ${r4.remoteTip}）`);
    check(r4.originAfter === r4.remoteTip, "fast 红时不应推送 origin/main");
    check(r4.branchWorktreeExists, "fast 红时应保留分支工作树");

    // R5: push 被拒 → main 自动 reset 回 MAIN_BEFORE，保留分支工作树，重跑幂等
    const r5 = scenario({ failPush: true });
    check(r5.result.status !== 0, `push 被拒时收工链应 die（得到 exit ${r5.result.status}）`);
    check(r5.mainAfter === r5.remoteTip, `push 失败时 main 应 reset 回 MAIN_BEFORE（实际 ${r5.mainAfter}，期望 ${r5.remoteTip}）`);
    check(r5.branchWorktreeExists, "push 失败时应保留分支工作树");

    // R6: 静态不变量
    const syntax = run("bash", ["-n", path.join(REPO, "scripts/finish.sh")]);
    check(syntax.status === 0, `bash -n scripts/finish.sh 应通过: ${(syntax.stderr || "").trim()}`);
    check(realFinish.includes("migration-hygiene") && !realFinish.includes("--shadow"), "保留迁移卫生闸且无 shadow 分流");
    check(!/sensitive-gate|finish-review|finish-report|provision_worktree|FINISH_REEXEC/.test(realFinish), "finish.sh 不应残留已瘦身环节");
    check(
      realFinish.includes('REMOTE_SSH="${OA_FINISH_SSH:-}"') &&
        realFinish.includes('REMOTE_DIR="${OA_FINISH_DIR:-}"'),
      "finish.sh 远端目标应通过 OA_FINISH_SSH/OA_FINISH_DIR 注入",
    );
    check(
      realFinish.includes("OA_PLATFORM=linux bash scripts/dev.sh restart"),
      "finish.sh 重启远端槽 1 须带 OA_PLATFORM=linux",
    );
    check(realFinish.includes("finish-restart-last.log"), "重启日志应覆写单文件 finish-restart-last.log");
  }
} catch (error) {
  failures.push(`异常: ${error.stack || error.message}`);
} finally {
  for (const dir of tmpRoots) {
    fs.rmSync(dir, { recursive: true, force: true });
  }
}

if (failures.length > 0) {
  console.error(`临时 Git 仓行为自测失败 ${failures.length} 项:\n- ${failures.join("\n- ")}`);
  process.exit(1);
}
console.log("临时 Git 仓行为自测通过：共同祖先/中文路径/检查脚本跨提交/triggerPaths/轻量收工链");
