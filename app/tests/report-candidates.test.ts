// 汇报对象统一 (切片2): 手机候选改走 /api/approval/candidates 并与 web personSource
// 同过滤口径 —— 绑定在册员工 (workStatus 1~3) 且账号启用才进候选; 无档案/离职/停用出局;
// today 上下文 receiverCfgStale 缺键按 false; 页面消费 stale 提示重新选择。
import { readFileSync } from "node:fs";
import { join } from "node:path";

import { beforeEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({ apiGet: vi.fn(), apiPost: vi.fn() }));

vi.mock("@/api/http", () => ({
  apiGet: mocks.apiGet,
  apiPost: mocks.apiPost,
}));

import { fetchReportCandidates, fetchReportToday } from "@/data/report";

beforeEach(() => {
  mocks.apiGet.mockReset();
  mocks.apiPost.mockReset();
});

const row = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  id: 7,
  displayName: "在册员工",
  enabled: true,
  employeeId: 11,
  empName: "在册员工",
  workStatus: 2,
  ...over,
});

describe("fetchReportCandidates: 与 web 同过滤", () => {
  it("在册绑定且账号启用入候选; 无档案 / 离职档案 / 停用账号出局", async () => {
    mocks.apiGet.mockResolvedValueOnce({
      rows: [
        row({ id: 1, displayName: "试用在册", workStatus: 1, enabled: true }),
        row({ id: 2, displayName: "待离职在册", workStatus: 3 }),
        row({ id: 3, displayName: "无档案", employeeId: null, empName: null, workStatus: 2 }),
        row({ id: 4, displayName: "离职档案", workStatus: 4 }),
        row({ id: 5, displayName: "停用账号", enabled: false }),
      ],
    });
    const list = await fetchReportCandidates();
    expect(mocks.apiGet).toHaveBeenCalledWith("/api/approval/candidates");
    expect(list).toEqual([
      { id: "1", name: "试用在册" },
      { id: "2", name: "待离职在册" },
    ]);
  });
});

describe("fetchReportToday: receiverCfgStale 解析", () => {
  it("stale=true 随 context 带回; 缺键兜底 false", async () => {
    mocks.apiGet.mockResolvedValueOnce({
      rows: [],
      context: {
        periodText: "2026-12-19",
        receiverCfg: [{ id: 2, name: "甲" }],
        receiverCfgStale: true,
      },
    });
    const stale = await fetchReportToday();
    expect(stale.receiverCfgStale).toBe(true);
    expect(stale.receiverCfg).toEqual([{ id: "2", name: "甲" }]);

    mocks.apiGet.mockResolvedValueOnce({ rows: [], context: { receiverCfg: [] } });
    const fresh = await fetchReportToday();
    expect(fresh.receiverCfgStale).toBe(false);
  });

  it("表单页消费 stale 提示重新选择", () => {
    const page = readFileSync(
      join(process.cwd(), "src/pages/work-report-form/work-report-form.vue"),
      "utf8",
    );
    expect(page).toContain("receiverCfgStale");
    expect(page).toContain("请重新选择");
  });
});
