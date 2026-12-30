import { describe, expect, it } from "vitest";

import {
  applyDailies,
  buttonState,
  dailyTone,
  minuteOf,
  monthGrid,
  timelineRows,
  tooFrequentHint,
  type PunchedCard,
  type PunchRow,
  type ShiftAnchor,
} from "@/biz/attendance";

/** 行政班 09:00-18:00（宽限 10 分钟） */
function workShift(): ShiftAnchor {
  return {
    shiftName: "行政班",
    shiftType: 1,
    restDay: false,
    stages: [{ no: 1, start: "09:00", end: "18:00" }],
    graceMinutes: 10,
    cardStart: "04:00",
    cardEnd: "03:59",
  };
}

function card(punchType: 1 | 2, time: string, result = 1): PunchedCard {
  return { punchType, result, checkinTime: `2026-10-30 ${time}` };
}

describe("buttonState（大圆钮状态机：企微式自动切段）", () => {
  it("休息班无段窗口自由态：无卡 = 上班钮，有上班卡 = 下班钮", () => {
    const rest: ShiftAnchor = { ...workShift(), stages: [], restDay: true };
    expect(buttonState(rest, "2026-10-30 08:00:00", []).label).toBe("上班打卡");
    const off = buttonState(rest, "2026-10-30 08:00:00", [card(1, "08:00:00")]);
    expect(off.label).toBe("下班打卡");
    expect(off.punchType).toBe(2);
  });

  it("自由态两卡齐 = 更新下班卡不锁（2026-11-25 打齐不锁刀）", () => {
    const rest: ShiftAnchor = { ...workShift(), stages: [], restDay: true };
    const done = buttonState(rest, "2026-10-30 18:00:00",
      [card(1, "08:00:00"), card(2, "17:00:00")]);
    expect(done.done).toBe(false);
    expect(done.punchType).toBe(2);
    expect(done.label).toBe("更新下班卡");
  });

  it("未挂组（shift=null, G5 起服务端拒打）：页面不开放圆钮", () => {
    expect(buttonState(null, "2026-10-30 08:00:00", []).done).toBe(false);
  });

  it("上班时段内未打 = 上班钮；过宽限带迟到软提示（是否真迟到服务端判）", () => {
    const early = buttonState(workShift(), "2026-10-30 08:50:00", []);
    expect(early.punchType).toBe(1);
    expect(early.hint).toBe("");
    const late = buttonState(workShift(), "2026-10-30 10:00:00", []);
    expect(late.punchType).toBe(1);
    expect(late.hint).toContain("迟到以日结判定为准");
  });

  it("打了上班未到下班点 = 照出下班钮 + confirmOff（V222 G3 区间内放行，页面先弹确认）", () => {
    const idle = buttonState(workShift(), "2026-10-30 10:00:00", [card(1, "08:58:00")]);
    expect(idle.done).toBe(false);
    expect(idle.punchType).toBe(2);
    expect(idle.confirmOff).toBe(true);
    expect(idle.hint).toContain("可提前打下班卡");
  });

  it("下午假（免卡段 4）打了上班 = 离岗下班钮，提示带假语境（V222 G3）", () => {
    const off = buttonState(workShift(), "2026-10-30 12:10:00", [card(1, "08:58:00")], 4);
    expect(off.punchType).toBe(2);
    expect(off.confirmOff).toBe(true);
    expect(off.hint).toContain("今日下午已批假，可打离岗卡");
  });

  it("上午假（免卡段 3）未打上班 = 不出迟到误导，提示返岗（V222 G3）", () => {
    const back = buttonState(workShift(), "2026-10-30 13:30:00", [], 3);
    expect(back.punchType).toBe(1);
    expect(back.hint).not.toContain("迟到");
    expect(back.confirmOff).toBe(false);
  });

  it("整天假（免卡段 2）未打上班 = 提示仅作记录，不出迟到误导（V222 G3）", () => {
    const leave = buttonState(workShift(), "2026-10-30 10:00:00", [], 2);
    expect(leave.punchType).toBe(1);
    expect(leave.hint).toContain("今日已批假，打卡仅作记录");
  });

  it("班中假（免卡段 5）四卡引导：上班 → 离岗 → 返岗打卡（上班卡）→ 下班（V281）", () => {
    const t = "2026-10-30 16:30:00";
    const mid = (cards: PunchedCard[]) => buttonState(workShift(), t, cards, 5, "15:00", "16:00");
    expect(mid([]).label).toBe("上班打卡");
    const depart = mid([card(1, "08:58:00")]);
    expect(depart.label).toBe("下班打卡");
    expect(depart.punchType).toBe(2);
    expect(depart.hint).toContain("离岗卡");
    const back = mid([card(1, "08:58:00"), card(2, "15:00:00")]);
    expect(back.label).toBe("返岗打卡");
    expect(back.punchType).toBe(1);
    const off = mid([card(1, "08:58:00"), card(2, "15:00:00"), card(1, "16:00:00")]);
    expect(off.label).toBe("下班打卡");
    expect(off.punchType).toBe(2);
    const done = mid([card(1, "08:58:00"), card(2, "15:00:00"), card(1, "16:00:00"), card(2, "18:01:00")]);
    expect(done.label).toBe("更新下班卡");
  });

  it("下班点到点未打 = 下班钮；打齐 = 更新下班卡不锁（2026-11-25 打齐不锁刀）", () => {
    const off = buttonState(workShift(), "2026-10-30 18:01:00", [card(1, "08:58:00")]);
    expect(off.label).toBe("下班打卡");
    expect(off.punchType).toBe(2);
    const done = buttonState(workShift(), "2026-10-30 18:01:00",
      [card(1, "08:58:00"), card(2, "18:01:00")]);
    expect(done.done).toBe(false);
    expect(done.punchType).toBe(2);
    expect(done.label).toBe("更新下班卡");
    expect(done.confirmOff).toBe(false);
  });

  it("可疑/被拒卡不算已打（可疑卡不镜像考勤流水）", () => {
    const suspicious = buttonState(workShift(), "2026-10-30 10:00:00", [card(1, "08:58:00", 2)]);
    expect(suspicious.punchType).toBe(1);
  });

  it("休息日照打灰条：软提示带休息说明", () => {
    const rest = buttonState(
      { ...workShift(), restDay: true },
      "2026-10-31 10:00:00",
      [],
    );
    expect(rest.punchType).toBe(1);
    expect(rest.hint).toContain("今日休息");
  });

  it("双段班：打齐一段后灰态等下段，下段到点续推", () => {
    const twoStage: ShiftAnchor = {
      ...workShift(),
      stages: [
        { no: 1, start: "09:00", end: "12:00" },
        { no: 2, start: "13:00", end: "18:00" },
      ],
    };
    const wait = buttonState(twoStage, "2026-10-30 12:30:00",
      [card(1, "08:58:00"), card(2, "12:00:00")]);
    expect(wait.done).toBe(true);
    expect(wait.label).toBe("上班已打卡");
    expect(wait.punchType).toBeNull();
    expect(wait.tone).toBe("neutral");
    expect(wait.hint).toContain("13:00 后可打第2段卡");
    const stage2 = buttonState(twoStage, "2026-10-30 13:30:00",
      [card(1, "08:58:00"), card(2, "12:00:00")]);
    expect(stage2.label).toBe("上班打卡");
    expect(stage2.punchType).toBe(1);
  });
});

describe("tooFrequentHint（打卡间隔 5 分钟软提示）", () => {
  it("距上一条不足 5 分钟 = 倒计时提示", () => {
    const hint = tooFrequentHint("2026-10-30 09:03:40", [card(1, "09:00:00")]);
    expect(hint).toBe("打卡间隔过短，1 分 20 秒后可再打卡");
  });

  it("满 5 分钟 / 无记录 = 空串", () => {
    expect(tooFrequentHint("2026-10-30 09:05:00", [card(1, "09:00:00")])).toBe("");
    expect(tooFrequentHint("2026-10-30 09:05:00", [])).toBe("");
  });

  it("间隔提示在状态机里盖过业务提示（打了也会被拒，优先讲清楚）", () => {
    const state = buttonState(workShift(), "2026-10-30 18:01:00",
      [card(1, "08:58:00"), card(2, "17:58:00")]);
    expect(state.hint).toContain("打卡间隔过短");
  });
});

describe("monthGrid / applyDailies / dailyTone（月历）", () => {
  it("2026-10 起始周四（周一起始偏移 3），31 天", () => {
    const g = monthGrid(2026, 10);
    expect(g.length).toBe(6);
    const flat = g.flat().filter((c) => c != null);
    expect(flat.length).toBe(31);
    expect(flat[0]?.workDate).toBe("2026-10-01");
    expect(flat[flat.length - 1]?.workDate).toBe("2026-10-31");
  });

  it("日结状态 → 格色：正常绿/迟到早退黄/请假蓝/其余红", () => {
    expect(dailyTone(1)).toBe("success");
    expect(dailyTone(2)).toBe("warning");
    expect(dailyTone(3)).toBe("warning");
    expect(dailyTone(6)).toBe("info");
    expect(dailyTone(5)).toBe("danger");
  });

  it("applyDailies 按 workDate 回填格", () => {
    const g = monthGrid(2026, 10);
    applyDailies(g, [{ workDate: "2026-10-02", status: 2, statusText: "迟到",
      lateMinutes: 5, earlyMinutes: 0, firstPunchAt: "", lastPunchAt: "" }]);
    const cell = g.flat().find((c) => c?.workDate === "2026-10-02");
    expect(cell?.tone).toBe("warning");
    expect(cell?.statusText).toBe("迟到");
  });
});

describe("timelineRows（当日时间线）", () => {
  const punches: PunchRow[] = [
    { punchType: 2, punchTypeText: "下班", stageNo: 1, sourceText: "App人脸打卡",
      punchedAt: "2026-10-30 18:00:00" },
    { punchType: 1, punchTypeText: "上班", stageNo: 1, sourceText: "App人脸打卡",
      punchedAt: "2026-10-30 08:58:00" },
  ];

  it("有班次锚：按段刻度对位（流水倒序入，时间线升序出）", () => {
    const rows = timelineRows(workShift(), punches);
    expect(rows.map((r) => r.time)).toEqual(["09:00", "18:00"]);
    expect(rows[0].label).toContain("已打");
    expect(rows[1].label).toContain("已打");
  });

  it("无班次锚（自由态）：流水点升序展示", () => {
    const rows = timelineRows(null, punches);
    expect(rows.map((r) => r.time)).toEqual(["08:58:00", "18:00:00"]);
    expect(rows[0].label).toContain("上班");
  });

  it("无锚多张下班卡：只留最晚一张（上班卡照列，考勤按最晚下班卡计）", () => {
    const multi: PunchRow[] = [
      { punchType: 2, punchTypeText: "下班", stageNo: 1, sourceText: "App人脸打卡",
        punchedAt: "2026-10-30 18:30:00" },
      { punchType: 2, punchTypeText: "下班", stageNo: 1, sourceText: "App人脸打卡",
        punchedAt: "2026-10-30 17:00:00" },
      { punchType: 1, punchTypeText: "上班", stageNo: 1, sourceText: "App人脸打卡",
        punchedAt: "2026-10-30 08:58:00" },
    ];
    const rows = timelineRows(null, multi);
    expect(rows.map((r) => r.time)).toEqual(["08:58:00", "18:30:00"]);
  });
});

describe("minuteOf", () => {
  it("HH:mm 前缀解析；非法折 -1", () => {
    expect(minuteOf("09:00")).toBe(540);
    expect(minuteOf("18:30")).toBe(1110);
    expect(minuteOf("")).toBe(-1);
  });
});
