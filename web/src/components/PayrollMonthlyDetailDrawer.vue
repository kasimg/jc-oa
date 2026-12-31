<script setup lang="ts">
// 单人计薪单详情抽屉 — 月度计薪单第二刀 (契约照 server PayrollMonthlyDetailView/PayrollMonthlyColumnView)
// 逐列吃 item_values 生成时点快照 (列名/取值方式不受后续改模板影响) + 三项合计 (计算前恒 0)。
// 可改列吃后端 editable (固定值改金额回「待计算」; 算出来的列人工覆盖、状态不动、可恢复;
// SAL-1043 由服务端拦, 前端同步置灰); 其余引擎列只显不可改 (SAL-1045 双闸)。
// 引擎列带计算依据 (basis) 与缺数据没算的原因 (warning), 逐列小字回显。
// 考勤月报未确认 (attUnconfirmed) 显式标注: 扣款按考勤侧现值计算, 数值可能被后续重算翻动。
// 写反馈全走 submitWithToast 钦定收口, 本组件零手写 try/catch。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Lock, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { money } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'
import {
  MONTHLY_STATUSES, VALUE_KIND_FIXED, editPayrollMonthlyValue, fetchPayrollMonthlyDetail,
  monthlyStatusTone,
  type PayrollMonthlyBreakdown, type PayrollMonthlyColumn, type PayrollMonthlyDetail,
} from '@/data/payrollMonthly'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 目标计薪单 id (列表「详情」传入); 空 = 未选中 */
  monthlyId?: string
}>()
const open = defineModel<boolean>('open', { default: false })

const detail = ref<PayrollMonthlyDetail | null>(null)
const loading = ref(false)
const busyItem = ref('')
/** 行内改值草稿 (itemId → 输入串; number 输入框会写回数字, 统一经 draftText 收成字符串) */
const drafts = reactive<Record<string, string | number>>({})
const { isDirty } = useFormDirty(drafts, open)

function draftText(itemId: string): string {
  const v = drafts[itemId]
  return v === undefined ? '' : String(v)
}

const detailSeq = reqSeq()

async function loadDetail(): Promise<void> {
  const id = props.monthlyId
  if (!id) {
    detail.value = null
    return
  }
  const my = detailSeq.next()
  loading.value = true
  try {
    const d = await fetchPayrollMonthlyDetail(id)
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中单
    detail.value = d
  } catch (e) {
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到失败不再弹错
    // 读面失败行内红字弹服务端原句 (写反馈仍收口 submitWithToast, 门面不吃读调用)
    detail.value = null
    toast(e instanceof Error && e.message ? e.message : '读取计薪单详情失败，请重试', 'err')
  } finally {
    if (detailSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
  }
}

watch(() => [open.value, props.monthlyId] as const, ([isOpen]) => {
  if (isOpen && props.monthlyId) {
    Object.keys(drafts).forEach((k) => delete drafts[k])
    void loadDetail()
  } else if (!isOpen) {
    detail.value = null
  }
}, { immediate: true })

/** 锁定态: 前端禁编辑 (服务端同口径 SAL-1043 双闸, 原句兜底) */
const locked = (): boolean => detail.value?.status === MONTHLY_STATUSES.locked

// ──── 逐列明细表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带统一分页 20/页
// (计薪列数量级远小于档位, 默认档单页放得下, 超 20 行翻页编辑为罕见退化可接受), 换单回第一页;
// 原自绘轻量表随壳统一 .tbl 形态 (批5 board 先例); 工资项目混合格 (basis/warning 副行)·取值方式
// (锁定 badge/词面)·金额格内编辑 (input+保存钮原位) 三列走 cell 槽逐字保真 ────
type MonthlyCol = PayrollMonthlyDetail['columns'][number]
const colPage = shallowRef(1)
const colPageSize = shallowRef(20)
watch(detail, () => { colPage.value = 1 })
const colCols: OaCol<MonthlyCol>[] = [
  { key: 'item', title: '工资项目' },
  { key: 'kind', title: '取值方式' },
  { key: 'amount', title: '金额', width: 'w-[300px]' },
]
const colEmpty = computed(() => (loading.value ? '加载中…' : '这张单还没有工资列'))

/** 算出来的列 (stage1) 的人工覆盖格: 值 = 覆盖值, 可恢复回原计算值; 手填位已随类型 7 收口退役 (V287) */
const overrideCol = (col: PayrollMonthlyColumn): boolean => col.editable && col.valueKind !== VALUE_KIND_FIXED

/** 基准值锁格 (V281: 固定值 + 后端标不可改 = 归「基准值」; 统计/引擎列 valueKind≠1 的只读不算) */
const baseLocked = (col: PayrollMonthlyColumn): boolean => col.valueKind === VALUE_KIND_FIXED && !col.editable

/** 明细行词面 (超量绩效「任务 单位：超量40方 × 12元 = 480元」/ 固定绩效「任务 单位：固定 3000元」) */
const breakdownLine = (b: PayrollMonthlyBreakdown): string => {
  const head = `${b.refName} ${b.dim}：`
  if (b.fixedAmount !== null) return `${head}固定 ${b.fixedAmount}元`
  return `${head}超量${b.overQty ?? ''}${b.dim} × ${b.price ?? ''}元 = ${b.overAmount ?? b.amount ?? ''}元`
}

async function saveColumn(itemId: string): Promise<void> {
  const row = detail.value
  if (!row || busyItem.value || locked()) return
  const raw = draftText(itemId)
  if (raw.trim() === '') return
  busyItem.value = itemId
  // 改值回执: 固定值/个税 = 回「待计算」; 算出来的列 = 人工覆盖 (状态不动)
  const returnsPending = row.columns.find((c) => c.itemId === itemId)?.valueKind === VALUE_KIND_FIXED
  if (await submitWithToast(async () => {
    detail.value = await editPayrollMonthlyValue(row.id, itemId, Number(raw))
  }, returnsPending ? '列值已保存，单据回到待计算' : '已覆盖计算值，可点恢复回原值')) {
    delete drafts[itemId]
  }
  busyItem.value = ''
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="finance"
    title="计薪单详情"
    :dirty="isDirty"
    :busy="busyItem !== ''"
    @close="open = false"
  >
    <template #subtitle>
      固定值列可手改（改后回到待计算、须重新计算）；算出来的列改值是人工覆盖、可恢复；系统算的列看下方依据。
    </template>

    <div
      v-if="loading"
      class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
    >
      正在读取计薪单…
    </div>
    <div
      v-else-if="!detail"
      class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
    >
      没有读到这张计薪单，可能已被删除；关闭后从列表重新点开
    </div>

    <div
      v-else
      class="space-y-3"
    >
      <div class="flex flex-wrap items-center gap-2 text-[12.5px]">
        <span class="text-[15px] font-bold text-ink">{{ detail.employeeName }}</span>
        <span class="text-ink-3">{{ detail.groupName }}</span>
        <span class="text-ink-3">{{ detail.statYear }} 年 {{ detail.statMonth }} 月</span>
        <span
          class="badge"
          :class="monthlyStatusTone(detail.status)"
        >{{ detail.statusText }}</span>
        <span
          v-if="detail.attUnconfirmed"
          v-oa-tip="'该员工当月考勤月报未确认，考勤类扣款项按现值计算，数值可能被后续重算翻动'"
          class="badge warn"
        >考勤未确认，按现值计算</span>
      </div>

      <!-- 三项合计 (计算前恒 0) -->
      <OaModalCard tone="accent">
        <div class="grid grid-cols-3 gap-2">
          <div>
            <div class="text-[11.5px] text-ink-3">
              应发合计
            </div>
            <div class="mt-1 text-[15px] font-bold text-ink">
              {{ money(detail.grossAmount) }}
            </div>
          </div>
          <div>
            <div class="text-[11.5px] text-ink-3">
              个税代扣
            </div>
            <div class="mt-1 text-[15px] font-bold text-down">
              {{ money(detail.taxAmount) }}
            </div>
          </div>
          <div>
            <div class="text-[11.5px] text-ink-3">
              实发合计
            </div>
            <div class="mt-1 text-[15px] font-bold text-up">
              {{ money(detail.netAmount) }}
            </div>
          </div>
        </div>
      </OaModalCard>

      <!-- 逐列明细 -->
      <OaModalCard tone="table">
        <OaTable
          v-model:page="colPage"
          v-model:page-size="colPageSize"
          :cap="false"
          :cols="colCols"
          :rows="detail.columns"
          :row-key="(c: MonthlyCol) => c.itemId"
          :empty-text="colEmpty"
        >
          <template #cell-item="{ row }">
            <div class="font-semibold text-ink">
              {{ row.itemName }}
              <div
                v-if="row.basis"
                class="mt-0.5 text-[11.5px] font-normal text-ink-3"
              >
                {{ row.basis }}
              </div>
              <!-- 结构化依据明细 (D 刀 §2.8: 超量绩效逐任务「量×价=额」/ 固定绩效带出逐任务「固定额」, 最小列表化) -->
              <div
                v-if="row.breakdown?.length"
                class="mt-0.5 space-y-0.5 text-[11.5px] font-normal text-ink-3"
              >
                <div
                  v-for="(b, i) in row.breakdown"
                  :key="i"
                >
                  {{ breakdownLine(b) }}
                </div>
              </div>
              <div
                v-if="row.warning"
                class="mt-0.5 text-[11.5px] font-normal text-warn"
              >
                {{ row.warning }}
              </div>
            </div>
          </template>
          <template #cell-kind="{ row }">
            <span
              v-if="!row.editable || overrideCol(row)"
              class="badge mute"
            >
              <Lock class="mr-1 inline h-3 w-3" />{{ row.valueKindText }}
            </span>
            <template v-else>
              {{ row.valueKindText }}
            </template>
          </template>
          <template #cell-amount="{ row }">
            <!-- 引擎列只显金额；固定列改金额、算出来的列改人工覆盖值（锁定态整列置灰） -->
            <div
              v-if="row.editable && !locked()"
              class="ml-auto flex iw-l items-center justify-end gap-1.5"
            >
              <span
                v-if="overrideCol(row)"
                class="text-ink-3"
              >{{ money(row.amount) }} · 覆盖</span>
              <input
                v-model="drafts[row.itemId]"
                class="inp h-8 iw-s text-right text-[12.5px]"
                :placeholder="String(row.amount)"
                type="number"
                min="0"
              >
              <button
                class="btn xs blue"
                :disabled="busyItem === row.itemId || !draftText(row.itemId).trim()"
                @click="saveColumn(row.itemId)"
              >
                保存
              </button>
            </div>
            <div
              v-else
              class="flex flex-col items-end gap-0.5"
            >
              <span class="text-ink">{{ money(row.amount) }}</span>
              <span
                v-if="baseLocked(row) && !locked()"
                class="text-[11.5px] text-ink-3"
              >基准值项：数值取自「薪资档案」表格，计算时按档案现值刷新</span>
            </div>
          </template>
        </OaTable>
      </OaModalCard>

      <p
        v-if="locked()"
        class="rounded-[10px] border border-line bg-panel-2 px-3 py-2 text-[12px] text-ink-2"
      >
        该月已确认锁定：改值与重算都会被服务端拒绝。
      </p>
      <p
        v-else-if="detail.attUnconfirmed"
        class="rounded-[10px] border border-line bg-panel-2 px-3 py-2 text-[12px] text-ink-2"
      >
        考勤月报尚未确认，考勤类扣款项按现值参与计算；考勤侧确认后重新计算，本单扣款与合计可能变化。
      </p>
    </div>

    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
