<!-- 发起审批弹窗·加班字段 (时间三段式: 开始时间 = 日期+时刻 / 结束时间 = 日期+时刻 / 加班时长只读)。
     时刻 HH:mm 与公出 ext.startTime/endTime 同键同形; 服务端既有成对合法闸 (APR-1107) 与
     单日闸 (APR-1108) 零改动 —— 网页端起止不同日提示「加班限当天」并拦提交 (同口径前置)。
     加班时长 = 同日两端时刻直差折算展示, 服务端算分钟落 ext.durationMinutes;
     批准后实发补偿时长仍按打卡口径 (AttendanceOvertimeHandler 不动)。
     本件因 ApprovalApplyModal 已顶 800 行巨文件闸 (红线 G) 拆出, 同 ApprovalTripOutingFields 先例。 -->
<script setup lang="ts">
import OaDateField from '@/components/OaDateField.vue'
import { outingDurationText, overtimeCrossDay, overtimeDurationHours } from '@/data/approval'
import { APPROVAL_COMPONENT_FIELDS } from '@/data/approvalComponents'
import { computed, onUnmounted, watch } from 'vue'

const props = defineProps<{
  /** 父弹窗的 reactive 表单本体 (嵌套键直改, 提交/ext 拼装仍由父统一) */
  form: {
    startDate: string
    endDate: string
    startTime: string
    endTime: string
  }
}>()
const emit = defineEmits<{ 'update:over': [boolean] }>()
const form = props.form

/** 只读字段名吃服务端字段能力镜像 (改词同步服务端枚举, 不在模板散落字面量) */
const overtimeFields = APPROVAL_COMPONENT_FIELDS.overtime ?? []
function fieldName(key: string, fallback: string): string {
  return overtimeFields.find((f) => f.key === key)?.name ?? fallback
}
/** 网页端开始/结束必填 (日期+时刻任一缺 = 不能提交) */
const timeMissing = computed(() => !form.startDate || !form.startTime || !form.endDate || !form.endTime)
/** 加班限当天 (后端 APR-1108 同口径, T3): 起止日期不同即拦 */
const crossDay = computed(() => overtimeCrossDay(form.startDate, form.endDate))
/** 两端时刻齐才出值, 否则「—」; 同日倒挂也「—」(后端既有 APR-1107 强闸) */
const durationText = computed(() => outingDurationText(
  overtimeDurationHours(form.startTime, form.endTime)))

watch([timeMissing, crossDay], ([missing, cross]) => emit('update:over', missing || cross),
  { immediate: true })
onUnmounted(() => emit('update:over', false))
</script>

<template>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ fieldName('startDate', '开始时间') }}<span class="text-down">*</span></label>
    <div class="flex gap-2">
      <OaDateField
        v-model="form.startDate"
        class="h-9 flex-1 text-[13px]"
      />
      <OaDateField
        v-model="form.startTime"
        kind="time"
        class="iw-s h-9 text-[13px]"
      />
    </div>
  </div>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ fieldName('endDate', '结束时间') }}<span class="text-down">*</span></label>
    <div class="flex gap-2">
      <OaDateField
        v-model="form.endDate"
        class="h-9 flex-1 text-[13px]"
      />
      <OaDateField
        v-model="form.endTime"
        kind="time"
        class="iw-s h-9 text-[13px]"
      />
    </div>
  </div>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ fieldName('duration', '加班时长') }}</label>
    <p
      data-test="overtime-duration"
      class="min-h-[18px] text-[13px] text-ink-2"
    >
      {{ durationText }}
    </p>
  </div>
  <p
    v-if="crossDay"
    data-test="overtime-cross-day"
    class="text-[11.5px] text-down"
  >
    加班限当天
  </p>
  <p
    v-else-if="timeMissing"
    data-test="overtime-time-missing"
    class="text-[11.5px] text-down"
  >
    请选择开始时间和结束时间（日期与时刻都必填），不能提交
  </p>
</template>