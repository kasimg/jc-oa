// 审批详情时长展示纯函数钉测（计划档 §三 C1/C2；与 web data/approval.ts 同口径）：
// ① 公出/出差/加班详情读服务端 ext.durationMinutes 折 0.1 小时（7.5 小时班外出一小时 → 1.0 小时）；
// ② 无 durationMinutes 旧单「—」兜底，不前端现算；
// ③ 请假按小时/天分档：小时档读 durationMinutes、天档读 durationDays，旧单缺键兜 durationHours 文案；
// ④ 详情页四型走 biz 函数，不再直接把 durationHours 当服务端实际时长显示。
import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

import {
  APPROVAL_EXT_DURATION_DAYS,
  APPROVAL_EXT_DURATION_MINUTES,
  attendanceDurationText,
  durationDaysOf,
  durationMinutesOf,
  durationMinutesText,
  isServerDurationFormType,
  leaveDurationText,
} from "@/biz/approvalDuration";

const pageSrc = readFileSync(
  resolve(import.meta.dirname, "../src/pages/approval-detail/approval-detail.vue"),
  "utf8",
);

describe("C1 公出/出差/加班详情读 ext.durationMinutes（服务端实际时长）", () => {
  it("C1 同日外出 10:00–11:00、durationMinutes=60 → 1.0 小时（与网页 durationMinutesText 同口径）", () => {
    expect(APPROVAL_EXT_DURATION_MINUTES).toBe("durationMinutes");
    const ext = JSON.stringify({ place: "杭州", startTime: "10:00", endTime: "11:00", durationMinutes: 60 });
    expect(durationMinutesOf(ext)).toBe(60);
    expect(durationMinutesText(ext)).toBe("1.0 小时");
    expect(attendanceDurationText(10, ext)).toBe("1.0 小时");
    expect(attendanceDurationText(11, ext)).toBe("1.0 小时");
    expect(attendanceDurationText(12, ext)).toBe("1.0 小时");
  });

  it.each([
    [180, "3.0 小时"],
    [25, "0.4 小时"],
    [35, "0.6 小时"],
    [510, "8.5 小时"],
  ])("durationMinutes=%s → %s（0.1 小时四舍五入）", (minutes, text) => {
    expect(durationMinutesText(JSON.stringify({ durationMinutes: minutes }))).toBe(text);
  });

  it("非三型不读分钟数（详情只给三型出行/加班时长，其余「—」）", () => {
    expect(attendanceDurationText(9, '{"durationMinutes":60}')).toBe("—");
    expect(attendanceDurationText(1, '{"durationMinutes":60}')).toBe("—");
  });
});

describe("C2 无 durationMinutes 的旧单兜底（不前端现算）", () => {
  it.each([
    ["旧单只有时刻", '{"startTime":"10:00","endTime":"11:00"}'],
    ["旧单只有地点", '{"place":"杭州"}'],
    ["空 ext", ""],
    ["脏 ext", "not-json"],
    ["0/负数/字符串/非数", '{"durationMinutes":0}'],
    ["字符串数", '{"durationMinutes":"60"}'],
  ])("%s → 「—」", (_name, ext) => {
    expect(attendanceDurationText(10, ext)).toBe("—");
    expect(attendanceDurationText(11, ext)).toBe("—");
    expect(attendanceDurationText(12, ext)).toBe("—");
  });

  it("durationMinutes null / 缺 ext → 「—」", () => {
    expect(durationMinutesText(null)).toBe("—");
    expect(durationMinutesText(undefined)).toBe("—");
    expect(durationMinutesText('{"durationMinutes":-30}')).toBe("—");
  });
});

describe("请假时长分档（小时档读 durationMinutes、天档读 durationDays、旧单兜底）", () => {
  it("ext 键名单源与解析：durationDays 半数天保真，非正/非数折 null", () => {
    expect(APPROVAL_EXT_DURATION_DAYS).toBe("durationDays");
    expect(durationDaysOf('{"durationDays":1}')).toBe(1);
    expect(durationDaysOf('{"durationDays":0.5}')).toBe(0.5);
    expect(durationDaysOf('{"durationDays":0}')).toBeNull();
    expect(durationDaysOf('{"durationDays":"1"}')).toBeNull();
    expect(durationDaysOf("not-json")).toBeNull();
  });

  it("小时档：读 ext.durationMinutes 折 X.X 小时", () => {
    expect(leaveDurationText('{"durationMinutes":60}', 7.5)).toBe("1.0 小时");
    expect(leaveDurationText('{"durationMinutes":510}', 8.5)).toBe("8.5 小时");
    expect(leaveDurationText('{"durationMinutes":4080}', 68)).toBe("68.0 小时");
  });

  it("天档：有 durationDays 即读 durationDays 出 X 天（服务端按天假种同时写分钟数与天数）", () => {
    expect(leaveDurationText('{"durationMinutes":510,"durationDays":1}', 7.5)).toBe("1 天");
    expect(leaveDurationText('{"durationMinutes":255,"durationDays":0.5}', 3.75)).toBe("0.5 天");
  });

  it("旧单缺键兜既有 durationHours 文案；全缺「—」", () => {
    expect(leaveDurationText("{}", 7.5)).toBe("7.5 小时");
    expect(leaveDurationText("", null)).toBe("—");
    expect(leaveDurationText(null, null)).toBe("—");
    expect(leaveDurationText("not-json", 4)).toBe("4 小时");
  });
});

describe("详情页接入（四型时长行走 biz 函数，不再直出 durationHours）", () => {
  it("只对四型走服务端实际时长行", () => {
    expect(isServerDurationFormType(9)).toBe(true);
    expect(isServerDurationFormType(10)).toBe(true);
    expect(isServerDurationFormType(11)).toBe(true);
    expect(isServerDurationFormType(12)).toBe(true);
    expect(isServerDurationFormType(1)).toBe(false);
    expect(isServerDurationFormType(2001)).toBe(false);
  });

  it("页面引 biz 函数：「加班时长」「外出时长」「请假时长」三行消费，其余类型才保留 durationHours 列", () => {
    expect(pageSrc).toContain("attendanceDurationText(form.formType, form.ext)");
    expect(pageSrc).toContain("leaveDurationText(form.ext, form.durationHours)");
    expect(pageSrc).toContain('label="加班时长"');
    expect(pageSrc).toContain('label="外出时长"');
    expect(pageSrc).toContain('label="请假时长"');
    expect(pageSrc).toContain("form.durationHours !== null && !isServerDurationFormType(form.formType)");
  });
});
