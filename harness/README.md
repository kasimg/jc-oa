# harness — 机器规则注册表与门禁编排

规则真值在 `harness/rules/{root,server,web,app}.json`，所有本地钩子与收工链统一经 `harness/verify.mjs` 调度。

## 常用命令

```bash
node harness/verify.mjs fast                  # 全仓快门禁（finish.sh 自动按改动分流）
node harness/verify.mjs fast --scope server   # 仅跑指定作用域（root|server|web|app）
node harness/verify.mjs fast --changed HEAD   # 按改动路径分流
node harness/verify.mjs full --scope server   # 真 PG 数据安全 + diff 业务流集成测试
node harness/meta-check.mjs                   # 元门禁：schema、脚本存在性、hooks 与自测
```

## 目录与分层

- `rules/*.json`：机器规则注册表（`fast` 收工快检 / `full` 发版或手动集成 / `push` 推送安全 / `hook` git 钩子；`kind` 为 `node` 或 `cmd` 直接执行命令）。
- `checks/*.mjs`：Node 检查脚本；`fixtures/<rule.id>/`：可选正反例测试样例（`expect: 0 | 2`）。
- `hooks/`：`guard-bash.py`（拦手点 dev server / 强推 / `--no-verify` / `main` 上提交合并）与 `guard-main-write.py`（拦 `main` 工作区写入），接入 `.claude/settings.json`。
- `lib/`：编排核心、改动分流、金额精度扫描与文件锁。

## 新增一条机器规则

1. 工具链命令直接在 `rules/<scope>.json` 注册 `kind: "cmd"`（可带 `cwd`）；自定义检查在 `harness/checks/` 写脚本（`kind: "node"`，退出码 `0` 通过 / `2` 违规 / `1` 异常）。
2. 按需补 `fixtures/<rule.id>/` 正反例或 `selfTest: true`。
3. 跑 `node harness/meta-check.mjs` 与 `node harness/verify.mjs fast --scope <scope>` 确认通过。
