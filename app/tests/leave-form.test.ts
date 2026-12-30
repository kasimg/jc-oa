// 请假表单四行收敛 (2026-11-16 杂项修复刀4) — 钉 docs/任务计划-请假表单收敛-2026-11-16.md §3.1:
//   四行结构（类型/开始时间/结束时间/请假时长）、时长只读禁手填（事假 = 日期+时刻自动直差写 ext.leaveHours，
//   切片5 起；非事假走试算）、拦截态（倒置/时段倒置/事假时刻缺失或倒挂/未挂组/零时长）与提交口同源、载荷字段沿用不变。
import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const root = (p: string): string => readFileSync(resolve(import.meta.dirname, "..", p), "utf8");
const page = root("src/pages/approval-apply-form/approval-apply-form.vue");
const hoursSrc = root("src/pages/approval-apply-form/usePersonalLeaveHours.ts");
const data = root("src/data/attendance.ts");
const endpoints = root("src/data/endpoints.ts");

describe("请假四行结构", () => {
  it("四个行标签齐备且不再有「日期」块给请假型", () => {
    expect(page).toContain('label="请假类型"');
    expect(page).toContain('label="开始时间"');
    expect(page).toContain('label="结束时间"');
    expect(page).toContain("请假时长");
    expect(page).toContain("!customNoPreset && !isLeave");
  });

  it("事假手填小时输入框已删（时长行只读展示）", () => {
    expect(page).not.toContain('v-model="ext.leaveHours"');
    expect(page).not.toContain('label="请假小时数"');
    expect(page).toContain("leaveDurationText");
  });

  it("非事假时长只走试算端点（不本地算）", () => {
    expect(page).toContain("fetchLeaveEstimate");
    expect(page).toContain("ESTIMATE_DEBOUNCE_MS");
    expect(endpoints).toContain('leaveEstimate: "/api/attendance/self/leave-estimate"');
    expect(data).toContain("export async function fetchLeaveEstimate");
    expect(data).toContain("hasGroup");
  });

  it("事假分支 = 日期+时:分同行（wd-datetime-picker type=time；切片5）", () => {
    expect(page).toContain('v-model="ext.startTime" type="time" label="开始时刻"');
    expect(page).toContain('v-model="ext.endTime" type="time" label="结束时刻"');
  });
});

describe("拦截与提交同源", () => {
  it("四态拦截文案与提交口共用 leaveBlockedText", () => {
    expect(page).toContain("const leaveBlockedText = computed");
    expect(page).toContain("结束时间早于开始时间，不能提交");
    expect(page).toContain("同一天不能下午开始、上午结束，不能提交");
    expect(page).toContain("还没有加入考勤组，算不出请假时长，不能提交");
    expect(page).toContain("不能提交");
    expect(page).toContain("if (leaveBlockedText.value) throw new Error(leaveBlockedText.value)");
  });

  it("事假时长 = 两端时刻自动直差写回 ext.leaveHours（试算回填路径退役）", () => {
    expect(page).toContain("personalLeaveHours");
    expect(hoursSrc).toContain("outingDurationHours");
    expect(hoursSrc).toContain('ext.leaveHours = v === null ? "" : String(v)');
    expect(page).not.toContain("Math.round(view.hours)");
    expect(page).toContain("isPersonalLeave.value ? 0 : ext.startSlot ?? 0");
  });

  it("事假时刻缺一/倒挂拦截文案（切片5 §3.1 #14；与 web 逐字同）", () => {
    expect(page).toContain("请选择事假的开始时刻和结束时刻，不能提交");
    expect(page).toContain("事假结束时间须晚于开始时间，不能提交");
  });

  it("提交载荷字段名不变", () => {
    for (const key of ["leaveType", "startSlot", "endSlot", "startDate", "endDate"]) {
      expect(page).toContain(`${key}:`);
    }
  });
});
