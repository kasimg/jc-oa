---
name: finish-review
description: 收工前自审。核对改动面与对应端红线总纲，将「收工审查」与「裁决题」写入 HEAD commit body，供 scripts/finish.sh 校验。
---

# finish-review — 收工前自审

在分支工作区运行 `bash scripts/finish.sh` 前执行：

1. 查看本分支相对 `main` 的改动面（`git diff --stat main...HEAD`）。
2. 对照命中作用域的 `红线总纲.md` 人工规则自审：无越界改动、无死代码/多余抽象、行为变动有测试或说明豁免。
3. 把结论写入 HEAD commit body（`git commit --amend`）：
   ```
   收工审查: <一句结论>
   裁决题: <0~3>
   ```
4. 随后执行 `bash scripts/finish.sh`。
