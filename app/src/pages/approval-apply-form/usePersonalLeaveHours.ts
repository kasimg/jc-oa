import { computed, shallowRef, watch, type ComputedRef, type Ref } from "vue";

import { dateText } from "@/biz/format";
import { outingDurationHours, type BuiltinExtFields } from "@/biz/approval";
import { fetchLeaveEstimate, type LeaveEstimate } from "@/data/attendance";

const ESTIMATE_DEBOUNCE_MS = 300;

/**
 * 事假时长（页面私有 composable，镜像 web ApprovalLeaveFields 小时档）：
 * 挂组取后端窗口工时精算（扣午休/休息日/班外，满班 7.5h）；未挂组/试算未回回落 raw 完整直差（锚点 D）。
 * 2026-12-07 精算刀补全：服务端 APR-1139 自算已同改窗口工时口径（全部小时制假种），
 * 整天/跨天小时假可请、午休不再多扣；raw 直差仍用于时刻倒挂校验。
 * 时刻缺一 = leaveTimeMissing，齐但不构成正时长 = leaveTimeInvalid（均禁提交）；
 * 工时小时写回 ext.leaveHours（buildExtFor 消费，非事假清空）。
 */
export function usePersonalLeaveHours(
  ext: BuiltinExtFields,
  isPersonalLeave: Ref<boolean>,
  startTs: Ref<number>,
  endTs: Ref<number>,
): {
  personalLeaveHours: ComputedRef<number | null>;
  leaveTimeMissing: ComputedRef<boolean>;
  leaveTimeInvalid: ComputedRef<boolean>;
} {
  const rawDirectHours = computed(() => outingDurationHours(
    dateText(startTs.value), ext.startTime, dateText(endTs.value) || dateText(startTs.value), ext.endTime));
  const estimate = shallowRef<LeaveEstimate | null>(null);
  let seq = 0;
  let timer: ReturnType<typeof setTimeout> | undefined;

  async function reload(s: number): Promise<void> {
    try {
      const view = await fetchLeaveEstimate(
        dateText(startTs.value), dateText(endTs.value) || dateText(startTs.value), 0, 0,
        ext.startTime, ext.endTime);
      if (s === seq) estimate.value = view;
    } catch {
      if (s === seq) estimate.value = null;
    }
  }

  watch([startTs, endTs, () => ext.startTime, () => ext.endTime, isPersonalLeave], () => {
    clearTimeout(timer);
    const s = ++seq;
    if (!isPersonalLeave.value || !ext.startTime || !ext.endTime) {
      estimate.value = null;
      return;
    }
    timer = setTimeout(() => { void reload(s); }, ESTIMATE_DEBOUNCE_MS);
  }, { immediate: true });

  const personalLeaveHours = computed(() => {
    if (!isPersonalLeave.value || rawDirectHours.value === null) return null;
    return estimate.value?.hasGroup ? estimate.value.hours : rawDirectHours.value;
  });
  const leaveTimeMissing = computed(() => isPersonalLeave.value && (!ext.startTime || !ext.endTime));
  const leaveTimeInvalid = computed(() =>
    isPersonalLeave.value && !leaveTimeMissing.value && rawDirectHours.value === null);
  // 工时小时写回 ext.leaveHours（buildExtFor 消费；非事假清空）
  watch(personalLeaveHours, (v) => {
    ext.leaveHours = v === null ? "" : String(v);
  }, { immediate: true });
  return { personalLeaveHours, leaveTimeMissing, leaveTimeInvalid };
}