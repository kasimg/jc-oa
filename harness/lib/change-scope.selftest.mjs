// 临时 Git 仓行为自测：统一比较起点/中文原文路径/收工报告覆盖/检查脚本跨提交比较。
// 不调用 verify/meta-check/finish，避免递归；由 meta-check 在 harness 或检查脚本/finish.sh 改动时触发。
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { resolveChangeBase, changedFiles } from "./change-base.mjs";
import { expectedFastRuleIds, validateFastReport } from "./finish-report.mjs";
import { touchesHarness } from "../verify.mjs";

const HERE = path.dirname(fileURLToPath(import.meta.url));
const REPO = path.dirname(path.dirname(HERE));
const failures = [];
const check = (cond, name) => {
  if (!cond) failures.push(name);
};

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

  // 3. 检查脚本覆盖已提交改动 + 基线错误不放行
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

  // 4. 收工报告复用：共同祖先覆盖 + 预期规则逐项成功，拒绝脏树/缺项/失败/仅网页抵后端
  {
    const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "scope-report-"));
    tmpRoots.push(tmp);
    initRepo(tmp);
    write(tmp, "web/src/a.ts", "export const a = 1;\n");
    write(tmp, "server/src/main/resources/db/migration/V1__base.sql", "-- base\n");
    write(tmp, "scripts/finish.sh", fs.readFileSync(path.join(REPO, "scripts/finish.sh"), "utf8"));
    commitAll(tmp, "base");
    git(tmp, "checkout", "-q", "-b", "feat/demo");
    write(tmp, "web/src/a.ts", "export const a = 2;\n");
    write(tmp, "server/src/main/resources/db/migration/V2__feature.sql", "-- feature\n");
    commitAll(tmp, "feature");
    const branch = "feat/demo";
    const base = resolveChangeBase("main", { cwd: tmp });
    const changed = changedFiles(base.commit, { cwd: tmp });
    const headTree = git(tmp, "rev-parse", "HEAD^{tree}");
    const baseTree = git(tmp, "rev-parse", `${base.commit}^{tree}`);
    const expected = expectedFastRuleIds(changed.files);
    check(expected.includes("server.full.integration") === false, "fast 预期规则不应包含 full 规则");
    check(expected.some((id) => id.startsWith("server.")), "后端改动应要求后端 fast 规则");
    check(expected.some((id) => id.startsWith("web.")), "网页改动应要求网页 fast 规则");
    const reportDir = fs.mkdtempSync(path.join(os.tmpdir(), "scope-report-state-"));
    tmpRoots.push(reportDir);
    const reportFile = path.join(reportDir, "fast.json");
    const baseReport = {
      schemaVersion: 1,
      mode: "fast",
      branch,
      base: "main",
      baseCommit: base.commit,
      headTree,
      baseTree,
      indexTree: headTree,
      changedFiles: changed.files,
      scopes: null,
      only: [],
      ok: true,
      results: expected.map((id) => ({ id, ok: true, code: 0 })),
    };
    const writeReport = (report) => fs.writeFileSync(reportFile, JSON.stringify(report));
    const validate = () => validateFastReport({ reportFile, branch, root: tmp, mainRef: "main" });

    writeReport(baseReport);
    check(validate().ok, `完整新鲜报告应复用: ${validate().reason}`);
    writeReport({ ...baseReport, ok: false });
    check(!validate().ok, "失败报告应拒绝");
    writeReport({ ...baseReport, results: baseReport.results.map((item, i) => (i === 0 ? { ...item, ok: false, code: 2 } : item)) });
    check(!validate().ok, "含失败结果的报告应拒绝");
    writeReport({ ...baseReport, indexTree: null });
    check(!validate().ok, "脏树报告（indexTree 空）应拒绝");
    writeReport({ ...baseReport, baseCommit: "0000000000000000000000000000000000000000" });
    check(!validate().ok, "比较起点不一致的报告应拒绝");
    writeReport({ ...baseReport, changedFiles: changed.files.filter((file) => !file.startsWith("server/")) });
    check(!validate().ok, "缺后端改动文件的报告应拒绝");
    writeReport({ ...baseReport, results: baseReport.results.filter((item) => !item.id.startsWith("server.")) });
    const webOnly = validate();
    check(!webOnly.ok && webOnly.reason.includes("server."), "仅网页通过不能抵后端，应点名缺后端规则");
    writeReport({ ...baseReport, results: baseReport.results.filter((item, i) => i !== 0) });
    check(!validate().ok, "缺规则通过项的报告应拒绝");
    writeReport(baseReport);
    write(tmp, "dirty.txt", "dirty\n");
    check(!validate().ok, "当前工作树脏时应拒绝复用报告");
    fs.rmSync(path.join(tmp, "dirty.txt"));
    check(validate().ok, "清理脏文件后完整报告可复用");
    fs.writeFileSync(reportFile, "null");
    check(!validate().ok, "JSON null 报告应规范拒绝而非抛错");

    const finishText = fs.readFileSync(path.join(tmp, "scripts/finish.sh"), "utf8");
    check(finishText.includes("harness/lib/finish-report.mjs"), "finish.sh 应调用收工报告校验器");
    check(touchesHarness(["scripts/finish.sh"]), "改 scripts/finish.sh 应触发 harness 自测");
    check(touchesHarness(["server/.agents/scripts/check-standards.sh"]), "改后端检查脚本应触发 harness 自测");
    check(touchesHarness(["web/.agents/scripts/check-web.sh"]), "改前端检查脚本应触发 harness 自测");
    check(!touchesHarness(["docs/任务计划-x.md"]), "纯文档改动不应触发 harness 自测");
  }

  // 5. triggerPaths 分流：harness 等门禁路径触发 meta/integrity，业务代码与文档跳过
  {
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

  // 6. finish 链 step 4.5 远端合并后补验：顺序/未合并跳过/补验红重置（临时 bare 远端 + 桩 verify 记录调用）
  {
    const realFinish = fs.readFileSync(path.join(REPO, "scripts/finish.sh"), "utf8");
    const realSensitiveGate = fs.readFileSync(path.join(REPO, "harness/lib/sensitive-gate.mjs"), "utf8");
    // 桩 verify：只记录「谁在哪个目录以什么参数跑了什么、当时远端 main 在哪、自己的退出码」
    const verifyStub = [
      'import fs from "node:fs";',
      'import { execFileSync } from "node:child_process";',
      "const args = process.argv.slice(2);",
      "const cwd = fs.realpathSync(process.cwd());",
      "const mainDir = fs.realpathSync(process.env.MAIN_DIR_PATH);",
      'const code = args[0] === "fast" && cwd === mainDir ? Number(process.env.FAST_BEFORE_RC || 0) : 0;',
      'let originMain = "";',
      'try { originMain = execFileSync("git", ["--git-dir", process.env.ORIGIN_BARE, "rev-parse", "main"], { encoding: "utf8" }).trim(); } catch {}',
      'fs.appendFileSync(process.env.VERIFY_LOG, JSON.stringify({ cwd, args, originMain, code }) + "\\n");',
      "process.exit(code);",
    ].join("\n");

    const scenario = ({ remoteAhead, fastRc = 0 }) => {
      const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "scope-finish-"));
      tmpRoots.push(tmp);
      const origin = path.join(tmp, "origin.git");
      git(tmp, "init", "-q", "--bare", "-b", "main", origin);
      const seed = path.join(tmp, "seed");
      fs.mkdirSync(seed);
      initRepo(seed);
      write(seed, "README.md", "base\n");
      write(seed, "server/dev-env.local", "# stub\n");
      write(seed, "scripts/finish.sh", realFinish);
      write(seed, "harness/lib/sensitive-gate.mjs", realSensitiveGate);
      write(seed, "harness/lib/finish-report.mjs", "process.exit(1);\n");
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
      write(root, "README.md", "feature\n");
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
      const mainBefore = git(mainDir, "rev-parse", "HEAD");
      const state = path.join(tmp, "state");
      const logFile = path.join(tmp, "verify.log");
      const binDir = path.join(tmp, "bin");
      fs.mkdirSync(binDir, { recursive: true });
      write(
        binDir,
        "orca",
        [
          "#!/usr/bin/env bash",
          // 桩 orca：照 step 8 真实语义移除工作树但不删分支，让 finish 链能走到尾（分支删除由脚本自己做）",
          'if [[ "$*" == *"worktree rm"* ]]; then',
          '  for a in "$@"; do',
          '    case "$a" in path:*) git -C "$PWD" worktree remove --force "${a#path:}" ;; esac',
          "  done",
          "fi",
          "exit 0",
        ].join("\n") + "\n",
      );
      fs.chmodSync(path.join(binDir, "orca"), 0o755);
      // 桩 ssh：finish step 7 后台重启槽 1，不碰真远端
      write(binDir, "ssh", "#!/usr/bin/env bash\nexit 0\n");
      fs.chmodSync(path.join(binDir, "ssh"), 0o755);
      const result = run("bash", [path.join(root, "scripts/finish.sh")], {
        cwd: root,
        env: {
          HARNESS_STATE_DIR: state,
          PATH: `${binDir}:${process.env.PATH}`,
          MAIN_DIR_PATH: mainDir,
          ORIGIN_BARE: origin,
          VERIFY_LOG: logFile,
          FAST_BEFORE_RC: String(fastRc),
        },
      });
      const calls = fs.existsSync(logFile)
        ? fs
            .readFileSync(logFile, "utf8")
            .trim()
            .split("\n")
            .filter(Boolean)
            .map((line) => JSON.parse(line))
        : [];
      const out = {
        result,
        calls,
        mainBefore,
        remoteTip,
        mainAfter: git(mainDir, "rev-parse", "HEAD"),
        originAfter: git(origin, "rev-parse", "main"),
        mainDirReal: fs.realpathSync(mainDir),
      };
      out.mainFastCalls = calls.filter((c) => c.cwd === out.mainDirReal && c.args[0] === "fast");
      return out;
    };

    // R1: 远端前进 → 4.5 合并 → step 5 push 前在 MAIN_DIR 跑 fast --changed MAIN_BEFORE
    const r1 = scenario({ remoteAhead: true });
    check(r1.result.status === 0, `远端前进时收工链应跑通 (exit ${r1.result.status}: ${(r1.result.stderr || "").trim().slice(-400)})`);
    check(r1.mainFastCalls.length === 1, `4.5 合并远端后应在 MAIN_DIR 补验 fast 一次（得到 ${r1.mainFastCalls.length} 次）`);
    const r1Call = r1.mainFastCalls[0];
    check(
      !!r1Call && r1Call.args.includes("--changed") && r1Call.args.includes(r1.mainBefore),
      `补验应以 --changed MAIN_BEFORE 对比（实际参数 ${JSON.stringify(r1Call?.args ?? [])}）`,
    );
    check(
      !!r1Call && r1Call.originMain === r1.remoteTip && r1.originAfter === r1.mainAfter && r1.originAfter !== r1.remoteTip,
      `补验应发生在 step 5 push 之前（补验时远端=${r1Call?.originMain}，远端前进前=${r1.remoteTip}，收尾后远端=${r1.originAfter}）`,
    );
    check(r1.originAfter === r1.mainAfter, "补验绿后应完成 push origin main");

    // R2: 远端未前进 → 4.5 未合并 → 不重复跑补验
    const r2 = scenario({ remoteAhead: false });
    check(r2.result.status === 0, `远端未前进时收工链应跑通 (exit ${r2.result.status}: ${(r2.result.stderr || "").trim().slice(-400)})`);
    check(r2.mainFastCalls.length === 0, `远端未前进（4.5 未合并）不应补验 fast（得到 ${r2.mainFastCalls.length} 次）`);
    check(r2.originAfter === r2.mainAfter, "未合并远端时 push 仍应完成");

    // R4: 补验红 → main reset 回 MAIN_BEFORE 并 die，不 push
    const r4 = scenario({ remoteAhead: true, fastRc: 2 });
    check(r4.result.status !== 0, `补验红时收工链应 die（得到 exit ${r4.result.status}）`);
    check(r4.mainFastCalls.length === 1, `补验红场景也应先跑过 MAIN_DIR fast 补验（得到 ${r4.mainFastCalls.length} 次）`);
    check(r4.mainAfter === r4.mainBefore, `补验红时 main 应 reset 回 MAIN_BEFORE（实际 ${r4.mainAfter}，期望 ${r4.mainBefore}）`);
    check(r4.originAfter === r4.remoteTip, `补验红时不应 push（远端 ${r4.originAfter}，期望停在 ${r4.remoteTip}）`);

    // R5: 其余链不变 — 语法、4.6 迁移卫生、无角色/配置读取、远端固定；full 分流已删
    const syntax = run("bash", ["-n", path.join(REPO, "scripts/finish.sh")]);
    check(syntax.status === 0, `bash -n scripts/finish.sh 应通过: ${(syntax.stderr || "").trim()}`);
    check(!realFinish.includes("不本地重验"), "finish.sh 4.5 文案应去掉「不本地重验」");
    check(realFinish.includes("migration-hygiene") && !realFinish.includes("--shadow"), "既有 4.6 迁移卫生保持且 full 分流已删");
    check(!/OA_ROLE|OA_OWNER|OA_GITEA|OA_REMOTE|contributor|integrator/.test(realFinish), "finish.sh 不应再读角色/配置变量");
    check(
      realFinish.includes('REMOTE_SSH="${OA_FINISH_SSH:-}"') &&
        realFinish.includes('REMOTE_DIR="${OA_FINISH_DIR:-}"'),
      "finish.sh 远端目标应通过 OA_FINISH_SSH/OA_FINISH_DIR 注入",
    );
    check(
      realFinish.includes("OA_PLATFORM=linux bash scripts/dev.sh restart api"),
      "finish.sh 重启远端槽 1 须带 OA_PLATFORM=linux（dev.sh 已不读 oa.local）",
    );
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
console.log("临时 Git 仓行为自测通过：共同祖先/中文路径/计划增删改归档/检查脚本跨提交/收工报告覆盖");
