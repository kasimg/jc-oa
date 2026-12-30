import { readFileSync } from "node:fs";
import { join } from "node:path";

import { describe, expect, it } from "vitest";

// 通用组件契约钉码（红线 B2 精神：包装层的关键行为不许回潮）。
// 挂载测试基建未立（TODO 总板在案），先以源码文本断言钉住——与 arch-guard 同风格。
const read = (name: string) => readFileSync(join(process.cwd(), "src", "components", name), "utf8");

describe("通用组件契约", () => {
  it("OaDialog：按钮顺序内建死「取消左、确认右」；遮罩不关闭", () => {
    const src = read("OaDialog.vue");
    const cancel = src.indexOf('variant="plain"');
    const confirm = src.indexOf(':variant="props.danger');
    expect(cancel, "取消钮应存在且先于确认钮出现").toBeGreaterThan(-1);
    expect(confirm, "确认钮应后于取消钮出现").toBeGreaterThan(cancel);
    expect(src).toContain(':close-on-click-modal="false"');
  });

  it("OaSheet：遮罩不关闭 + 中间滚动区 + 底部按钮区固定", () => {
    const src = read("OaSheet.vue");
    expect(src).toContain(':close-on-click-modal="false"');
    expect(src).toContain("overflow-y: auto");
    expect(src).toContain('<slot name="footer" />');
  });

  it("OaPicker：统一开 filterable；columns 形状钉死 {label,value}（红线 B1 收口）", () => {
    const src = read("OaPicker.vue");
    expect(src).toContain("filterable");
    expect(src).toContain("columns: Option[]");
  });

  it("BizButton：只许五种语义变体两档尺寸；danger 系落 error 型、plain 系开描边、on-hero 反白", () => {
    const src = read("BizButton.vue");
    for (const v of ["primary", "plain", "danger", "danger-plain", "on-hero"]) {
      expect(src).toContain(`"${v}"`);
    }
    expect(src, "尺寸只许两档（钦定头注口径），放宽须同步头注与本断言").toContain('size?: "small" | "medium";');
    expect(src).toContain("variant.startsWith('danger') ? 'error'");
    expect(src).toContain("variant === 'plain' || variant === 'danger-plain'");
    expect(src).toContain('background: "var(--oa-color-surface)"');
  });

  it("ApprovalPair：成对规格内建死——驳回左(danger-plain)、通过右(primary)、同尺寸 small（红线 B7 审批成对规格）", () => {
    const src = read("ApprovalPair.vue");
    const reject = src.indexOf('variant="danger-plain"');
    const pass = src.indexOf('<BizButton size="small" class="apair__btn"');
    expect(reject, "驳回钮应存在").toBeGreaterThan(-1);
    expect(pass, "通过钮应存在").toBeGreaterThan(reject);
    expect(src).toContain('passText: "通过"');
    expect(src).toContain('rejectText: "驳回"');
  });

  it("BizFab：main 直出 + more 折叠「…」两段结构；「…」展开必须带遮罩收起；竖排（…贴屏角、弹出组脱离文档流）；表单页禁用告示在头注（红线 B7）", () => {
    const src = read("BizFab.vue");
    expect(src).toContain('emit("act"');
    expect(src).toContain("moreOpen");
    expect(src).toContain('name="more"');
    expect(src).toContain("fab__mask");
    expect(src).toContain("表单页禁用本组件");
    expect(src).toContain("column-reverse");
    expect(src).toContain("fab__more-group");
    expect(src).toContain("position: absolute");
    expect(src).not.toContain("row-reverse");
  });

  it("StatusPill：反白款近实白底 + deep 深字 + 语义点色——同色系 tint 底与 hero 渐变撞色已废（2026-10-28 grilling 拍板）", () => {
    const src = read("StatusPill.vue");
    expect(src).toContain("pill--reverse pill--");
    expect(src).toContain("rgba(255, 255, 255, 0.92)");
    for (const token of [
      "--oa-color-primary-deep",
      "--oa-color-success-deep",
      "--oa-color-warning-deep",
      "--oa-color-danger-deep",
      "--oa-color-info-deep",
    ]) {
      expect(src).toContain(token);
    }
    expect(src).not.toContain("tint-hero");
  });

  it("ListScreen：骨架收口搜索/筛选/空态/分页脚注四件；脚注文案与 finished 态内建（红线 B5）", () => {
    const src = read("ListScreen.vue");
    expect(src).toContain("SearchBar");
    expect(src).toContain("FilterChips");
    expect(src).toContain("EmptyState");
    expect(src).toContain("上拉加载更多");
    expect(src).toContain('state="finished"');
  });
});
