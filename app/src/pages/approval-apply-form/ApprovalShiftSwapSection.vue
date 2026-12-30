<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, shallowRef } from "vue";

import OaPicker from "@/components/OaPicker.vue";
import type { Option } from "@/biz/options";
import { fetchShiftOptions, type ShiftOption } from "@/data/attendance";

/**
 * 发起表单·调班字段区（页面私有件，镜像 web ApprovalShiftSwapFields）：调班日期 + 目标班次。
 * ext 键经 v-model 回写父页（提交/ext 拼装仍由父页统一）；班次候选打开即拉
 * （读键 attendanceShiftOptions ["*"] 全员可读，与 web loadShiftOptions 同源）。
 * 本件因页面顶 800 行闸拆出（页面私有件先例 ApprovalPatchCardSection）。
 */
defineProps<{ minTs: number; maxTs: number }>();
const workTs = defineModel<number>({ required: true });
const targetShiftId = defineModel<string>("targetShiftId", { required: true });

/** 班次候选台账（失败静默留旧名单兜底，web 同形） */
const shifts = shallowRef<ShiftOption[]>([]);
let shiftSeq = 0;

/** 班次下拉：值 = id 字符串，标签 = 名称（时段）—— 词面镜像 web ApprovalShiftSwapFields */
const shiftColumns = computed<Option[]>(() =>
  shifts.value.map((s) => ({ label: `${s.name}（${s.span}）`, value: s.id })));

async function loadShifts(): Promise<void> {
  const my = ++shiftSeq;
  try {
    const rows = await fetchShiftOptions();
    if (my === shiftSeq) shifts.value = rows;
  } catch {
    // 失败静默：旧名单留原地兜底（必填缺失提交仍由后端 APR-1150 闸兜）
  }
}

onMounted(() => {
  void loadShifts();
});

// 卸载（切型）使在途班次回包失效（ApprovalPatchCardSection 同形）
onBeforeUnmount(() => {
  shiftSeq += 1;
});
</script>

<template>
  <view>
    <wd-datetime-picker v-model="workTs" type="date" label="调班日期" required :min-date="minTs" :max-date="maxTs" />
    <OaPicker
      :model-value="targetShiftId"
      label="目标班次"
      required
      placeholder="请选择目标班次"
      :columns="shiftColumns"
      @update:model-value="(v: string | string[]) => (targetShiftId = Array.isArray(v) ? v[0] ?? '' : v)"
    />
  </view>
</template>