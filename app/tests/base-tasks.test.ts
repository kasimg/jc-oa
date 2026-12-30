// 基地任务 app 数据层契约：apiGet/apiPost 已拆信封返回 data 本体，不得再按 Envelope 取 code。
import { beforeEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({ apiGet: vi.fn(), apiPost: vi.fn() }));

vi.mock("@/api/http", () => ({
  apiGet: mocks.apiGet,
  apiPost: mocks.apiPost,
  apiBaseUrl: () => "http://api.test",
}));

import {
  MY_BASE_TASKS,
  fetchBaseTaskDailies,
  fetchBaseTaskDetail,
  loadMyBaseTasks,
  submitBaseDaily,
} from "@/data/baseTasks";

describe("baseTasks 数据层", () => {
  beforeEach(() => {
    mocks.apiGet.mockReset();
    mocks.apiPost.mockReset();
    MY_BASE_TASKS.splice(0, MY_BASE_TASKS.length);
  });

  it("loadMyBaseTasks 直接消费 apiGet 返回的 data.rows", async () => {
    mocks.apiGet.mockResolvedValue({
      rows: [{ id: 40, title: "任务A", status: 1, statusText: "进行中" }],
    });
    await loadMyBaseTasks();
    expect(MY_BASE_TASKS.map((x) => [x.id, x.title, x.status])).toEqual([["40", "任务A", 1]]);
  });

  it("detail / dailies 读 data.rows，submit 直接 apiPost 不判信封", async () => {
    mocks.apiGet.mockResolvedValueOnce({
      rows: [{ task: { id: 40, title: "任务A", status: 1 }, settles: [] }],
    });
    await expect(fetchBaseTaskDetail("40")).resolves.toMatchObject({
      task: { id: "40", title: "任务A" },
      settles: [],
    });
    mocks.apiGet.mockResolvedValueOnce({
      rows: [{ id: 1, empId: 598, empName: "张演示", reportDate: "2026-12-29", qty: "12" }],
    });
    await expect(fetchBaseTaskDailies("40", "2026-12")).resolves.toEqual([
      { id: "1", empId: "598", empName: "张演示", reportDate: "2026-12-29", qty: "12" },
    ]);
    mocks.apiPost.mockResolvedValue(undefined);
    await submitBaseDaily("40", "2026-12-29", 12);
    expect(mocks.apiPost).toHaveBeenCalledWith("/api/base/task/daily", {
      taskId: 40,
      reportDate: "2026-12-29",
      qty: 12,
    });
  });
});
