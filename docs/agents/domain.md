# 领域文档

全仓共用一个词表。探索前读 [GLOSSARY.md](../../GLOSSARY.md) 和 `docs/adr/` 中相关决策。缺少 ADR 时直接继续。命名、票和测试沿用标准词，避开 Avoid 别名。

访谈写入前先进入分支工作树。术语确认时按 [词条格式](../../.agents/skills/domain-modeling/GLOSSARY-FORMAT.md) 更新。仅当决策难以撤销、缺少背景难以理解且有真实取舍时，按 [ADR 格式](../../.agents/skills/domain-modeling/ADR-FORMAT.md) 新建 `docs/adr/0001-<slug>.md`，后续递增编号。与既有决策冲突时指出对应记录和原因。

## 技能来源

[Matt Pocock 原版](https://github.com/mattpocock/skills/tree/6634aff3416b6cd9cc6ac825ab68349096ff35eb/skills)（[MIT](LICENSE-mattpocock)）。从该提交的 skills 树引入五个阶段技能及 grilling、domain-modeling、tdd、codebase-design、code-review 到 `.agents/skills/`，并保留 `.claude/skills/` 的相对软链；现已统一汉化为中文（保留核心工程术语括注与状态字面量），其中 `grilling` 对齐全局中文定制版。
