---
name: grill-with-docs
description: 不留情面地访谈拷问，把方案或设计磨清楚，并边问边写文档（术语表 GLOSSARY.md 和架构决策记录 ADR）。
disable-model-invocation: true
---

同时调用 `grilling` 与 `domain-modeling` 两个技能，边访谈拷问边沉淀领域文档：

- 访谈节奏、提问纪律与事实检索严格遵循 `grilling` 技能。
- 术语收敛与 ADR 记录严格遵循 `domain-modeling` 技能（以及仓内 `docs/agents/domain.md` 约定：术语随定随写 `GLOSSARY.md`，满足三条硬条件的架构决策写入 `docs/adr/NNNN-<slug>.md`）。
- 全程使用中文交流与撰写文档；访谈写入前确认已在分支工作树内，不直接改动 `main`。
