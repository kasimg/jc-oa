<!-- 发起审批弹窗·出差/公出字段 (时间三段式: 开始时间 = 日期+时刻 / 结束时间 = 日期+时刻 / 外出时长只读)。
     地点从组件移除 (D2, 用户在自己自定义表单里加); 开始/结束各选日期+时刻, 网页端必填 (D1/D38 过渡期,
     手机端未改前照旧能提交 —— 必填只落网页端)。时刻 HH:mm 与加班 ext.startTime/endTime 同键同形;
     服务端算分钟落 ext.durationMinutes (可跨天跨夜完整直差), 时长栏只读试算显示 1 位小数。
     本件因 ApprovalApplyModal 已 800 行巨文件闸 (红线 G) 拆出, 同 ApprovalPatchCardFields 先例。 -->
<script setup lang="ts">
import OaDateField from '@/components/OaDateField.vue'
import { OUTING_FORM_TYPE, outingDurationHours, outingDurationText } from '@/data/approval'
import { APPROVAL_COMPONENT_FIELDS } from '@/data/approvalComponents'
import { computed, onUnmounted, watch } from 'vue'

const props = defineProps<{
  /** 父弹窗的 reactive 表单本体 (嵌套键直改, 提交/buildExt 仍由父统一拼) */
  form: {
    formType: number | null
    startDate: string
    endDate: string
    startTime: string
    endTime: string
  }
}>()
const emit = defineEmits<{ 'update:over': [boolean] }>()
const form = props.form

/** 公出/出差同形, 字段名吃服务端字段能力镜像 (改词同步服务端枚举, 不在模板散落字面量) */
const isOuting = computed(() => props.form.formType === OUTING_FORM_TYPE)
const componentFields = computed(() =>
  (isOuting.value ? APPROVAL_COMPONENT_FIELDS.outing : APPROVAL_COMPONENT_FIELDS.trip) ?? [])
function fieldName(key: string, fallback: string): string {
  return componentFields.value.find((f) => f.key === key)?.name ?? fallback
}

/** 网页端开始/结束必填 (日期+时刻任一缺 = 不能提交, T5); 服务端过渡期不拦 (D38) */
const timeMissing = computed(() => !form.startDate || !form.startTime || !form.endDate || !form.endTime)
/** 两端时刻齐才出值, 否则「—」; 倒挂/非法也「—」(后端 APR-1137 强闸) */
const durationText = computed(() => outingDurationText(outingDurationHours(
  form.startDate, form.startTime, form.endDate, form.endTime)))

watch(timeMissing, (v) => emit('update:over', v), { immediate: true })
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
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ fieldName('duration', '外出时长') }}</label>
    <p
      data-test="outing-duration"
      class="min-h-[18px] text-[13px] text-ink-2"
    >
      {{ durationText }}
    </p>
  </div>
  <p
    v-if="timeMissing"
    data-test="outing-time-missing"
    class="text-[11.5px] text-down"
  >
    请选择开始时间和结束时间（日期与时刻都必填），不能提交
  </p>
</template>
