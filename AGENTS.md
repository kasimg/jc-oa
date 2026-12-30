# AGENTS.md — jc-oa

> 「嘉创科技 OA」正式系统：`web/` 前端 + `server/` 后端 + `app/` uni-app，单仓。

## 布局

- `web/`：Vue3 + Vite 主站与供应商门户（`web/portal/`）。入口 `web/AGENTS.md`。
- `server/`：Spring Boot 3.5.5 / Java 21 / MyBatis-Plus / Cookie Session（禁 JWT）/ Flyway / PG16。入口 `server/README.md`。
- `app/`：经典 uni-app（Vue3 CLI 工程），HBuilderX 真机链走 `bash app/tools/uniapp-test.sh`（skill `uniapp-test`）。入口 `app/AGENTS.md`。
- `harness/`：机器规则注册表与门禁编排，入口 `harness/README.md`。
- `docs/`：跨端活文档区，入口 `docs/README.md`。

## Agent skills（Matt 工作流）

用户逐阶段手动启动。明确小改直接做；单会话 `/grill-with-docs` → `/implement`，跨会话 `/grill-with-docs` → `/to-spec` → `/to-tickets` → `/implement-spec`。访谈写入前先进入分支工作树。

- **Issue tracker**：本地 Markdown `.scratch/`，见 `docs/agents/issue-tracker.md`。
- **Domain docs**：全仓共用 `GLOSSARY.md` 和 `docs/adr/`，见 `docs/agents/domain.md`。

## 改代码前

默认实现自由：优先复用现有能力，参照同场景真实代码与项目约定，未覆盖处自主判断。动源码前读对应端人工规则，机器规则以 `harness/rules/*.json` 为准：

- **`server/`**：读 `server/.agents/rules/红线总纲.md`；收口 `node harness/verify.mjs fast`。
- **`web/`**：读 `web/AGENTS.md` 与 `web/.agents/rules/红线总纲.md`；收口 `node harness/verify.mjs fast`。
- **`app/`**：读 `app/AGENTS.md` 与 `app/.agents/rules/红线总纲.md`；收口 `node harness/verify.mjs fast`（full 另含 App 端编译）。

## 引擎适配

Claude Code / Qoder / Codex PreToolUse 守卫、git 钩子与漂移自检见 `harness/README.md`。

## hros 人事域

后端为 `com.jc.oa.hros` 11 子包（admin 不在种子，首启自建）；员工自助（`/my-attendance` `/my-requests` `/my-payslip` + 公开入职页 `/entry/:token`）已并入主站。权限金矩阵/ScopeMatrix/sysadmin 基线为**多域并集值**（以测试实跑为准），动权限面须按并集口径重钉。

## 运行环境（硬约束，细节见 `docs/环境与槽位.md`）

- **起停环境一律 `bash scripts/dev.sh`**（`start|stop|status|restart api|web|portal|all [--slot 1-4]`），禁止手点 `npm run dev` / `pnpm dev` / `mvn spring-boot:run`；起前先 `status`；**脚本报拦截即停下来问用户**，不许绕过。dev server 任务完成后保持运行供测试。
- **动库（migration/seed/reset-dev）不走 dev.sh**，动手前先以 `infra` 查 `pg_stat_activity` 确认目标库无其它连接，确认不了就停下来问用户。
- **分支命名**：`<type>/<名称>`（type 小写），branch-name 门禁拦。

## 分支与收工循环（硬约束）

- **main 只做入口**：人工测试固定地址（槽 1，8083/5174/5175）与合并落点，不承载任何执行改动。
- **分支先行（主/子 agent 同规）**：在 main 上接到执行任务，先建分支工作树（`orca worktree create --name <名> --branch <type>/<名> --base-branch main --json`），在工作树内动手；main 工作区不写文件、不提交。
- **收工**：先跑 skill `finish-review` 自审（结论写入 HEAD commit body），再在分支工作区跑 `bash scripts/finish.sh`（`--status` 只读实况）。检索统一用 `rg`。

## 隐私与安全纪律

凭据、口令、证书与本机覆盖一律只走环境变量或 `.gitignore` 忽略的 `*.local` / `.env.*` 文件；`server/uploads/`、`refer/`、`*.local`、`*.p12`、`*.mobileprovision`、`web/docs/shots/`、`web/docs/api-samples/` 永不入库。
