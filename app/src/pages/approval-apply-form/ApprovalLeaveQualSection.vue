<script setup lang="ts">
import { computed } from "vue";

import OaPicker from "@/components/OaPicker.vue";
import type { Option } from "@/biz/options";
import { dateText, parseDateText } from "@/biz/format";
import {
  LEAVE_CODE_MARRIAGE,
  LEAVE_CODE_BEREAVEMENT,
  LEAVE_CODE_MATERNITY,
  MATERNITY_KIND_OPTIONS,
  RELATIVE_TYPE_OPTIONS,
} from "@/biz/approval";

/**
 * 发起表单·请假资格字段区（页面私有件，镜像 web ApprovalLeaveQualFields）：按假种显隐——
 * 婚假登记日期+再婚 / 产假子类型+多胞胎 / 丧假亲属关系+去世日期。ext 键经 v-model 回写父页
 * （提交/ext 拼装仍由父页统一）；天数规则由后端自动核算，必填缺失不预检交后端 APR-1109~1122 原句。
 * 本件因页面顶 800 行闸拆出（页面私有件先例 ApprovalPatchCardSection）。
 */
const props = defineProps<{ leaveType: number | null; minTs: number; maxTs: number }>();
const marriageDate = defineModel<string>("marriageDate", { required: true });
const reMarried = defineModel<boolean>("reMarried", { required: true });
const maternityKind = defineModel<number>("maternityKind", { required: true });
const babies = defineModel<number>("babies", { required: true });
const relativeType = defineModel<number>("relativeType", { required: true });
const deathDate = defineModel<string>("deathDate", { required: true });

const isMarriage = computed(() => props.leaveType === LEAVE_CODE_MARRIAGE);
const isMaternity = computed(() => props.leaveType === LEAVE_CODE_MATERNITY);
const isBereavement = computed(() => props.leaveType === LEAVE_CODE_BEREAVEMENT);

// wd-datetime-picker type=date 吃时间戳，ext 键是 yyyy-MM-dd 字符串 → parseDateText/dateText 互转
const marriageTs = computed<number>({
  get: () => parseDateText(marriageDate.value) ?? Date.now(),
  set: (v) => { marriageDate.value = dateText(v); },
});
const deathTs = computed<number>({
  get: () => parseDateText(deathDate.value) ?? Date.now(),
  set: (v) => { deathDate.value = dateText(v); },
});

const maternityKindOpts = computed<Option[]>(() => [
  { label: "请选择", value: "0" },
  ...MATERNITY_KIND_OPTIONS.map((k) => ({ label: k.label, value: String(k.code) })),
]);
const relativeTypeOpts = computed<Option[]>(() => [
  { label: "请选择", value: "0" },
  ...RELATIVE_TYPE_OPTIONS.map((r) => ({ label: r.label, value: String(r.code) })),
]);
// wd-input 吃字符串，babies 是 number → 桥接（空/非法折 0）
const babiesText = computed<string>({
  get: () => (babies.value ? String(babies.value) : ""),
  set: (v) => { babies.value = Number(v) || 0; },
});
</script>

<template>
  <view v-if="isMarriage" class="aaf__qual">
    <wd-datetime-picker v-model="marriageTs" type="date" label="结婚登记日期" required :min-date="minTs" :max-date="maxTs" />
    <view class="aaf__qual-switch">
      <text class="aaf__qual-label">再婚（按 3 天核算）</text>
      <wd-switch v-model="reMarried" />
    </view>
  </view>
  <view v-if="isMaternity" class="aaf__qual">
    <OaPicker
      :model-value="String(maternityKind)"
      label="产假子类型"
      required
      :columns="maternityKindOpts"
      @update:model-value="(v: string | string[]) => (maternityKind = Number(Array.isArray(v) ? v[0] : v) || 0)"
    />
    <wd-input v-model="babiesText" type="digit" label="多胞胎数" placeholder="活产婴儿数，单胎填 0 或留空" />
  </view>
  <view v-if="isBereavement" class="aaf__qual">
    <OaPicker
      :model-value="String(relativeType)"
      label="亲属关系"
      required
      :columns="relativeTypeOpts"
      @update:model-value="(v: string | string[]) => (relativeType = Number(Array.isArray(v) ? v[0] : v) || 0)"
    />
    <wd-datetime-picker v-model="deathTs" type="date" label="去世日期" required :min-date="minTs" :max-date="maxTs" />
  </view>
</template>

<style scoped>
.aaf__qual {
  padding-top: 8rpx;
}

.aaf__qual-switch {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 26rpx 0;
}

.aaf__qual-label {
  font-size: 28rpx;
  color: var(--oa-color-text);
}
</style>