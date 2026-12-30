---
name: oa-dev
description: jc-oa 本地环境启停唯一入口（api/web/portal 三进程 × 槽位制并行，撞库检查内置；槽 1 = main 人工测试专用硬闸，收工走 scripts/finish.sh 自动全链）。触发：起环境、停环境、起服务、起后端、起前端、重启服务、dev server、8083、5174、5175、槽位、slot、收工、合并、finish、起起来测试、环境起了没、把服务跑起来。
---

# oa-dev — 本地启停唯一入口

起停本地环境**一律** `bash scripts/dev.sh`，禁止手点 `npm run dev` / `pnpm dev` / `mvn spring-boot:run`（AGENTS.md 硬约束）。

槽位制（多工作区并行实测，上限 `MAX_SLOTS=4`）：每槽一套端口族（基数 + 10×(槽-1)）+ 独立库 + 独立上传目录；**不点名 = 槽 1 = 旧单实例行为零变化**。槽位库一次性预建常驻（oa-dev2/3/4 已建好灌过 seed），运行时只跑 Flyway 迁移。

| 槽 | api | web | portal | 库 |
|---|---|---|---|---|
| 1（人工测试专用） | 8083 | 5174 | 5175 | oa-dev |
| 2 | 8093 | 5184 | 5185 | oa-dev2 |
| 3 | 8103 | 5194 | 5195 | oa-dev3 |
| 4（备用） | 8113 | 5204 | 5205 | oa-dev4 |

槽 1 = **main 人工测试专用**：start/stop/restart 硬闸，仅限主工作区 + main 分支；其余工作区（含主工作区里的会话起并行环境）一律 `--slot 2|3|4`。收工走 `bash scripts/finish.sh`（自动流程，在工作区分支根直接执行，无需确认 token；**先跑 skill finish-review 自审**，链上收工审查物证闸验其记录）：门禁 → `merge --no-ff` 入 main → push → 删远端分支 → 自动重启槽 1 → 清理工作树/本地分支 —— 人工测试固定地址永远最新。

```
bash scripts/dev.sh start   api|web|portal|all [--slot 1-4]   # all = api+web
bash scripts/dev.sh stop    api|web|portal|all [--slot 1-4]
bash scripts/dev.sh status  api|web|portal|all [--slot 1-4]   # 不带 --slot 列全部槽; 退出码 1 = 存在 foreign
bash scripts/dev.sh restart api|web|portal|all [--slot 1-4]
```

红线：

1. **起之前先 `status`**：多工作区并行时看哪个槽空着再占；同槽已在跑 = 别的分支的环境，**先 `stop --slot N` 或换空槽，不许错误复用**。
2. **拦截即问人**：脚本报 `拦截`（端口被外来进程占 = foreign，或本槽 dev 库有外部连接）就是 AGENTS.md 的「确认不了就停下来问用户」。不许绕过检查、不许手杀外来进程、不许改用手工命令直起。
3. **槽位常驻、工作区会删**：pid/日志在机器级共享目录 `~/.local/state/jc-oa-dev/`（按槽命名，不入库；日志 >5MB 自动轮转 `.old`），任意工作区可 status/stop 任意槽；**删工作区前先 stop 自己起着的槽**。
4. **默认不关**：按 `web/AGENTS.md`，任务完成后 dev server **保持运行**供用户随时测试；只在用户明确要求时才 `stop`。就绪前脚本会等（api 最多 180s / 前端 30s），超时进程保留不杀——看打印出的日志尾部排查，或用户拍板后 `stop` 再起。

复位数据与冒烟不归本 skill：`bash server/db/reset-dev.sh`（跑前读 server/README.md 的登记制；槽位库传 `OA_PSQL="docker exec -i infra-postgres psql -v ON_ERROR_STOP=1 -U oa_dev -d oa-dev<N>"`）、`node server/tests/smoke.mjs`；两者动手前仍按 AGENTS.md 确认目标库无外部连接。
