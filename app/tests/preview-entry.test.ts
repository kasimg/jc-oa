// 附件预览全量对齐 · App 暂存列表（app-preview-entry）：覆盖任务书案例 B1-B5。
// App vitest 跑 node 环境不做组件挂载，接线/分层按源码文本钉（同 arch-guard / report-candidates 先例），
// 空 path 提示走 previewFile 运行时实调。
import { readFileSync } from "node:fs";
import { join } from "node:path";

import { beforeEach, describe, expect, it, vi } from "vitest";

const src = (rel: string): string => readFileSync(join(process.cwd(), "src", rel), "utf8");

const workReport = src("pages/work-report-form/work-report-form.vue");
const picker = src("components/ApprovalAttachPicker.vue");
const applyForm = src("pages/approval-apply-form/approval-apply-form.vue");
const ctrlFields = src("pages/approval-apply-form/ApprovalCtrlFields.vue");
const detail = src("pages/approval-detail/approval-detail.vue");

describe("B1 工作汇报暂存附件：点按预览走 previewFile，移除照旧", () => {
  it("import previewFile 且附件行「预览」点按调 previewFile(a.path)", () => {
    expect(workReport).toMatch(/import\s*\{[^}]*\bpreviewFile\b[^}]*\}\s*from\s*["']@\/data\/files["']/);
    expect(workReport).toMatch(/@click="previewFile\(a\.path\)"\s*>\s*预览\s*</);
    expect(workReport).toContain("removeAttach(a.path)");
  });
});

describe("B2 审批发起整单与行内附件：picker emit preview 由页面调 previewFile，行内直接 previewFile", () => {
  it("ApprovalAttachPicker 附件行「预览」emit('preview', a.path)", () => {
    expect(picker).toMatch(/preview:\s*\[path:\s*string\]/);
    expect(picker).toMatch(/@click="emit\('preview',\s*a\.path\)"\s*>\s*预览\s*</);
  });

  it("approval-apply-form 接 @preview=\"previewFile\" 并 import previewFile", () => {
    expect(applyForm).toMatch(/import\s*\{[^}]*\bpreviewFile\b[^}]*\}\s*from\s*["']@\/data\/files["']/);
    expect(applyForm).toMatch(/<ApprovalAttachPicker[\s\S]*?@preview="previewFile"[\s\S]*?\/>/);
  });

  it("ApprovalCtrlFields 行内附件行「预览」点按调 previewFile(a.path)", () => {
    expect(ctrlFields).toMatch(/import\s*\{[^}]*\bpreviewFile\b[^}]*\}\s*from\s*["']@\/data\/files["']/);
    expect(ctrlFields).toMatch(/@click="previewFile\(a\.path\)"\s*>\s*预览\s*</);
    expect(ctrlFields).toMatch(/removeLineAttach\(/);
  });
});

describe("B3 审批详情明细行内附件：逐件可点走 openAttach/previewFile，无附件仍显 —", () => {
  it("attach 列逐件渲染可点名称并调 openAttach(a.path)", () => {
    expect(detail).toContain("CUSTOM_CONTROL_ATTACH");
    expect(detail).toMatch(/ctrlTypeId\(c\.t\)\s*===\s*CUSTOM_CONTROL_ATTACH/);
    expect(detail).toMatch(/rowAttaches\(row,\s*c\.t\)/);
    expect(detail).toMatch(/@click="openAttach\(a\.path\)"\s*>\s*\{\{\s*a\.name\s*\}\}/);
    expect(detail).toMatch(/function openAttach\(path: string\): void \{\s*previewFile\(path\);/);
  });

  it("无附件仍显「—」", () => {
    expect(detail).toMatch(/rowAttaches\(row,\s*c\.t\)\.length > 0[\s\S]*?<text v-else>—<\/text>/);
  });
});

describe("B4 空 path 附件：previewFile 收空串走既有无实体提示不抛异常", () => {
  const showToast = vi.fn();
  const downloadFile = vi.fn();
  beforeEach(() => {
    showToast.mockReset();
    downloadFile.mockReset();
    vi.stubGlobal("uni", { showToast, downloadFile });
  });

  it.each(["", "   "])("previewFile(%j) 提示无实体且不发请求", async (path: string) => {
    const { previewFile } = await import("@/data/files");
    expect(() => previewFile(path)).not.toThrow();
    expect(showToast).toHaveBeenCalledWith({ title: "该附件无实体文件（演示代点档）", icon: "none" });
    expect(downloadFile).not.toHaveBeenCalled();
  });
});

describe("B5 分层守卫：ApprovalAttachPicker 不 import data 域模块，只 emit preview", () => {
  it("picker 无 data 域 import、无 previewFile/uni 直调", () => {
    const dataImports = [...picker.matchAll(/from\s+["']@\/data\/([\w.-]+)["']/g)].map((m) => m[1]!);
    expect(dataImports.filter((m) => m !== "feedback" && m !== "dict")).toEqual([]);
    expect(picker).not.toContain("previewFile");
    expect(picker).not.toMatch(/\buni\./);
  });
});
