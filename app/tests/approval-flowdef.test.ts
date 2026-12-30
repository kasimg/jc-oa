// fetchFlowDefChains 折行断言（v4 切片 D）：flowdef rows → enabled / needsChoice / choiceUserIds
// （choiceUserIds 逐项字符串化，非数组/缺键 = null 不限；def 缺行 = 未启用）；
// 2026-12-19 切片4：增 ccUserIds 解析（自选拄送允许集；null = 不限）。
import { createPinia, setActivePinia } from "pinia";
import { beforeEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({ apiGet: vi.fn(), apiPost: vi.fn() }));

vi.mock("@/api/http", () => ({
  apiGet: mocks.apiGet,
  apiPost: mocks.apiPost,
  apiBaseUrl: () => "http://api.test",
}));

import { useApprovalStore } from "@/data/approval";

describe("fetchFlowDefChains（flowdef 读口折行）", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    mocks.apiGet.mockReset();
  });

  it("启用定义 + needsChoice + choiceUserIds/ccUserIds 数字数组 → 逐项字符串化", async () => {
    mocks.apiGet.mockResolvedValue({
      rows: {
        def: { formType: 2001, enabled: true },
        needsChoice: true,
        choiceUserIds: [2, 3],
        ccUserIds: [5, "7"],
      },
    });
    await expect(useApprovalStore().fetchFlowDefChains(2001)).resolves.toEqual({
      enabled: true,
      needsChoice: true,
      choiceUserIds: ["2", "3"],
      ccUserIds: ["5", "7"],
    });
  });

  it("choiceUserIds/ccUserIds 非数组/缺键 → null（不限）；def 缺行 = 未启用", async () => {
    mocks.apiGet.mockResolvedValue({ rows: { def: null, choiceUserIds: "x", ccUserIds: "x" } });
    await expect(useApprovalStore().fetchFlowDefChains(9)).resolves.toEqual({
      enabled: false,
      needsChoice: false,
      choiceUserIds: null,
      ccUserIds: null,
    });
  });
});