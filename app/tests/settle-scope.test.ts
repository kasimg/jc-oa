// 结算申请按发起人隔离（app 切片）：新读口响应映射、列表只收 mine 行、详情双源命中。
import { readFileSync } from "node:fs";
import { join } from "node:path";

import { createPinia, setActivePinia } from "pinia";
import { beforeEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({ apiGet: vi.fn(), apiPost: vi.fn(), apiPatch: vi.fn() }));

vi.mock("@/api/http", () => ({
  apiGet: mocks.apiGet,
  apiPost: mocks.apiPost,
  apiPatch: mocks.apiPatch,
}));

import { mineAppliesOf, useSettleStore, type ApplyRow } from "@/data/settle";

/** 按 URL 分发 GET：每条用例只声明自己关心的端点，未声明的直接炸，防静默拿到空值。 */
function serve(get: Record<string, unknown>): void {
  mocks.apiGet.mockImplementation(async (url: string) => {
    if (!(url in get)) throw new Error(`未预设的 GET ${url}`);
    return get[url];
  });
}

function applyRow(id: string, over: Partial<ApplyRow> = {}): ApplyRow {
  return {
    id,
    at: "2026-12-01 09:00",
    pm: "练菲菲",
    sup: "SUP-1",
    supplierName: "甲供应商",
    proj: "甲项目",
    month: "2026-11",
    payMonth: "2026-12",
    payer: "",
    way: "",
    state: "草稿",
    ver: 1,
    note: "",
    steps: [],
    lines: [],
    ...over,
  };
}

beforeEach(() => {
  setActivePinia(createPinia());
  mocks.apiGet.mockReset();
  mocks.apiPost.mockReset();
  mocks.apiPatch.mockReset();
});

describe("fetchMyApplies：新读口响应映射", () => {
  it("rows 落库、mine 单号数组；pending/allVisible 是 web 用的，app store 不落值", async () => {
    const store = useSettleStore();
    serve({
      "/api/mySettleApplies": {
        rows: [applyRow("SA-2601-001"), applyRow("SA-2601-002")],
        mine: ["SA-2601-001"],
        pending: ["SA-2601-002"],
        allVisible: true,
      },
    });

    await store.fetchMyApplies();

    expect(mocks.apiGet).toHaveBeenCalledWith("/api/mySettleApplies");
    expect(store.myApplies.map((r) => r.id)).toEqual(["SA-2601-001", "SA-2601-002"]);
    expect(store.myMine).toEqual(["SA-2601-001"]);
    expect(store.myAppliesLoaded).toBe(true);
  });

  it("rows=null（供应商会话）保持现值；mine 脏值折空数组", async () => {
    const store = useSettleStore();
    serve({
      "/api/mySettleApplies": { rows: [applyRow("SA-2601-001")], mine: ["SA-2601-001"], pending: [], allVisible: true },
    });
    await store.fetchMyApplies();

    serve({
      "/api/mySettleApplies": { rows: null, mine: "SA-2601-001", pending: null, allVisible: undefined },
    });
    await store.fetchMyApplies(true);

    expect(store.myApplies.map((r) => r.id)).toEqual(["SA-2601-001"]);
    expect(store.myMine).toEqual([]);
  });

  it("loaded 后不带 force 早退（页面 onShow 反复露面不重复打网）", async () => {
    const store = useSettleStore();
    serve({ "/api/mySettleApplies": { rows: [], mine: [], pending: [], allVisible: false } });

    await store.fetchMyApplies();
    await store.fetchMyApplies();

    expect(mocks.apiGet).toHaveBeenCalledTimes(1);
  });
});

describe("结算数据层十进制字符串", () => {
  it("金额/单价/数量/奖惩保持十进制字符串，不经浮点强转", async () => {
    const store = useSettleStore();
    serve({
      "/api/mySettleApplies": {
        rows: [applyRow("SA-1", {
          lines: [{
            type: "内容审核", unit: "条", stage: "", qty: "1000", price: "0.0055", amount: "5.50",
            bonus: "0.005", coef: 100, listPrice: "0.0055", priceEdited: false, amountEdited: false,
            finalAmount: "5.505", note: "",
          }],
        })],
        mine: ["SA-1"],
      },
    });
    await store.fetchMyApplies();
    const line = store.myApplies[0]!.lines[0]!;
    expect(line.qty).toBe("1000");
    expect(line.price).toBe("0.0055");
    expect(line.amount).toBe("5.50");
    expect(line.bonus).toBe("0.005");
    expect(line.listPrice).toBe("0.0055");
    expect(line.finalAmount).toBe("5.505");
  });
});

describe("结算列表只收 mine 行（store state 直铺）", () => {
  it("mine 里已不可见的单号忽略，别人的行不渲染；保持 rows 原序", () => {
    const rows = [applyRow("SA-1"), applyRow("SA-2", { pm: "王文俊" }), applyRow("SA-3")];
    expect(mineAppliesOf(rows, ["SA-3", "SA-404", "SA-1"]).map((r) => r.id)).toEqual(["SA-1", "SA-3"]);
  });

  it("myApplies/myMine 直铺：只留 mine 单号命中的行", () => {
    const store = useSettleStore();
    store.myApplies = [applyRow("SA-MINE"), applyRow("SA-OTHER", { pm: "王文俊" })];
    store.myMine = ["SA-MINE"];

    expect(mineAppliesOf(store.myApplies, store.myMine).map((r) => r.id)).toEqual(["SA-MINE"]);
  });

  it("myMine 为空 = 空列表（不回落全量 rows）", () => {
    const store = useSettleStore();
    store.myApplies = [applyRow("SA-1"), applyRow("SA-2")];
    store.myMine = [];

    expect(mineAppliesOf(store.myApplies, store.myMine)).toEqual([]);
  });
});

describe("findApply 双源命中", () => {
  it("待办/推送深链：全量轨行可命中（新读口为空也不受影响）", () => {
    const store = useSettleStore();
    store.applies = [applyRow("SA-TODO")];

    expect(store.findApply("SA-TODO")?.id).toBe("SA-TODO");
  });

  it("结算列表 mine 行：全量轨没有时落应用轨", () => {
    const store = useSettleStore();
    store.myApplies = [applyRow("SA-MINE")];

    expect(store.findApply("SA-MINE")?.id).toBe("SA-MINE");
  });

  it("同一单两源都有取全量轨行（写动作 upsert 落 applies）", () => {
    const store = useSettleStore();
    store.applies = [applyRow("SA-1", { ver: 2 })];
    store.myApplies = [applyRow("SA-1", { ver: 1 })];

    expect(store.findApply("SA-1")?.ver).toBe(2);
  });

  it("详情页取数序：两源并发拉齐后应用轨行可开（全量轨 rows=null 也不拦）", async () => {
    const store = useSettleStore();
    serve({
      "/api/settleApplies": { rows: null },
      "/api/mySettleApplies": { rows: [applyRow("SA-MINE")], mine: ["SA-MINE"], pending: [] },
    });

    await Promise.all([store.fetchApplies(true), store.fetchMyApplies(true)]);

    expect(store.findApply("SA-MINE")?.id).toBe("SA-MINE");
  });

  it("两源都没有 → undefined（详情页走「单据不存在」错误态）", () => {
    const store = useSettleStore();
    expect(store.findApply("SA-404")).toBeUndefined();
  });
});

describe("接线（源钉）", () => {
  const read = (rel: string): string => readFileSync(join(process.cwd(), rel), "utf8");
  const settles = read("src/pages/settles/settles.vue");
  const detail = read("src/pages/settle-detail/settle-detail.vue");

  it("结算列表吃新读口，不再拉全量；onShow 重取；空态点名「我发起的」", () => {
    expect(settles).toContain("store.fetchMyApplies(force)");
    expect(settles).not.toContain("store.fetchApplies(");
    expect(settles).toContain("mineAppliesOf(store.myApplies, store.myMine)");
    expect(settles).toContain("void load(true);");
    expect(settles).toContain("还没有你发起的结算申请");
  });

  it("详情页两源拉齐后再 findApply（待办/推送深链行为不变）", () => {
    expect(detail).toContain("store.fetchApplies(force)");
    expect(detail).toContain("store.fetchMyApplies(force)");
    expect(detail).toContain("store.findApply(id.value)");
  });
});
