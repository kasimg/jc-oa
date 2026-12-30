---
name: full-gate
description: jc-oa 手动 full 门禁（数据安全 + 发版界限 + diff 业务流，支持 --all 全量兜底）唯一入口。触发：跑 full、手动 full、全量门禁、安全门禁、集成测试、真库集成测试、发版前想再验一遍、大改动合入后加固。注意：收工链不含 full；发正式版时 release 链自带 full，不必重复跑。
---

# full-gate — 数据安全与发版界限门禁

> **2026-12-29 全量提速并全部前移普通收工流程**：`full` 提速 ~10 倍（模板库秒克隆 + 测试态 BCrypt 4 + 单次合并 Maven + 自适应多 fork）后，三条规则已全部纳入日常收工链：`server.full.migration-ddl` 进 `fast`（每次提交/收工必跑），`server.full.safety` ∪ `server.full.diff-biz` 随 `scripts/finish.sh` Step 1.7（`harness/lib/sensitive-gate.mjs`）在改动 `server/` 时自动执行（纯前端/App/文档改动 0 秒跳过）。`verify.mjs full` 继续作为发版前跨分支组合终审（`release.sh --prepare`）与手动 `--all` 全量兜底入口。

full 层包含 3 条规则（`server.full.safety` + `server.full.diff-biz` 同跑时自动合并单次 Maven + 自适应多 fork 执行）：
1. `server.full.migration-ddl` — 扫描 `base..HEAD` 新增 `V*.sql` 的破坏性 DDL/DML 静态闸（已前移 `fast`，`full` 同步兜底；拦 `DROP TABLE/COLUMN`、`TRUNCATE`、无默认值 `NOT NULL`、无 `WHERE` 批改删，须 `-- ddl-ok: <理由>` 放行）。
2. `server.full.safety` — 真 PG 数据安全与发版边界必跑集（带 `@Tag("data-safety")` / `@Tag("release-boundary")` 的全站安全/边界测试，覆盖认证/门户隔离、权限矩阵、数据范围、脱敏、文件读闸/导出、账实原子与 DB 守卫）；加 `--all` 时跑全量非 ArchUnit 集成测试兜底。
3. `server.full.diff-biz` — 按 `base..HEAD` diff 自动域映射选测受影响的业务流测试（与 `safety` 同跑时自动合并单次 Maven 去重执行；共享底座改动不回退全量业务测试）。

原孤儿规则 `web.full.build`（`release.sh` 自身已构建 web/portal dist）与 `app.full.build`（App 编译走 `uniapp-test`）已从 `full` 移除。

## 什么时候跑

- 大改动合入 main 后想加固验收（跨多域、动了权限/迁移/数据面）。
- 日常分支开发想在收工前提前验一遍安全防线 + 本分支受影响的业务流测试。
- 发正式版默认不额外手跑（`release.sh --prepare` 自带 `verify.mjs full --changed <生产现役commit>`）。

## 在哪跑（两口径，推荐 dev 机）

### dev 机（推荐；精准 full 约 1~3 分钟，另加副本准备）

full 在 Linux dev 机连本机 docker PG，不走隧道。**一律在主仓同级的临时副本里跑，不在主仓目录里跑**（避免与槽 1 重启撞目录）。

**跑之前先看撞车**：load1 < 10、可用内存 > 6G、没有别的门禁或发版在跑。

```
ssh <dev-host> 'uptime; free -m; pgrep -af "[v]erify\.mjs|[r]elease\.sh" || echo 无门禁或发版在跑'
```

满足后整块复制执行（将 `<dev-host>` 与 `$REPO` 替换为你的 dev 机 SSH 别名与仓库路径）：

```bash
ssh <dev-host> 'bash -s' <<'EOF'
set -uo pipefail
REPO="$HOME/jc-oa"
TMP="$(dirname "$REPO")/jc-oa-full-$(date +%Y%m%d-%H%M%S)"
[ ! -e "$TMP" ] || { echo "$TMP 已存在, 稍后重试"; exit 1; }
trap 'git -C "$REPO" worktree remove --force "$TMP" 2>/dev/null || rm -rf "$TMP"; git -C "$REPO" worktree prune' EXIT
git -C "$REPO" fetch origin && git -C "$REPO" worktree add --detach "$TMP" origin/main || exit 1
cp "$REPO/server/dev-env.local" "$TMP/server/" \
  && ln -s dev-env.local "$TMP/server/dev-env.local.properties" || exit 1
[ -f "$REPO/app/.env.development.local" ] && cp "$REPO/app/.env.development.local" "$TMP/app/"
[ -e "$TMP/scripts/local/linux" ] || ln -s "$REPO/scripts/local/linux" "$TMP/scripts/local/linux"
cd "$TMP" && node harness/verify.mjs full --changed origin/main
EOF
echo "full 退出码 $?"
```

- 全量兜底（跑全部 ~420 个非 ArchUnit 测试）：把最后一行改为 `cd "$TMP" && node harness/verify.mjs full --all`。

### Mac 本机

Mac 侧若 `server/dev-env.local` 的 `OA_TEST_PG_HOST` 指隧道地址，默认会被 `check-integration.sh` 隧道闸拦下；确需经隧道跑精准 `full` 时显式加 `OA_ALLOW_TUNNEL=1`：

```bash
OA_ALLOW_TUNNEL=1 node harness/verify.mjs full --changed origin/main
```

## 结果判读

- exit 0 = 全绿；exit 1 = 有红。详情 `~/.local/state/jc-oa-dev/harness-last.json`。
- server 集成每 JVM 连的是临时库 `oa_test_<随机>`（建→Flyway 迁移→跑→drop），跑完自删；半路 killed 会漏删残留库，可手动 drop，不影响 dev 槽位库。
