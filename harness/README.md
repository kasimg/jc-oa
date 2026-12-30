# harness — 机器规则注册表与门禁编排

规则真值在 `harness/rules/{root,server,web,app}.json`，所有本地钩子与收工链统一经 `harness/verify.mjs` 调度。

## 常用命令

```bash
node harness/verify.mjs fast                  # 全仓快门禁（pre-commit 自动按改动分流）
node harness/verify.mjs fast --scope server   # 仅跑指定作用域（root|server|web|app）
node harness/verify.mjs fast --changed HEAD   # 按改动路径分流
node harness/verify.mjs full --scope server   # 含真 PG 集成测试 / app 编译 / web 构建
node harness/meta-check.mjs                   # 元门禁：schema、fixture、钩子与预算自检
```

## 目录与分层

- `rules/*.json`：36 条机器规则注册表（`fast` 每次提交 / `full` 发版或大改前 / `push` 推送前 / `hook` 由 git 钩子或 `finish.sh` 单点调）。
- `checks/*.mjs`：Node 检查脚本；`fixtures/<rule.id>/`：正反例测试样例（`expect: 0 | 2`）。
- `hooks/`：`guard-bash.py`（拦手点 dev server / 强推 / `--no-verify` / `main` 上提交合并）与 `guard-main-write.py`（拦 `main` 工作区写入），接入 `.claude/settings.json`、`.qoder/settings.json`、`.codex/hooks.json`。
- `lib/`：编排核心、改动分流与文件锁；`baselines/`：只减不增存量基线。

## 新增一条机器规则

1. 在 `harness/checks/` 写脚本（退出码 `0` 通过 / `2` 违规 / `1` 环境异常），或在 `rules/<scope>.json` 指向脚本。
2. 补 `fixtures/<rule.id>/` 正反例或 `--self-test`，设 `budgetMs`。
3. 跑 `node harness/meta-check.mjs` 与 `node harness/verify.mjs fast --scope <scope>` 确认通过。
