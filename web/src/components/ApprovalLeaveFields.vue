<script setup lang="ts">
// 请假类型区 (起止日期 range + 假期类型 + 时段/小时 + 时长试算 + 额度假种余额提示) — 自 ApprovalApplyModal 拆出 (小时制刀 2026-11-05):
// 刀5 表单改版 (2026-11-15): 起止日期两栏收进本组件, OaRangeField(kind=date) 一行合并
// (OaRangeField 首个使用者, 兑现组件注释「第一使用者在全局迁移刀里落」), startDate/endDate
// 双绑父表单, 落库粒度不变; 半天档/时长只读试算照旧吃这两值。
// 小时档假种 (事假现用此档): 隐藏半天档, 日期+时:分; 时长 = 两端完整直减自动算, 后端 APR-1124/1125 权威兜底。
// 切片2 (2026-11-25) 按假种分档: 小时档 (单位=小时, 或事假 —— 事假库值单位留「天」按分钟制申请) =
// 日期+时刻到分钟 (时长 X.X 小时 + min_minutes 整数倍前端闸); 其余 = 日期+上午/下午 (时长 X 天, 考勤日历精算)。
// 时长只读 (刀B 2026-11-06): 非事假字段一变调 /self/leave-estimate 考勤精算, 与发起预检同一算法; 防抖 + 请求序号防旧响应盖新;
// 试算失败只留空, 提交时以后端为准。起止倒置 / 事假时刻缺失或倒挂 / 未挂考勤组 / 折算 0 / 余额超出 emit over (父层禁提交), 后端 APR 权威兜底。
// 余额 (数据链路定律② 弹层即拉): 年假按「本年+上年」两桶、调休按申请年度账本, 与后端预检同窗口; 可用 = 剩余 − 在途。
import { computed, onBeforeUnmount, shallowRef, watch } from 'vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTimeField from '@/components/OaTimeField.vue'
import { LEAVE_FORM_TYPE, SLOT_OPTIONS, componentFieldSetting, outingDurationHours, outingDurationText } from '@/data/approval'
import {
  LEAVE_CODES,
  fetchLeaveEstimate,
  fetchSelfLeaveBalances,
  isHourLeaveType,
  leaveTypeOptions,
  leaveTypeRowOf,
  type LeaveEstimate,
  type SelfLeaveBalances,
} from '@/data/leave'
import { numOrNull, todayDate } from '@/utils/format'

const ESTIMATE_DEBOUNCE_MS = 300
const SLOT_AM = 1
const SLOT_PM = 2

// 起止双绑 (刀5: 承接 range 值直改父表单, 落库 startDate/endDate 粒度不变)
const startDate = defineModel<string>('startDate', { required: true })
const endDate = defineModel<string>('endDate', { required: true })
// 三档均可空 (后端 leaveType 可空 = 未归因, 半日档 null = 全天); ❌ 清空落 null 与哨兵 0 区分
const leaveType = defineModel<number | null>('leaveType', { required: true })
const startSlot = defineModel<number | null>('startSlot', { required: true })
const endSlot = defineModel<number | null>('endSlot', { required: true })
const leaveHours = defineModel<string>('leaveHours', { required: true })
// 事假时刻 (HH:mm; 复用加班/公出 ext.startTime/endTime 同键同形, 空串 = 未选)
const startTime = defineModel<string>('startTime', { default: '' })
const endTime = defineModel<string>('endTime', { default: '' })
const emit = defineEmits<{ 'update:over': [boolean] }>()

const isAnnualLeave = computed(() => leaveType.value === LEAVE_CODES.annual)
const isCompensatoryLeave = computed(() => leaveType.value === LEAVE_CODES.compensatory)
const options = computed(() => leaveTypeOptions())
/** 假种字典行 (单位/最小单位单源; 未加载 = null 按天档兜底) */
const leaveRule = computed(() => leaveTypeRowOf(leaveType.value))
/** 请假类型字段设置 (v5 样式单源): 名字/必填/提示读模板当前行; 缺行回退现标签与选填 */
const leaveTypeSetting = computed(() => componentFieldSetting(LEAVE_FORM_TYPE, 'leaveType'))
/** 结束时间字段设置 (v5: 现标签缺星, 字段表 requiredLocked=true —— 服务端/前端本就必填) */
const endDateSetting = computed(() => componentFieldSetting(LEAVE_FORM_TYPE, 'endDate'))
/** 按小时档假种 (判据单源 isHourLeaveType: 单位=小时, 或事假 —— 事假库值单位按 2026-11-05 拍板留「天」) */
const isHourUnit = computed(() => isHourLeaveType(leaveType.value, leaveRule.value?.unit ?? null))
/** 最小申请单位分钟 (假种设置; 0 = 不限, 仅小时档校验) */
const minMinutes = computed(() => leaveRule.value?.minMinutes ?? 0)
/** 下拉换装 OaSelect (2026-11-05 统一刀, 值域 string): 哨兵 0 照原打头 (假种「不归假种」/时段「全天起/止」),
 *  码面 number 经 onXxx 桥接; 假种走字典可搜, 时段固定三五项纯点选。
 *  v5 必填档: 0 = 未归因 = 未填 (服务端闸同判), 不出 0 槽 (与 dictPick 必填无空槽同口径); 选填维持原样 */
const leaveTypeSelectOpts = computed(() => {
  const opts = options.value.map((t) => ({ v: String(t.code), t: t.label }))
  return leaveTypeSetting.value.required ? opts : [{ v: '0', t: '不归假种' }, ...opts]
})
/** 下拉回显值 (v5 必填档: 模型 0 视同未选, 落空串走 placeholder = 设置的填写提示) */
const leaveTypePickValue = computed(() =>
  leaveTypeSetting.value.required && (leaveType.value ?? 0) === 0 ? '' : String(leaveType.value ?? ''))
const slotOpts = SLOT_OPTIONS.map((s) => ({ v: String(s.code), t: s.label }))
const startSlotOpts = [{ v: '0', t: '全天起' }, ...slotOpts]
const endSlotOpts = [{ v: '0', t: '全天止' }, ...slotOpts]
function onLeaveType(v: string): void { leaveType.value = numOrNull(v) }
function onStartSlot(v: string): void { startSlot.value = numOrNull(v) }
function onEndSlot(v: string): void { endSlot.value = numOrNull(v) }

// ──── 时长试算 ────

const rangeInverted = computed(() => !!startDate.value && !!endDate.value && endDate.value < startDate.value)
/** 同一天下午起 + 上午止 (小时档下拉隐藏, 不算; 后端 APR-1071 同口径) */
const slotInverted = computed(() => !isHourUnit.value && !!startDate.value
  && (endDate.value || startDate.value) === startDate.value
  && startSlot.value === SLOT_PM && endSlot.value === SLOT_AM)
/** 小时档时刻缺一 (缺任一 = 时长无从算起, 禁提交) */
const hourUnitTimeMissing = computed(() => isHourUnit.value && (!startTime.value || !endTime.value))
/** 小时档 raw 完整直差: 仅用于时刻倒挂校验 + 未挂组回落 (锚点 D) */
const rawDirectHours = computed(() => outingDurationHours(
  startDate.value, startTime.value, endDate.value || startDate.value, endTime.value))
/** 时刻齐但构不成正时长 (结束 <= 开始), 禁提交 */
const hourUnitTimeInvalid = computed(() =>
  isHourUnit.value && !hourUnitTimeMissing.value && rawDirectHours.value === null)
const estimate = shallowRef<LeaveEstimate | null>(null)
let estimateSeq = 0
let estimateTimer: ReturnType<typeof setTimeout> | undefined
/** 小时档时长 = 窗口工时精算 (精算刀 2026-12-07, 与服务端 APR-1139 自算同口径):
 *  挂组取后端试算 (扣午休/休息日/班外, 整天 = 班次全天工时); 未挂组/试算未回回落 raw 直差。 */
const hourUnitHours = computed(() => {
  if (!isHourUnit.value || rawDirectHours.value === null) return null
  return estimate.value?.hasGroup ? estimate.value.hours : rawDirectHours.value
})
/** 算得小时写回 leaveHours 供父层 buildLeaveExt 拼 ext.hours (天档清空; model 值形仍是字符串) */
watch(hourUnitHours, (v) => {
  leaveHours.value = v === null ? '' : String(v)
}, { immediate: true })
const hourUnitDurationText = computed(() => outingDurationText(hourUnitHours.value))
/** 小时档最小单位闸 (与后端 APR-1104 同口径: ext.hours 折分钟须为 min_minutes 整数倍) */
const hourUnitMinutes = computed(() => hourUnitHours.value === null
  ? null : Math.round(hourUnitHours.value * 60))
const granularityInvalid = computed(() => isHourUnit.value && minMinutes.value > 0
  && hourUnitMinutes.value !== null && hourUnitMinutes.value % minMinutes.value !== 0)
async function reloadEstimate(seq: number): Promise<void> {
  try {
    const view = await fetchLeaveEstimate(startDate.value, endDate.value || startDate.value,
      isHourUnit.value ? 0 : startSlot.value ?? 0, isHourUnit.value ? 0 : endSlot.value ?? 0,
      isHourUnit.value ? startTime.value : undefined, isHourUnit.value ? endTime.value : undefined)
    if (seq === estimateSeq) estimate.value = view
  } catch {
    if (seq === estimateSeq) estimate.value = null
  }
}

// 小时档不看半天档 (下拉隐藏后旧值还在, 不能带); 试算 = 窗口工时精算, 日期/时刻变即重算
watch([() => startDate.value, () => endDate.value, startSlot, endSlot, isHourUnit, startTime, endTime], () => {
  clearTimeout(estimateTimer)
  const seq = ++estimateSeq
  if (!startDate.value || rangeInverted.value || slotInverted.value) {
    estimate.value = null
    return
  }
  estimateTimer = setTimeout(() => { void reloadEstimate(seq) }, ESTIMATE_DEBOUNCE_MS)
}, { immediate: true })

const noGroup = computed(() => estimate.value?.hasGroup === false)
const zeroDuration = computed(() => {
  if (!estimate.value || noGroup.value) return false
  return isHourUnit.value
    ? estimate.value.restDays >= estimate.value.naturalDays || estimate.value.hours <= 0
    : estimate.value.minutes <= 0
})

// ──── 余额与在途 ────

const balances = shallowRef<SelfLeaveBalances | null>(null)
const loadFailed = shallowRef(false)

async function reloadBalance(): Promise<void> {
  try {
    balances.value = await fetchSelfLeaveBalances()
    loadFailed.value = false
  } catch {
    loadFailed.value = true
  }
}

// 切到额度假种才拉余额 (切假种跟手刷新; immediate 兜重提预填年假单的挂载首拉;
// 离开额度假种不清旧值 —— 提示行随假种显隐)
watch(leaveType, () => {
  if (isAnnualLeave.value || isCompensatoryLeave.value) void reloadBalance()
}, { immediate: true })

/** 余额归属年度: 请假起日所在年, 未选日期取当年 */
const balanceYear = computed(() => Number((startDate.value || todayDate()).slice(0, 4)))

/** 年假: 本年 + 上年两桶合并 (与后端预检同窗口); 无数据 null */
const annual = computed(() => {
  if (!balances.value) return null
  const left = balances.value.rows
    .filter((r) => r.leaveType === LEAVE_CODES.annual && r.statYear >= balanceYear.value - 1 && r.statYear <= balanceYear.value)
    .reduce((sum, r) => sum + r.remainingDays, 0)
  const inflight = balances.value.inflight
    .filter((r) => r.leaveType === LEAVE_CODES.annual)
    .reduce((sum, r) => sum + (r.days ?? 0), 0)
  return { left, inflight, available: Math.max(left - inflight, 0) }
})

/** 调休: 申请年度分钟账; 行缺 = 无账不提示 */
const comp = computed(() => {
  if (!balances.value) return null
  const rows = balances.value.rows.filter((r) => r.leaveType === LEAVE_CODES.compensatory && r.statYear === balanceYear.value)
  if (!rows.length) return null
  const left = rows.reduce((sum, r) => sum + (r.remainingMinutes ?? 0), 0)
  const inflight = balances.value.inflight
    .filter((r) => r.leaveType === LEAVE_CODES.compensatory)
    .reduce((sum, r) => sum + (r.minutes ?? 0), 0)
  return { left, inflight, available: Math.max(left - inflight, 0) }
})

const annualOver = computed(() =>
  isAnnualLeave.value && !!annual.value && !!estimate.value && estimate.value.days > annual.value.available)
const compOver = computed(() =>
  isCompensatoryLeave.value && !!comp.value && !!estimate.value && estimate.value.minutes > comp.value.available)

const blocked = computed(() => rangeInverted.value || hourUnitTimeMissing.value
  || hourUnitTimeInvalid.value || granularityInvalid.value || slotInverted.value || noGroup.value
  || zeroDuration.value || annualOver.value || compOver.value)
watch(blocked, (v) => emit('update:over', v), { immediate: true })
// 切走请假类型时本组件卸载: 父层禁提交态要跟着解除
onBeforeUnmount(() => {
  clearTimeout(estimateTimer)
  estimateSeq++
  emit('update:over', false)
})
</script>

<template>
  <!-- 2026-11-16 四行对齐 (镜像 app 请假收敛): 类型 / 开始时间(日期+时段) / 结束时间(日期+时段) / 请假时长 -->
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ leaveTypeSetting.name || '请假类型' }}<span
      v-if="leaveTypeSetting.required"
      class="text-down"
    >*</span></label>
    <OaSelect
      :model-value="leaveTypePickValue"
      class="w-full"
      size="md"
      :options="leaveTypeSelectOpts"
      :placeholder="leaveTypeSetting.hint || '请选择'"
      @update:model-value="onLeaveType"
    />
  </div>
  <div class="mt-3.5">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">开始时间<span class="text-down">*</span></label>
    <div class="flex gap-2">
      <OaDateField
        v-model="startDate"
        class="flex-1"
      />
      <!-- 小时档 = 日期+时:分 (时长自动直减); 天档 = 日期+上午/下午 (半天折算引擎) -->
      <OaTimeField
        v-if="isHourUnit"
        v-model="startTime"
        class="iw-s text-[13px]"
      />
      <OaSelect
        v-else
        :model-value="String(startSlot ?? '')"
        class="iw-s"
        size="md"
        :options="startSlotOpts"
        @update:model-value="onStartSlot"
      />
    </div>
  </div>
  <div class="mt-3.5">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">结束时间<span
      v-if="endDateSetting.required"
      class="text-down"
    >*</span></label>
    <div class="flex gap-2">
      <OaDateField
        v-model="endDate"
        class="flex-1"
      />
      <OaTimeField
        v-if="isHourUnit"
        v-model="endTime"
        class="iw-s text-[13px]"
      />
      <OaSelect
        v-else
        :model-value="String(endSlot ?? '')"
        class="iw-s"
        size="md"
        :options="endSlotOpts"
        @update:model-value="onEndSlot"
      />
    </div>
  </div>
  <div class="mt-3.5">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">请假时长</label>
    <!-- 小时档 = 两端日期+时刻完整直减只读展示 (子行提示收在下方); 天档由考勤精算只读展示 -->
    <p
      v-if="isHourUnit"
      class="min-h-[18px] text-[13px] text-ink-2"
      data-test="leave-hour-duration"
    >
      {{ hourUnitDurationText }}
    </p>
    <!-- 拦截原因 (小时档也吃: 休息日/未挂组同样算不出时长) -->
    <p
      v-if="rangeInverted"
      class="mt-1.5 text-[12px] font-semibold text-down"
      data-test="leave-range-inverted"
    >
      结束时间早于开始时间，不能提交
    </p>
    <p
      v-else-if="hourUnitTimeMissing"
      class="mt-1.5 text-[12px] font-semibold text-down"
      data-test="leave-time-missing"
    >
      请选择开始时刻和结束时刻，不能提交
    </p>
    <p
      v-else-if="hourUnitTimeInvalid"
      class="mt-1.5 text-[12px] font-semibold text-down"
      data-test="leave-time-inverted"
    >
      结束时间须晚于开始时间，不能提交
    </p>
    <p
      v-else-if="granularityInvalid"
      class="mt-1.5 text-[12px] font-semibold text-down"
      data-test="leave-granularity"
    >
      请假时长 {{ hourUnitMinutes }} 分钟须为最小单位 {{ minMinutes }} 分钟的整数倍，不能提交
    </p>
    <p
      v-else-if="slotInverted"
      class="mt-1.5 text-[12px] font-semibold text-down"
      data-test="leave-slot-inverted"
    >
      同一天不能下午开始、上午结束，不能提交
    </p>
    <p
      v-else-if="noGroup"
      class="mt-1.5 text-[12px] font-semibold text-down"
      data-test="leave-no-group"
    >
      还没有加入考勤组，算不出请假时长，不能提交
    </p>
    <p
      v-else-if="zeroDuration"
      class="mt-1.5 text-[12px] font-semibold text-down"
      data-test="leave-zero"
    >
      所选日期都不用上班（休息日、节假日或休息班），请假时长为 0，不能提交
    </p>
    <!-- 只读试算展示 (小时档只出上方自动直减, 不走精算天数展示; 天档出日历天数「X 天」) -->
    <template v-else-if="estimate && !isHourUnit">
      <p
        class="mt-1.5 text-[12px] text-ink-2"
        data-test="leave-estimate"
      >
        {{ estimate.days }} 天
      </p>
      <p
        v-if="estimate.restDays > 0"
        class="mt-0.5 text-[12px] text-ink-3"
        data-test="leave-rest-days"
      >
        含休息日 {{ estimate.restDays }} 天，已排除
      </p>
    </template>
  </div>
  <!-- 余额提示 (额度假种: 年假按天 / 调休按分钟; 行缺 = 无账不提示) -->
  <p
    v-if="isAnnualLeave && annual"
    class="mt-1.5 text-[12px]"
    :class="annualOver ? 'font-semibold text-down' : 'text-ink-3'"
    data-test="leave-balance"
  >
    年假余额：剩余 {{ annual.left }} 天 · 在途占 {{ annual.inflight }} 天 · 可用 {{ annual.available }} 天{{ annualOver ? '，申请天数已超出，请调整日期或时段' : '' }}
  </p>
  <p
    v-else-if="isCompensatoryLeave && comp"
    class="mt-1.5 text-[12px]"
    :class="compOver ? 'font-semibold text-down' : 'text-ink-3'"
    data-test="leave-balance"
  >
    调休余额：剩余 {{ comp.left }} 分钟 · 在途占 {{ comp.inflight }} 分钟 · 可用 {{ comp.available }} 分钟{{ compOver ? '，申请时长已超出，请调整日期或时段' : '' }}
  </p>
  <p
    v-else-if="loadFailed && (isAnnualLeave || isCompensatoryLeave)"
    class="mt-1.5 text-[12px] text-ink-3"
  >
    余额读取失败，提交时以后端校验为准
  </p>
</template>
