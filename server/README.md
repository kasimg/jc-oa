# server — 嘉创科技 OA 后端

Spring Boot 3.5.5 + Java 21 + PostgreSQL 16 + MyBatis-Plus + Flyway；前端在 `../web/`。

## 开工前

改后端代码前读 `server/.agents/rules/红线总纲.md`（人工判断与读写端点/脱敏配方）；机器规则清单见 `harness/rules/server.json`。

## 本机凭据

dev 库与集成测试口令不在仓里：真值放本机 `dev-env.local`（`*.local` 已忽略），`application-dev.yml` 通过同目录软链 `dev-env.local.properties` 装载。缺变量直接报错，不做静默兜底。

## 命令

```
node ../harness/verify.mjs fast --scope server  # 快门禁 (<60s)
node ../harness/verify.mjs full --scope server  # 全门禁: fast + 真 PG 集成测试
bash ../scripts/dev.sh start api                # 起服务 dev profile 8083（槽位制+撞库检查）
bash ../scripts/finish.sh                       # 工作区分支收工链
bash db/reset-dev.sh                            # 复位业务数据（幂等重放 db/seed/*.sql）
node tests/smoke.mjs [baseUrl]                  # 部署后冒烟（先复位再冒烟；改接口须登记）
```

## 环境锚点

- **端口**：8083（`SERVER_PORT` 覆盖）。
- **开发库**：`dev-env.local` 的 `OA_DB_URL`（docker 容器 `infra-postgres`，多项目共用别越界）。
- **测试库**：每 JVM 临时库 `oa_test_<uuid8>`（只跑 Flyway、shutdown 即删，凭据 `OA_TEST_PG_*`，不碰 dev/生产库）。
- **发版**：`deploy/` 为五态机制脚本；生产正式发版走 dev 机 `~/.gatrondata-oa/release.sh` 两阶段发版（见 skill `release` 与 `docs/adr/0001-two-stage-release-notification.md`）。

## 约定

- **API 形状**：读 = `GET /api/<readKey>`（`ReadGate` 过闸，壳 `{rows, hiddenColumns}`）；写 = `POST /api/<域>/<action>`；信封恒 HTTP 200 `{code, message, data, traceId}`。
- **Flyway**：append-only，只追加新编号 migration，不改已落库内容。
- **状态词单源**：`server/src/main/resources/constants/state-texts.json`（Web/App 消费生成物，server 侧 fast 门禁逐字对账）。注释与文档一律中文。
