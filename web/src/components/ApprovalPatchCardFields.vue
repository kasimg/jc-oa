<!-- 发起审批弹窗·补卡型字段 (补卡日期/补卡时间手填 ——
     班次选择已删: 班次模型恒单段 (AttendanceStageUtils.windows 只产 1 个窗口), 且 stageNo 不参与任何
     后端校验 (derivePunchType 只用 workDate+punchedAt+当日班段), 空值折 STAGE_MIN=1 落列;
     卡类型只读自动带出 = 前端按手选时刻与当日班段上下班时刻就近预显示, 服务端推导/覆写零改动;
     班段只读展示当日班次 (恒单段; 无排班/读取失败显示空);
     补卡用量 (时间三段式与补卡刀③): 「本月已补 N/M 次」吃服务端读面 (审批中+已通过同计, 口径与
     APR-1123 同源), 达上限前端禁提交; M 0 = 不限只显示 N。
     shortcut: 真出现多段班 (windows 产 >1 窗口) 时须把班次下拉放回来, 现在恒单段故删。 -->
<script setup lang="ts">
import OaDateField from '@/components/OaDateField.vue'
import OaTimeField from '@/components/OaTimeField.vue'
import { APPROVAL_COMPONENT_FIELDS } from '@/data/approvalComponents'
import {
  fetchPatchCardUsage, patchCardLimitReached, patchCardUsageText, type PatchCardUsage,
} from '@/data/approval'
import { fetchSelfOverview } from '@/data/selfAttendance'
import { computed, onUnmounted, shallowRef, watch } from 'vue'

const props = defineProps<{
  /** 父弹窗的 reactive 表单本体 (嵌套键直改, 提交/buildExt 仍由父统一拼);
   *  punchedAt = HH:mm 手选 (默认带出班段上班时刻, 可手改) */
  form: { workDate: string; stageNo: number | null; punchedAt: string }
}>()
const emit = defineEmits<{ 'update:over': [boolean] }>()

// 本地别名 = 父 reactive 本体 (同一对象引用): 嵌套键直改即父表单直改, prop 本体不换
const form = props.form

/**
 * 当日班段态: '' = 未选日期/拉取中, 'none' = 确认当日无班次 (休息日/未挂组),
 * 'fail' = 读取失败 (不拦提交, 后端 APR-1128 兜底), 其余 = 班段词面 (如 09:00~18:00)。
 * 数据源 = GET /attendance/self?date= (服务端 workShiftFor 单源: 固定制走日历+组挂班次,
 * 排班制走当日排班行) —— 与后端发起闸同一锚, 不再查排班矩阵 (固定制矩阵恒空, 旧版即因此锁死)。
 */
const stageSpan = shallowRef('')
/** 已完成拉取的日期 (区分「拉完成功但无班次」与「还没拉到」) */
const loadedFor = shallowRef('')
/** 上一默认时刻 (区分「带出值」与「手改值」: 只有还停在带出值时才跟随班段换新) */
const lastDefault = shallowRef('')
let reqSeq = 0

/** 补卡月度用量 (服务端读面: 审批中+已通过同计, limit 0 = 不限; 失败 = null 不显示不拦) */
const usage = shallowRef<PatchCardUsage | null>(null)
let usageSeq = 0

async function loadUsage(): Promise<void> {
  const my = ++usageSeq
  try {
    const view = await fetchPatchCardUsage(form.workDate)
    if (my === usageSeq) usage.value = view
  } catch {
    if (my === usageSeq) usage.value = null
  }
}

/** 默认时刻带出: 补卡时间 = 班段上班时刻; 手改过 (≠上一默认) 保留 */
function applyDefaultTime(): void {
  const start = stageSpan.value.split('~')[0] ?? ''
  if (start && (!form.punchedAt || form.punchedAt === lastDefault.value)) {
    form.punchedAt = start
    lastDefault.value = start
  }
}

async function loadShift(): Promise<void> {
  const date = form.workDate
  const my = ++reqSeq
  if (!date) {
    stageSpan.value = ''
    loadedFor.value = ''
    return
  }
  try {
    const view = await fetchSelfOverview(date)
    if (my !== reqSeq || date !== form.workDate) return
    // 当日有班次 = workStartTime/workEndTime 非空 (AttendanceMapping.selfView 无班次折空串)
    stageSpan.value = view.workStartTime && view.workEndTime
      ? `${view.workStartTime}~${view.workEndTime}` : 'none'
    loadedFor.value = date
    // 班次恒单段 (stageNo 不参与后端校验, 空值折 1); 无班次清回 null 由 noShift 拦
    form.stageNo = stageSpan.value === 'none' ? null : 1
    applyDefaultTime()
  } catch {
    if (my !== reqSeq || date !== form.workDate) return
    stageSpan.value = 'fail'
    loadedFor.value = date
  }
}

watch(() => form.workDate, () => {
  void loadShift()
  void loadUsage() // 用量随补卡日期所在自然月刷新 (空日期 = 当前自然月)
})
// 重提预填已有日期: 挂载即拉 (用量恒拉: 本月已补 N/M 次即时可见)
if (form.workDate) void loadShift()
void loadUsage()

/** 无班次 = 事实提示 + 上报父层禁提交 (照 ApprovalLeaveFields over 形态; 读取失败不拦) */
const noShift = computed(() =>
  form.workDate !== '' && loadedFor.value === form.workDate && stageSpan.value === 'none')
/** 本月已补 N/M 次 (M 0 = 不限只显示 N; 读面失败不出行) */
const usageText = computed(() => usage.value
  ? patchCardUsageText(usage.value.used, usage.value.limit) : '')
/** 达上限禁提交 (前端预拦; 后端 APR-1123 权威兜底) */
const limitReached = computed(() => usage.value !== null
  && patchCardLimitReached(usage.value.used, usage.value.limit))
const blocked = computed(() => noShift.value || limitReached.value)
watch(blocked, (v) => emit('update:over', v), { immediate: true })
onUnmounted(() => emit('update:over', false))

/** 只读字段名吃服务端字段能力镜像 (改词同步服务端枚举, 不在模板散落字面量) */
const patchFields = APPROVAL_COMPONENT_FIELDS.patchCard ?? []
const punchTypeName = patchFields.find((f) => f.key === 'punchType')?.name ?? '卡类型'
const stageNoName = patchFields.find((f) => f.key === 'stageNo')?.name ?? '班段'

/** 班段值面 (只读): 有班次 = 上下游时刻词面; 无班次/读取失败 = 空 */
const stageText = computed(() =>
  stageSpan.value === 'none' || stageSpan.value === 'fail' ? '' : stageSpan.value)

/** HH:mm → 当日分钟 (非法折 null; 与服务端 LocalTime 值域同口径) */
function minutesOf(text: string): number | null {
  const m = /^(\d{2}):(\d{2})$/.exec(text)
  if (!m) return null
  const h = Number(m[1])
  const min = Number(m[2])
  if (h > 23 || min > 59) return null
  return h * 60 + min
}

/** 卡类型就近预显示 (逐字复刻 ApprovalPatchCardRuleValidator.nearestPunchType):
 *  |at−上班| vs |at−下班|, 近上班 = 1 上班卡, 否则 2 下班卡, 等距归上班卡 (<=);
 *  班次/时刻缺一 = null。班次跨夜被写侧闸拒 (ATT-1004), 两锚同日直接比。 */
function nearestPunchType(at: string, span: string): number | null {
  const [start, end] = span.split('~')
  const a = minutesOf(at)
  const s = start ? minutesOf(start) : null
  const e = end ? minutesOf(end) : null
  if (a === null || s === null || e === null) return null
  return Math.abs(a - s) <= Math.abs(a - e) ? 1 : 2
}

const patchPunchType = computed(() => nearestPunchType(form.punchedAt, stageText.value))
/** 卡类型词面 (服务端 AttendancePunchTypeEnum: 1 上班 / 2 下班; 空 = 未选时刻/无班次) */
const punchTypeText = computed(() =>
  patchPunchType.value === 1 ? '上班' : patchPunchType.value === 2 ? '下班' : '')
</script>

<template>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">补卡日期<span class="text-down">*</span></label>
    <OaDateField
      v-model="form.workDate"
      class="h-9 w-full text-[13px]"
    />
  </div>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">补卡时间<span class="text-down">*</span></label>
    <!-- 默认 = 当日班段上班时刻, 可手改 (服务端按手选时刻与班段上/下班时刻就近推导卡类型) -->
    <OaTimeField
      v-model="form.punchedAt"
      class="h-9 w-full text-[13px]"
    />
  </div>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ punchTypeName }}</label>
    <p
      data-test="patch-punch-type"
      class="min-h-[18px] text-[13px] text-ink-2"
    >
      {{ punchTypeText }}
    </p>
  </div>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ stageNoName }}</label>
    <p
      data-test="patch-stage-span"
      class="min-h-[18px] text-[13px] text-ink-2"
    >
      {{ stageText }}
    </p>
  </div>
  <p
    v-if="usageText"
    data-test="patch-card-usage"
    class="text-[12.5px] text-ink-2"
  >
    {{ usageText }}
  </p>
  <p
    v-if="limitReached"
    data-test="patch-card-limit"
    class="text-[11.5px] text-down"
  >
    本月补卡次数已达上限，不能提交
  </p>
  <p
    v-if="noShift"
    data-test="patch-no-shift"
    class="text-[11.5px] text-down"
  >
    所选日期没有考勤班次（休息日或未加入考勤组），无法补卡
  </p>
  <p
    v-else-if="form.workDate !== '' && loadedFor === form.workDate && stageSpan === 'fail'"
    data-test="patch-sched-fail"
    class="text-[11.5px] text-ink-3"
  >
    当日班次读取失败，提交将由后端复核
  </p>
</template>
