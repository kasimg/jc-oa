<script setup lang="ts">
import { computed, onBeforeUnmount, shallowRef, watch } from "vue";

import { dateText } from "@/biz/format";
import {
  PUNCH_TYPE_OPTIONS,
  nearestPunchTypeOf,
} from "@/biz/approval";
import { fetchSelfShift } from "@/data/attendance";

/**
 * 发起表单·补卡字段区（页面私有件，镜像 web ApprovalPatchCardFields）：日期/时间手填 + 卡类型/
 * 班段只读自动带出。ext 键经 v-model 回写父页（提交/ext 拼装仍由父页统一）；noShift 回传禁提交。
 * 本件因页面顶 800 行闸拆出（页面私有件先例 ApprovalCtrlFields）。
 */
defineProps<{ minTs: number; maxTs: number }>();
const workTs = defineModel<number>({ required: true });
const noShift = defineModel<boolean>("noShift", { required: true });
const punchedAt = defineModel<string>("punchedAt", { required: true });
const stageNo = defineModel<number | null>("stageNo", { required: true });

/** 当日班次上下班时刻（'' = 未拉到/无班次/读取失败） */
const patchShiftStart = shallowRef("");
const patchShiftEnd = shallowRef("");
/** 班次拉取态: '' = 未拉/拉取中, 'ok' = 有班次, 'none' = 确认无班次, 'fail' = 读取失败 (后端复核) */
const patchShiftState = shallowRef("");
/** 上一默认时刻（区分「带出值」与「手改值」：还停在带出值时才跟随班段换新） */
const patchLastDefault = shallowRef("");
let patchShiftSeq = 0;

/** 卡类型只读预显示（复刻服务端就近比较；班次/时刻缺一 = 空） */
const patchPunchType = computed(() =>
  nearestPunchTypeOf(punchedAt.value, patchShiftStart.value, patchShiftEnd.value));
/** 卡类型词面（AttendancePunchTypeEnum: 1 上班 / 2 下班） */
const patchPunchTypeText = computed(() =>
  PUNCH_TYPE_OPTIONS.find((p) => p.code === patchPunchType.value)?.label ?? "");
/** 班段只读词面 = 当日班次（恒单段；无班次/读取失败 = 空） */
const patchStageText = computed(() =>
  patchShiftStart.value && patchShiftEnd.value
    ? `${patchShiftStart.value}~${patchShiftEnd.value}`
    : "");
/** 无班次 = 事实提示 + 禁提交（读取失败不拦，后端 APR-1128 兜底） */
watch(patchShiftState, (s) => {
  noShift.value = s === "none";
}, { immediate: true });

async function loadPatchShift(): Promise<void> {
  const my = ++patchShiftSeq;
  patchShiftStart.value = "";
  patchShiftEnd.value = "";
  patchShiftState.value = "";
  try {
    const shift = await fetchSelfShift(dateText(workTs.value));
    if (my !== patchShiftSeq) return;
    const hasShift = shift.start !== "" && shift.end !== "";
    patchShiftStart.value = hasShift ? shift.start : "";
    patchShiftEnd.value = hasShift ? shift.end : "";
    patchShiftState.value = hasShift ? "ok" : "none";
    // 班次恒单段（stageNo 不参与后端校验，空值折 1）；无班次清 0 由 noShift 禁提交
    stageNo.value = hasShift ? 1 : 0;
    // 默认时刻 = 班段上班时刻；手改过（≠上一默认）保留（web applyDefaultTime 同式）
    if (hasShift && (!punchedAt.value || punchedAt.value === patchLastDefault.value)) {
      punchedAt.value = shift.start;
      patchLastDefault.value = shift.start;
    }
  } catch {
    if (my !== patchShiftSeq) return;
    patchShiftState.value = "fail";
  }
}

watch([() => dateText(workTs.value)], () => {
  void loadPatchShift();
}, { immediate: true });

// 卸载（切型）使在途班次回包失效（父页同 tick 复位 ext，晚到写回不得污染新型）
onBeforeUnmount(() => {
  patchShiftSeq += 1;
});
</script>

<template>
  <view>
    <wd-datetime-picker v-model="workTs" type="date" label="补卡日期" required :min-date="minTs" :max-date="maxTs" />
    <wd-datetime-picker v-model="punchedAt" type="time" label="补卡时间" required />
    <view class="aaf__static">
      <text class="aaf__static-label">卡类型</text>
      <text class="aaf__static-val">{{ patchPunchTypeText }}</text>
    </view>
    <view class="aaf__static">
      <text class="aaf__static-label">班段</text>
      <text class="aaf__static-val">{{ patchStageText }}</text>
    </view>
    <text v-if="noShift" class="aaf__flow">
      所选日期没有考勤班次（休息日或未加入考勤组），无法补卡
    </text>
    <text v-else-if="patchShiftState === 'fail'" class="aaf__flow">
      当日班次读取失败，提交将由后端复核
    </text>
  </view>
</template>

<style scoped>
.aaf__static {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 26rpx 0;
}

.aaf__static-label {
  font-size: 28rpx;
  color: var(--oa-color-text);
}

.aaf__static-val {
  font-size: 26rpx;
  color: var(--oa-color-text-secondary);
}

.aaf__flow {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
  padding: 12rpx 0;
}
</style>
