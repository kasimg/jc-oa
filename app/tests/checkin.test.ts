import { describe, expect, it } from "vitest";

import {
  circlesOf,
  clampToRadius,
  distanceText,
  faceText,
  livenessText,
  livenessTone,
  offsetMeters,
  punchBlocked,
  resultTone,
  timeOf,
  wgs84ToGcj02,
  wifiMatched,
} from "@/biz/checkin";

describe("wgs84ToGcj02（系统定位 WGS84 → 打卡点台账 GCJ02）", () => {
  it("境内坐标偏移与 server CheckinGeoUtils 同值", () => {
    const p = wgs84ToGcj02(32.213621, 119.505296);
    expect(p.lat).toBeCloseTo(32.211551, 5);
    expect(p.lng).toBeCloseTo(119.510492, 5);
  });

  it("境外坐标不偏移（GCJ02 只在中国境内生效）", () => {
    expect(wgs84ToGcj02(48.8566, 2.3522)).toEqual({ lat: 48.8566, lng: 2.3522 });
  });
});

describe("punchBlocked（打卡二刀：预检拒绝才锁打卡键）", () => {
  it("预检拒绝（result=3）锁键", () => {
    expect(punchBlocked({ result: 3 })).toBe(true);
  });

  it("通过/可疑都不锁（可疑是风险不是死路，服务端仍兜底落证）", () => {
    expect(punchBlocked({ result: 1 })).toBe(false);
    expect(punchBlocked({ result: 2 })).toBe(false);
  });

  it("无预检结果（预检失败/还没预检）不锁，服务端兜底", () => {
    expect(punchBlocked(null)).toBe(false);
  });
});

describe("livenessText / livenessTone（活体三态，与 facePass 口径同源）", () => {
  it("文案三态", () => {
    expect(livenessText(true)).toBe("活体检测通过");
    expect(livenessText(false)).toBe("活体检测未通过");
    expect(livenessText(null)).toBe("活体检测未执行");
  });

  it("语义色三态（未执行=中性不挡视线）", () => {
    expect(livenessTone(true)).toBe("success");
    expect(livenessTone(false)).toBe("danger");
    expect(livenessTone(null)).toBe("neutral");
  });
});

describe("resultTone（既有口径回归）", () => {
  it("通过/可疑/拒绝 → success/warning/danger", () => {
    expect(resultTone(1)).toBe("success");
    expect(resultTone(2)).toBe("warning");
    expect(resultTone(3)).toBe("danger");
  });
});

describe("wifiMatched（V297 WiFi 打卡：原因含 WIFI_MATCHED 即命中）", () => {
  it("含 WIFI_MATCHED = 命中", () => {
    expect(wifiMatched([{ code: "WIFI_MATCHED" }])).toBe(true);
    expect(wifiMatched([{ code: "MOCK_LOCATION" }, { code: "WIFI_MATCHED" }])).toBe(true);
  });

  it("不含 / 空原因 = 未命中", () => {
    expect(wifiMatched([{ code: "FIELD_WORK" }])).toBe(false);
    expect(wifiMatched([])).toBe(false);
  });
});

describe("offsetMeters（示意盘摆点：打卡点→目标米制偏移，北向上）", () => {
  const point = { id: 1, name: "公司总部", rangeM: 200, latitude: "32.213621", longitude: "119.505296" };

  it("同点零偏移", () => {
    const o = offsetMeters({ lat: 32.213621, lng: 119.505296, accuracy: null }, point);
    expect(o.dx).toBe(0);
    expect(o.dy).toBe(0);
  });

  it("方向符号：东偏 dx 正 / 北偏 dy 正", () => {
    const east = offsetMeters({ lat: 32.213621, lng: 119.515296, accuracy: null }, point);
    expect(east.dx).toBeGreaterThan(0);
    expect(Math.abs(east.dy)).toBeLessThan(1);
    const north = offsetMeters({ lat: 32.223621, lng: 119.505296, accuracy: null }, point);
    expect(north.dy).toBeGreaterThan(0);
    expect(Math.abs(north.dx)).toBeLessThan(1);
  });

  it("量级：纬度 0.001° ≈ 110.5 米，经度按 cos(lat) 折", () => {
    const north = offsetMeters({ lat: 32.214621, lng: 119.505296, accuracy: null }, point);
    expect(north.dy).toBeCloseTo(110.54, 1);
    const east = offsetMeters({ lat: 32.213621, lng: 119.506296, accuracy: null }, point);
    expect(east.dx).toBeCloseTo(111.32 * Math.cos((32.213621 * Math.PI) / 180), 1);
  });

  it("点位坐标非法给零偏移（摆中心，不炸渲染）", () => {
    const bad = { ...point, latitude: "abc" };
    const o = offsetMeters({ lat: 32.21, lng: 119.5, accuracy: null }, bad);
    expect(o).toEqual({ dx: 0, dy: 0 });
  });
});

describe("展示助手三件（宿主与统计签共用单源）", () => {
  it("timeOf 截时分秒，不足长原样", () => {
    expect(timeOf("2026-11-24 10:11:08")).toBe("10:11:08");
    expect(timeOf("10:11")).toBe("10:11");
  });

  it("distanceText null = 距离未知", () => {
    expect(distanceText(null)).toBe("距离未知");
    expect(distanceText(26)).toBe("26 米");
  });

  it("faceText 三态（null 未执行 / 过带相似度 / 不过带相似度）", () => {
    expect(faceText(null, null)).toBe("人脸比对未执行");
    expect(faceText(0.92, true)).toBe("人脸比对通过（相似度 92%）");
    expect(faceText(0.4, false)).toBe("人脸比对未通过（相似度 40%）");
    expect(faceText(null, true)).toBe("人脸比对通过");
  });
});

describe("circlesOf（原生地图范围圈：一点一圈 radius=rangeM）", () => {
  const point = { id: 1, name: "公司总部", rangeM: 200, latitude: "32.213621", longitude: "119.505296" };

  it("坐标转 number、半径取 rangeM、六键齐", () => {
    const c = circlesOf([point]);
    expect(c).toHaveLength(1);
    expect(c[0]).toMatchObject({ latitude: 32.213621, longitude: 119.505296, radius: 200, strokeWidth: 2 });
    expect(typeof c[0]!.color).toBe("string");
    expect(typeof c[0]!.fillColor).toBe("string");
  });

  it("rangeM 非正兜底 200；非法坐标行跳过；空数组空圈", () => {
    expect(circlesOf([{ ...point, rangeM: 0 }])[0]!.radius).toBe(200);
    expect(circlesOf([{ ...point, latitude: "abc" }])).toEqual([]);
    expect(circlesOf([])).toEqual([]);
  });
});

describe("clampToRadius（范围外贴盘边保方向）", () => {
  it("圈内原样返回", () => {
    expect(clampToRadius(3, 4, 10)).toEqual({ dx: 3, dy: 4, clamped: false });
  });

  it("圈外保方向缩到半径", () => {
    const c = clampToRadius(30, 40, 10);
    expect(c.clamped).toBe(true);
    expect(c.dx).toBeCloseTo(6, 6);
    expect(c.dy).toBeCloseTo(8, 6);
    expect(Math.hypot(c.dx, c.dy)).toBeCloseTo(10, 6);
  });

  it("零偏移不夹", () => {
    expect(clampToRadius(0, 0, 10)).toEqual({ dx: 0, dy: 0, clamped: false });
  });
});
