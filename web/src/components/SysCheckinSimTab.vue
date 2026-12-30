<script setup lang="ts">
// 系统管理 · 打卡模拟页签 (V218 临时功能, 择期整刀删除 —— 后端 AttendanceSimulateController 同生命周期,
// 删除预案见 docs/归档/任务计划-打卡模拟-2026-11-05.md): 选员工+时刻 → 上下文卡片 (既有读端点组合) →
// 预演/真打 (source=7 走真实考勤链路, 可一键清理) → 请假联动入口 (真实审批链) → 后台改卡入口
// (补录更正卡 / 月报改判跳转) → 清理 (当天 / 全库, 危险确认)。
// 状态/枚举映射在 data 层单源 (红线 A3, 状态比较引 SIM_PORTIONS 常量键 — A8); 写反馈唯一出口
// submitWithToast (A10); 原始值一律 shallowRef (H1)。
import { computed, shallowRef, watch } from 'vue'
import { ChevronRight, Pencil, RefreshCw, Send, Trash2 } from 'lucide-vue-next'
import { useRouter } from 'vue-router'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import AttendancePunchModal from '@/components/AttendancePunchModal.vue'
import OaDateTimeField from '@/components/OaDateTimeField.vue'
import OaSelect from '@/components/OaSelect.vue'
import { ATT_EMPLOYEES, dailyStatusBadge, loadAttendanceEmployees, PUNCH_TYPE_OPTIONS } from '@/data/attendance'
import { attendancePunchTypeOpts as punchTypeOpts } from '@/data/filters/attendance'
import {
  cleanupSimData, dryRunSimPunch, loadCheckinSimContext, simulatePunch, SIM_PORTIONS,
  type SimDryRunRow, type SimContext, type SimPunchResult,
} from '@/data/checkinsim'
import { todayText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const router = useRouter()
const employeeId = shallowRef('')
const punchedAt = shallowRef('')
const punchType = shallowRef<number>(PUNCH_TYPE_OPTIONS[0]?.code ?? 1)
const context = shallowRef<SimContext | null>(null)
const dryRow = shallowRef<SimDryRunRow | null>(null)
const punchResult = shallowRef<SimPunchResult | null>(null)
const busy = shallowRef(false)
const leaveOpen = shallowRef(false)
const recordOpen = shallowRef(false)
const confirmKind = shallowRef<'' | 'day' | 'all'>('')

/** 上下文归属日 = 所选打卡时刻的日期部分 (空折今天, format 单源) */
const simDate = computed(() => (punchedAt.value || todayText()).slice(0, 10))

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 员工候选吃台账全量, 头部留原空值槽「（请选择）」;
// 打卡类型数字 code String 入 / Number 出桥接 (照 PayrollItemModal), 选项在 data/filters
const employeeOpts = computed(() => [
  { v: '', t: '（请选择）' },
  ...ATT_EMPLOYEES.map((e) => ({ v: e.id, t: `${e.name}（${e.departmentName || '未分配部门'}）` })),
])
function onPunchType(v: string): void { punchType.value = Number(v) }

/** 离岗/返岗口径文案 (半天假: 请假半边免打卡 = 离岗, 另半边照打 = 返岗) */
const dryLeaveText = computed(() => {
  const d = dryRow.value
  if (!d || !d.leaveCovering) return ''
  return d.leavePortion === SIM_PORTIONS.half
    ? '半天假覆盖：请假半边免打卡（离岗），另半边照常打上下班卡（返岗）。'
    : '整天假覆盖：全天免打卡，日结记「请假」。'
})

// 员工台账消费点即拉 (D4②: 别处办完入职切来模拟, 下拉即时见新; 失败静默, 旧名单留原地兜底)
void loadAttendanceEmployees().catch(() => {})

async function reload(): Promise<void> {
  if (!employeeId.value) {
    context.value = null
    return
  }
  try {
    context.value = await loadCheckinSimContext(employeeId.value, simDate.value)
  } catch {
    context.value = null
  }
}

watch(employeeId, () => {
  dryRow.value = null
  punchResult.value = null
  void reload()
})

async function runDry(): Promise<void> {
  if (busy.value) return
  busy.value = true
  let dry: SimDryRunRow | null = null
  if (await submitWithToast(async () => {
    dry = await dryRunSimPunch({
      employeeId: employeeId.value, punchType: punchType.value, punchedAt: punchedAt.value,
    })
  }, '已出预演结果')) {
    dryRow.value = dry
  }
  busy.value = false
}

async function runPunch(): Promise<void> {
  if (busy.value) return
  busy.value = true
  let result: SimPunchResult | null = null
  if (await submitWithToast(async () => {
    result = await simulatePunch({
      employeeId: employeeId.value, punchType: punchType.value, punchedAt: punchedAt.value,
    })
  }, '已打模拟卡')) {
    punchResult.value = result
    dryRow.value = null
    await reload()
  }
  busy.value = false
}

/** 清理 (kind: day = 该员工当天 / all = 全库须确认); 成功后上下文按剩余真实卡重收口 */
async function runCleanup(kind: 'day' | 'all'): Promise<void> {
  if (busy.value) return
  busy.value = true
  confirmKind.value = ''
  if (await submitWithToast(() => kind === 'day'
    ? cleanupSimData({ employeeId: employeeId.value, from: simDate.value, to: simDate.value })
    : cleanupSimData({ confirmAll: true }), '已清理模拟卡')) {
    punchResult.value = null
    dryRow.value = null
    await reload()
  }
  busy.value = false
}
</script>

<template>
  <div>
    <!-- 模拟声明 (页头横幅): 数据是真实的、标是模拟的、功能是临时的 -->
    <div class="card mt-4 px-[18px] py-3 text-[12.5px] leading-[1.7] text-ink-3">
      本页为<b class="text-ink">模拟功能</b>：模拟卡走真实考勤链路（带「模拟」标，可一键清理），
      打卡性质由日结引擎按排班与请假联动判定；请假演示走真实审批链。真实 App 打卡对接完成后，
      本页签与模拟接口将整体删除。
    </div>

    <div class="mt-4 grid gap-4 xl:grid-cols-[minmax(0,1fr)_400px]">
      <!-- 左列: 打卡上下文 -->
      <div class="card px-[18px] py-4">
        <div class="flex items-center justify-between">
          <div class="text-[15px] font-bold">
            打卡上下文（{{ simDate }}）
          </div>
          <button
            class="btn"
            :disabled="busy"
            @click="reload()"
          >
            <RefreshCw class="h-3.5 w-3.5" /> 刷新
          </button>
        </div>
        <div class="mt-3 grid gap-3 sm:grid-cols-2">
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">打卡员工<span class="text-down">*</span></label>
            <OaSelect
              v-model="employeeId"
              class="w-full"
              size="md"
              :options="employeeOpts"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">打卡时刻</label>
            <OaDateTimeField
              v-model="punchedAt"
              class="h-9 w-full text-[13px]"
              step="60"
            />
          </div>
        </div>

        <div
          v-if="!employeeId"
          class="mt-4 text-[13px] text-ink-3"
        >
          选择员工后展示当日班次、流水与日结。
        </div>
        <template v-else-if="context">
          <div class="mt-4 space-y-1.5 text-[13px]">
            <div class="text-ink-2">
              班次：<span class="text-ink">{{ context.shiftName || '—' }}</span>
              <span class="text-ink-3">{{ context.shiftSpan }}</span>
            </div>
            <div
              v-if="context.coveringLeaveText"
              class="text-ink-2"
            >
              已批假：{{ context.coveringLeaveText }}
            </div>
            <div class="flex items-center gap-2 text-ink-2">
              日结：
              <span
                v-if="context.daily"
                class="badge"
                :class="dailyStatusBadge(context.daily.status)"
              >{{ context.daily.statusText }}</span>
              <span
                v-else
                class="text-ink-3"
              >暂无日结行（打卡或重算后生成）</span>
              <span
                v-if="context.daily"
                class="text-ink-3"
              >{{ context.daily.lateMinutes > 0 ? `迟到 ${context.daily.lateMinutes} 分` : '' }}{{ context.daily.earlyMinutes > 0 ? ` 早退 ${context.daily.earlyMinutes} 分` : '' }}</span>
            </div>
            <div class="text-ink-2">
              首末卡：{{ context.daily?.firstPunchAt || '—' }} / {{ context.daily?.lastPunchAt || '—' }}
            </div>
          </div>
          <div class="mt-3 border-t border-line pt-3">
            <div class="text-[12.5px] font-semibold text-ink">
              当日流水（{{ context.punches.length }} 张）
            </div>
            <div
              v-if="context.punches.length === 0"
              class="mt-1.5 text-[13px] text-ink-3"
            >
              当日暂无打卡流水。
            </div>
            <ul class="mt-1.5 space-y-1 text-[13px]">
              <li
                v-for="p in context.punches"
                :key="p.id"
                class="text-ink-2"
              >
                {{ p.punchedAt }} · {{ p.punchTypeText }}卡
                <span class="text-ink-3">（{{ p.sourceText }}）</span>
              </li>
            </ul>
          </div>
        </template>
      </div>

      <!-- 右列: 模拟一张卡 (预演 / 真打) -->
      <div class="card px-[18px] py-4">
        <div class="text-[15px] font-bold">
          模拟一张卡
        </div>
        <div class="mt-3">
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">打卡类型<span class="text-down">*</span></label>
          <OaSelect
            class="w-full"
            size="md"
            :options="punchTypeOpts"
            :model-value="String(punchType)"
            @update:model-value="onPunchType"
          />
        </div>
        <div class="mt-3 text-[12.5px] leading-[1.7] text-ink-3">
          时刻取左列「打卡时刻」：留空 = 服务端当下；预演不落库，真打落一张「模拟」卡并当日重算日结。
        </div>
        <div class="mt-3 flex gap-2">
          <button
            class="btn"
            :disabled="busy"
            @click="runDry"
          >
            预演（不落库）
          </button>
          <button
            class="btn primary"
            :disabled="busy"
            @click="runPunch"
          >
            真打（模拟卡）
          </button>
        </div>

        <div
          v-if="dryRow"
          class="mt-4 space-y-1.5 border-t border-line pt-3 text-[13px]"
        >
          <div class="text-[12.5px] font-semibold text-ink">
            预演结果
          </div>
          <div
            v-if="dryRow.noGroup || dryRow.noShift"
            class="text-ink-2"
          >
            {{ dryRow.noGroup ? '该员工未挂考勤组，无班次可判（打卡不产日结）。' : '该日为休息班/非出勤日，无班次锚（日结清行）。' }}
          </div>
          <template v-else>
            <div class="flex items-center gap-2">
              会判：
              <span
                v-if="dryRow.statusText"
                class="badge"
                :class="dailyStatusBadge(dryRow.statusCode ?? 0)"
              >{{ dryRow.statusText }}</span>
            </div>
            <div class="text-ink-2">
              班次：{{ dryRow.shiftName }} {{ dryRow.shiftSpan }} · 宽限
              {{ dryRow.graceMinutes ?? 0 }} 分 · 卡窗 {{ dryRow.cardWindow || '—' }}
            </div>
            <div
              v-if="(dryRow.lateMinutes ?? 0) > 0"
              class="text-ink-2"
            >
              迟到 {{ dryRow.lateMinutes }} 分
            </div>
            <div
              v-if="(dryRow.earlyMinutes ?? 0) > 0"
              class="text-ink-2"
            >
              早退 {{ dryRow.earlyMinutes }} 分
            </div>
            <div
              v-if="dryLeaveText"
              class="text-ink-2"
            >
              {{ dryLeaveText }}
            </div>
          </template>
        </div>

        <div
          v-if="punchResult"
          class="mt-4 space-y-1.5 border-t border-line pt-3 text-[13px]"
        >
          <div class="text-[12.5px] font-semibold text-ink">
            真打结果
          </div>
          <div class="text-ink-2">
            {{ punchResult.punch.punchedAt }} · {{ punchResult.punch.punchTypeText }}卡
            <span class="text-ink-3">（{{ punchResult.punch.sourceText }}）</span>
          </div>
          <div
            v-if="punchResult.daily"
            class="flex items-center gap-2 text-ink-2"
          >
            日结：
            <span
              class="badge"
              :class="dailyStatusBadge(punchResult.daily.status)"
            >{{ punchResult.daily.statusText }}</span>
          </div>
          <div
            v-else
            class="text-ink-3"
          >
            该员工无考勤组或当日无班次锚，日结行未生成。
          </div>
        </div>
      </div>
    </div>

    <!-- 联动与后台入口 -->
    <div class="card mt-4 px-[18px] py-4">
      <div class="text-[15px] font-bold">
        联动与后台入口
      </div>
      <div class="mt-1 text-[12.5px] leading-[1.7] text-ink-3">
        请假演示走真实审批链（发起后到审批中心通过，联动自动发生）；改打卡时间 = 补录一张更正卡
        （旧卡留痕新卡生效）；改性质 = 月报改判（留痕表可查）。
      </div>
      <div class="mt-3 flex flex-wrap gap-2">
        <button
          class="btn"
          @click="leaveOpen = true"
        >
          <Send class="h-3.5 w-3.5" /> 发起请假单
        </button>
        <button
          class="btn"
          @click="recordOpen = true"
        >
          <Pencil class="h-3.5 w-3.5" /> 打开补录打卡（更正卡）
        </button>
        <button
          class="btn"
          @click="router.push('/attendance')"
        >
          <ChevronRight class="h-3.5 w-3.5" /> 去月报改判
        </button>
        <span class="flex-1" />
        <button
          class="btn"
          :disabled="busy"
          @click="confirmKind = 'day'"
        >
          <Trash2 class="h-3.5 w-3.5" /> 清理当天模拟卡
        </button>
        <button
          class="btn danger"
          :disabled="busy"
          @click="confirmKind = 'all'"
        >
          <Trash2 class="h-3.5 w-3.5" /> 清空全部模拟数据
        </button>
      </div>
    </div>

    <ApprovalApplyModal
      v-model:open="leaveOpen"
      @done="reload()"
    />
    <AttendancePunchModal
      v-model:open="recordOpen"
      :preset-employee-id="employeeId"
      @saved="reload()"
    />
    <ConfirmBox
      v-if="confirmKind === 'day'"
      title="清理当天模拟卡"
      consequence="将逻辑删除该员工这一天的全部模拟卡（带「模拟」标的），删除后按剩余真实卡重算日结，不可撤销。"
      ok-text="清理"
      :busy="busy"
      @close="confirmKind = ''"
      @ok="runCleanup('day')"
    />
    <ConfirmBox
      v-if="confirmKind === 'all'"
      title="清空全部模拟数据"
      consequence="将逻辑删除全库所有「模拟」卡，并按员工逐人重算受影响区间的日结，不可撤销。"
      ok-text="全部清理"
      :busy="busy"
      @close="confirmKind = ''"
      @ok="runCleanup('all')"
    />
  </div>
</template>
