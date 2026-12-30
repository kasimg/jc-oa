import { afterEach, describe, expect, it, vi } from "vitest";

import { locate } from "@/data/checkin";

interface LocationOpts {
  type: string;
  success: (res: { latitude: number; longitude: number; accuracy?: number }) => void;
  fail: (err: { errMsg: string }) => void;
}

function stubGetLocation(fn: (opts: LocationOpts) => void): void {
  vi.stubGlobal("uni", { getLocation: fn });
}

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe("locate 定位与自动回退", () => {
  it("amap 模式优先调用高德 gcj02 并返回 gcj02", async () => {
    const types: string[] = [];
    stubGetLocation((opts) => {
      types.push(opts.type);
      opts.success({ latitude: 32.2, longitude: 119.5, accuracy: 12 });
    });
    const fix = await locate("amap");
    expect(types).toEqual(["gcj02"]);
    expect(fix.coordType).toBe("gcj02");
    expect(fix.lat).toBe(32.2);
  });

  it("system 模式只调用手机定位 wgs84", async () => {
    const types: string[] = [];
    stubGetLocation((opts) => {
      types.push(opts.type);
      opts.success({ latitude: 32.1, longitude: 119.4, accuracy: 10 });
    });
    const fix = await locate("system");
    expect(types).toEqual(["wgs84"]);
    expect(fix.coordType).toBe("wgs84");
  });

  it("高德失败自动回退手机定位并返回 wgs84", async () => {
    const types: string[] = [];
    stubGetLocation((opts) => {
      types.push(opts.type);
      if (opts.type === "gcj02") opts.fail({ errMsg: "高德不可用" });
      else opts.success({ latitude: 32, longitude: 119, accuracy: 8 });
    });
    const fix = await locate("amap");
    expect(types).toEqual(["gcj02", "wgs84"]);
    expect(fix.coordType).toBe("wgs84");
  });

  it("两者都失败抛出合并原因", async () => {
    stubGetLocation((opts) => {
      opts.fail({ errMsg: opts.type === "gcj02" ? "高德不可用" : "系统不可用" });
    });
    await expect(locate("amap")).rejects.toThrow(
      "高德和手机定位均失败（高德：高德不可用；手机：系统不可用）",
    );
  });

  it("高德 8 秒超时后自动回退手机定位", async () => {
    vi.useFakeTimers();
    const types: string[] = [];
    stubGetLocation((opts) => {
      types.push(opts.type);
      if (opts.type === "wgs84") opts.success({ latitude: 1, longitude: 2, accuracy: 5 });
    });
    const pending = locate("amap");
    await vi.advanceTimersByTimeAsync(8000);
    const fix = await pending;
    expect(types).toEqual(["gcj02", "wgs84"]);
    expect(fix.coordType).toBe("wgs84");
  });
})