import { createPinia, setActivePinia } from "pinia";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { beforeEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({ apiGet: vi.fn(), apiPost: vi.fn() }));

vi.mock("@/api/http", () => ({
  apiGet: mocks.apiGet,
  apiPost: mocks.apiPost,
  apiBaseUrl: () => "http://api.test",
}));

import { rowToProject, useProjectStore } from "@/data/projects";
import { rowToCustomer } from "@/data/customers";
import {
  CUSTOMER_LOCK_FALLBACK_REASON,
  CUSTOMER_LOCK_GUIDE_TEXT,
  bizOwnersForCustomer,
  contactsForCustomer,
  customerUnlinkConsequence,
  needsCustomerUnlinkConfirm,
} from "@/biz/validators";

const formSrc = (): string => readFileSync(join(process.cwd(), "src/pages/project-form/project-form.vue"), "utf8");

beforeEach(() => {
  setActivePinia(createPinia());
  mocks.apiGet.mockReset();
  mocks.apiPost.mockReset();
});

describe("项目编辑请求体", () => {
  it("update 不携带旧扁平计价数组，避免服务端误触旧计价重写", async () => {
    const store = useProjectStore();
    store.apply(
      rowToProject({
        id: "P1",
        name: "甲项目",
        pm: "张三",
        state: "执行中",
        pricing: [{ type: "标识", unit: "块", stage: "制作", ap: "1.50" }],
      }),
    );
    mocks.apiPost.mockResolvedValue({ id: "P1", name: "新名称", pm: "张三", state: "执行中" });

    await store.update("P1", {
      name: "新名称",
      customer: "C1",
      pms: ["张三"],
      bizOwners: ["李四"],
      started: "2026-01-01",
      deadline: "",
      accuracy: "",
      insiders: 2,
      stages: ["制作"],
      tags: [],
    });

    expect(mocks.apiPost).toHaveBeenCalledTimes(1);
    const [url, body] = mocks.apiPost.mock.calls[0]! as [string, Record<string, unknown>];
    expect(url).toBe("/api/project/update");
    expect(body).toMatchObject({ id: "P1", name: "新名称", customer: "C1" });
    expect(body).not.toHaveProperty("pricing");
    expect(body).not.toHaveProperty("pricingRows");
    expect(body).not.toHaveProperty("lines");
  });

  it("rowToProject 解析换客户旧关联提示 (含不可见单据布尔与可见清单)", () => {
    const row = rowToProject({
      id: "P6",
      name: "关联项目",
      customer: "C1",
      customerChangeHasLinks: true,
      customerChangeUnlinks: [
        { kind: "contract", code: "HT-1", name: "合同甲" },
        { kind: "inquiry", code: "INQ-2", name: "标注" },
      ],
    });
    expect(row.customerChangeHasLinks).toBe(true);
    expect(row.customerChangeUnlinks).toEqual([
      { kind: "contract", code: "HT-1", name: "合同甲" },
      { kind: "inquiry", code: "INQ-2", name: "标注" },
    ]);
    const empty = rowToProject({ id: "P7", name: "无关联", customer: "C1" });
    expect(empty.customerChangeHasLinks).toBe(false);
    expect(empty.customerChangeUnlinks).toEqual([]);
  });

  it("换客户解除关联提示: 列可见单据; 无可见详情给通用提示; 客户未变或无关联不触发确认", () => {
    expect(customerUnlinkConsequence([
      { kind: "contract", code: "HT-9", name: "合同甲" },
      { kind: "inquiry", code: "INQ-3", name: "标注" },
    ])).toContain("合同 HT-9（合同甲）；询报价记录 INQ-3（标注）");
    expect(customerUnlinkConsequence([])).toContain("将解除原客户关联单据与本项目的关联");
    expect(needsCustomerUnlinkConfirm("C1", "C2", true, [])).toBe(true);
    expect(needsCustomerUnlinkConfirm("C1", "C2", false, [{ kind: "inquiry", code: "INQ-3", name: "标注" }]))
      .toBe(true);
    expect(needsCustomerUnlinkConfirm("C1", "C1", true, [])).toBe(false);
    expect(needsCustomerUnlinkConfirm("C1", "C2", false, [])).toBe(false);
  });

  it("rowToProject 解析所属客户锁定态/原因/指引, 缺客户目录时保留原客户显示字段", () => {
    const row = rowToProject({
      id: "P2",
      name: "锁定项目",
      customer: "CX-OLD",
      customerName: "原客户全称",
      customerShort: "原客户",
      customerLocked: true,
      customerLockReasons: ["已填报项目日报", "项目手填完成量曾大于零"],
      customerChangeGuide: "如需为新客户开展业务，请新建项目。",
    });
    expect(row.customer).toBe("CX-OLD");
    expect(row.customerName).toBe("原客户全称");
    expect(row.customerLocked).toBe(true);
    expect(row.customerLockReasons).toEqual(["已填报项目日报", "项目手填完成量曾大于零"]);
    expect(row.customerChangeGuide).toBe("如需为新客户开展业务，请新建项目。");
  });

  it("基础信息编辑仍不带计价键 (pricing/pricingRows/lines), 不覆盖服务端计价", async () => {
    const store = useProjectStore();
    store.apply(rowToProject({
      id: "P3",
      name: "带计价项目",
      pm: "张三",
      state: "执行中",
      customer: "C1",
      pricing: [{ type: "语音转写", unit: "条", stage: "标注", ap: "3" }],
      pricingRows: [{ customerStageId: "1", type: "语音转写", unit: "条", est: 1, people: 1, stages: [] }],
      lines: [{ stage: "标注", combos: [] }],
    }));
    mocks.apiPost.mockResolvedValue({ id: "P3", name: "改名", pm: "张三", customer: "C1", state: "执行中" });
    await store.update("P3", {
      name: "改名", customer: "C1", pms: ["张三"], bizOwners: ["李四"],
      started: "2026-01-01", deadline: "", accuracy: "", insiders: 2, stages: ["标注"], tags: [],
    });
    const [, body] = mocks.apiPost.mock.calls[0]! as [string, Record<string, unknown>];
    expect(body).not.toHaveProperty("pricing");
    expect(body).not.toHaveProperty("pricingRows");
    expect(body).not.toHaveProperty("lines");
    expect(body).toMatchObject({ id: "P3", customer: "C1", name: "改名" });
  });

  it("换客户更新: 携带新客户与交集后的商务负责人, 不重写计价, 成功后刷新项目行", async () => {
    const store = useProjectStore();
    store.apply(rowToProject({
      id: "P4", name: "换客户项目", pm: "张三", state: "执行中", customer: "C-OLD",
      pms: ["张三"], bizOwners: ["林川", "周颖"], pricing: [{ type: "语音转写", unit: "条" }],
    }));
    mocks.apiPost.mockResolvedValue({
      id: "P4", name: "换客户项目", pm: "张三", state: "执行中", customer: "C-NEW",
      customerName: "新客户全称", pms: ["张三"], bizOwners: ["周颖"],
    });
    const owners = bizOwnersForCustomer(["林川", "周颖"], ["周颖", "钱七"]);
    await store.update("P4", {
      name: "换客户项目", customer: "C-NEW", pms: ["张三"], bizOwners: owners,
      started: "2026-01-01", deadline: "", accuracy: "", insiders: 2, stages: ["标注"], tags: [],
    });
    const [, body] = mocks.apiPost.mock.calls[0]! as [string, Record<string, unknown>];
    expect(body).toMatchObject({ id: "P4", customer: "C-NEW", bizOwners: ["周颖"] });
    expect(body).not.toHaveProperty("customerContacts");
    expect(body).not.toHaveProperty("pricing");
    expect(body).not.toHaveProperty("pricingRows");
    expect(body).not.toHaveProperty("lines");
    expect(store.find("P4")?.customer).toBe("C-NEW");
    expect(store.find("P4")?.bizOwners).toEqual(["周颖"]);
  });

  it("商务负责人联动: 只保留新客户名单交集; 缺客户目录 (null) 保留原值", () => {
    expect(bizOwnersForCustomer(["林川", "周颖"], ["周颖", "钱七"])).toEqual(["周颖"]);
    expect(bizOwnersForCustomer(["林川"], ["钱七"])).toEqual([]);
    expect(bizOwnersForCustomer(["林川"], [])).toEqual([]);
    expect(bizOwnersForCustomer(["林川"], null)).toEqual(["林川"]);
  });

  it("保存被拒时 store.update 抛错且不刷新本地行 (失败反馈由页面 catch 出口提示)", async () => {
    const store = useProjectStore();
    store.apply(rowToProject({
      id: "P5", name: "被拒项目", pm: "张三", state: "执行中", customer: "C-OLD", pms: ["张三"], bizOwners: ["林川"],
    }));
    mocks.apiPost.mockRejectedValue(new Error("商务负责人只能从所属客户的商务负责人里选"));
    await expect(store.update("P5", {
      name: "被拒项目", customer: "C-NEW", pms: ["张三"], bizOwners: ["钱七"],
      started: "2026-01-01", deadline: "", accuracy: "", insiders: 0, stages: [], tags: [],
    })).rejects.toThrow("商务负责人");
    expect(store.find("P5")?.customer).toBe("C-OLD");
    expect(store.find("P5")?.bizOwners).toEqual(["林川"]);
  });
});

describe("项目编辑表单交互 (锁定提示与拒保反馈)", () => {
  it("已锁定项目展示原因与新建指引, 禁用客户选择; 客户目录缺失时补原客户显示兜底", () => {
    const src = formSrc();
    expect(src).toContain("所属客户已锁定：{{ lockReasonsText }}");
    expect(src).toContain("lockGuideText");
    expect(src).toContain("CUSTOMER_LOCK_GUIDE_TEXT");
    expect(src).toContain(':disabled="!canEdit || customerLocked"');
    expect(src).toContain("if (customerLocked.value || value === customer.value) return;");
    expect(src).toContain("customerFallbackLabel");
    expect(src).toContain("row.customerName || row.customerShort || row.customer");
    expect(src).toContain("customerLockReasons.value = [...(row.customerLockReasons ?? [])]");
  });

  it("保存被拒不显示成功也不返回: 写反馈走 submitWithToast, navigateBack 仅在成功后", () => {
    const src = formSrc();
    const saveBlock = src.slice(src.indexOf("async function save()"), src.indexOf("</script>"));
    const catchBlock = saveBlock.slice(saveBlock.indexOf("} catch {"), saveBlock.indexOf("} finally {"));
    expect(catchBlock).not.toContain("navigateBack");
    expect(catchBlock).not.toContain("已保存");
    expect(saveBlock.indexOf("await submitWithToast")).toBeLessThan(saveBlock.indexOf("uni.navigateBack()"));
    expect(saveBlock).toContain("store.update(id.value, draft)");
    expect(saveBlock).not.toContain("pricing");
  });

  it("表单换客户交互: 目录候选+缺目录原值兜底; 切客户按新名单裁剪商务负责人 (缺目录不清人)", () => {
    const src = formSrc();
    expect(src).toContain("customers.rows.map((c) => ({ label: c.short !== \"\" ? c.short : c.name, value: c.id }))");
    expect(src).toContain("customerFallbackLabel.value || customer.value");
    expect(src).toContain("if (customerLocked.value || value === customer.value) return;");
    expect(src).toContain("bizOwnersForCustomer(bizOwners.value, cur ? cur.bizOwners : null)");
    expect(src).toContain(":disabled=\"!canEdit || customerLocked\"");
    expect(src).toContain("customerContacts.value = []");
    expect(src).toContain("contactsForCustomer(cur ? cur.contacts : null, contactFallback.value)");
    expect(src).toContain('v-model="customerContacts"');
    expect(src).toContain('label="客户对接人"');
    expect(src).toContain("const row = await store.fetchOne(id.value)");
    expect(src).toContain("CUSTOMER_LOCK_FALLBACK_REASON");
    expect(src).toContain("CUSTOMER_LOCK_GUIDE_TEXT");
    expect(src).not.toContain("如需为新客户开展业务");
  });

  it("客户对接人联动: 换客户清空旧对接人, 仅从新客户目录选择; 缺目录保留原对接人", () => {
    const newCust = rowToCustomer({
      id: "C-NEW", code: "NEW", name: "新客户", short: "新客户", contacts: [{ id: "N1", name: "新对接" }],
    });
    const oldCust = rowToCustomer({
      id: "C-OLD", code: "OLD", name: "旧客户", short: "旧客户", contacts: [{ id: "O1", name: "旧对接" }],
    });
    expect(newCust.contacts).toEqual([{ id: "N1", name: "新对接" }]);
    expect(contactsForCustomer(newCust.contacts, oldCust.contacts)).toEqual([{ id: "N1", name: "新对接" }]);
    expect(contactsForCustomer([], oldCust.contacts)).toEqual([]);
    expect(contactsForCustomer(null, oldCust.contacts)).toEqual([{ id: "O1", name: "旧对接" }]);
    expect(CUSTOMER_LOCK_FALLBACK_REASON).toBe("项目已发生业务");
    expect(CUSTOMER_LOCK_GUIDE_TEXT).toContain("新建项目");
  });

  it("update 请求: 有客户目录时携带对接人 id, 缺目录时缺键保留原值", async () => {
    const store = useProjectStore();
    store.apply(rowToProject({ id: "P8", name: "对接项目", pm: "张三", state: "执行中", customer: "C1" }));
    mocks.apiPost.mockResolvedValue({ id: "P8", name: "对接项目", pm: "张三", state: "执行中", customer: "C2" });
    await store.update("P8", {
      name: "对接项目", customer: "C2", customerContacts: ["N1"],
      pms: ["张三"], bizOwners: ["李四"], started: "2026-01-01", deadline: "", accuracy: "",
      insiders: 0, stages: [], tags: [],
    });
    const [, body] = mocks.apiPost.mock.calls[0]! as [string, Record<string, unknown>];
    expect(body).toMatchObject({ customerContacts: ["N1"] });
    mocks.apiPost.mockResolvedValue({ id: "P8", name: "对接项目", pm: "张三", state: "执行中", customer: "C2" });
    await store.update("P8", {
      name: "对接项目", customer: "C2", pms: ["张三"], bizOwners: ["李四"],
      started: "2026-01-01", deadline: "", accuracy: "", insiders: 0, stages: [], tags: [],
    });
    const [, body2] = mocks.apiPost.mock.calls[1]! as [string, Record<string, unknown>];
    expect(body2).not.toHaveProperty("customerContacts");
  });

  it("换客户保存前弹确认列出将解除的关联; 取消不保存, 确认后才提交 (OaDialog)", () => {
    const src = formSrc();
    expect(src).toContain("OaDialog");
    expect(src).toContain("customerUnlinkConsequence");
    expect(src).toContain("needsCustomerUnlinkConfirm");
    expect(src).toContain("customerChangeHasLinks");
    expect(src).toContain("customerChangeUnlinks");
    expect(src).toContain("showUnlinkConfirm");
    expect(src).toContain('v-model:show="showUnlinkConfirm"');
    expect(src).toContain('@confirm="confirmUnlinkSave"');
    expect(src).toContain('confirm-text="确认更换并保存"');
    expect(src).toContain('cancel-text="取消"');
    const saveBlock = src.slice(src.indexOf("async function save()"), src.indexOf("</script>"));
    expect(saveBlock).toContain("if (!unlinkConfirmed && needsUnlinkConfirm())");
    expect(saveBlock).toContain("showUnlinkConfirm.value = true");
    expect(saveBlock.indexOf("showUnlinkConfirm.value = true")).toBeLessThan(saveBlock.indexOf("await submitWithToast"));
  });
});
