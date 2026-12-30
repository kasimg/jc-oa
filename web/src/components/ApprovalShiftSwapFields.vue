<!-- 发起审批弹窗·调班型字段 (断链修复刀: 调班日期 + 目标班次 ——
     ext.workDate/targetShiftId 是回写消费键 (AttendanceShiftExchangeHandler), 缺一即留痕跳过不生效;
     字段名吃服务端字段能力镜像; 班次候选吃 SHIFT_OPTIONS 全量台账 (["*"] 全员可读,
     单源 attendanceconfig, 打开即拉)。发起闸 G13 只放排班制组 (APR-1130 后端原句上屏)。 -->
<script setup lang="ts">
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import { APPROVAL_COMPONENT_FIELDS } from '@/data/approvalComponents'
import { loadShiftOptions, SHIFT_OPTIONS } from '@/data/attendanceconfig'
import { computed, onMounted } from 'vue'

const props = defineProps<{
  /** 父弹窗的 reactive 表单本体 (嵌套键直改, 提交/buildExt 仍由父统一拼) */
  form: { workDate: string; targetShiftId: string }
}>()

// 本地别名 = 父 reactive 本体 (同一对象引用): 嵌套键直改即父表单直改, prop 本体不换
const form = props.form

// 打开即拉 (数据链路定律②: 班次库配置字典, 打开即拉即时见新班次; 失败静默, 旧名单留原地兜底)
onMounted(() => { void loadShiftOptions().catch(() => {}) })

/** 班次下拉: 值=id 字符串, 标签=名称（时段）—— 词面照 AttendanceScheduleCellModal 先例 */
const shiftOpts = computed(() => [
  { v: '', t: '（请选择）' },
  ...SHIFT_OPTIONS.map((s) => ({ v: s.id, t: `${s.name}（${s.span}）` })),
])

/** 字段名吃服务端字段能力镜像 (改词同步服务端枚举, 不在模板散落字面量) */
const swapFields = APPROVAL_COMPONENT_FIELDS.shiftSwap ?? []
const workDateName = swapFields.find((f) => f.key === 'workDate')?.name ?? '调班日期'
const targetShiftName = swapFields.find((f) => f.key === 'targetShiftId')?.name ?? '目标班次'
</script>

<template>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ workDateName }}<span class="text-down">*</span></label>
    <OaDateField
      v-model="form.workDate"
      class="h-9 w-full text-[13px]"
    />
  </div>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ targetShiftName }}<span class="text-down">*</span></label>
    <OaSelect
      v-model="form.targetShiftId"
      class="w-full"
      size="md"
      :options="shiftOpts"
    />
  </div>
</template>