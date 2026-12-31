<script setup lang="ts">
// 我的工资条 (员工中心「工资条」一级签面板; 原独立路由 /my-payslip 重定向过来) — 两段:
// 已下发的工资条 (刀8 站内信下发, 确认/提异议) + 「计薪工资单」(已确认锁定月份, 只读逐列快照)。
// 2026-11-18 页面模板统一刀1: 两段各迁 ListPane 一卡两段; 卡头手写标题与刷新行退役 (标题归页签)。
// 自助闸在服务端: 会话反查员工档案, 前端零 id、结构上无法查他人; 失败一律后端原句上屏,
// 不回落假数据。异议弹窗照 coding-write-modal 钦定模板 (Drawer 壳 + submitWithToast 收口)。
import { onMounted, ref, shallowRef } from 'vue'
import { Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  SLIP_CONFIRM, confirmSentSlip, fetchMyPayslips, fetchSentSlips, feedbackSentSlip,
  ITEM_CATEGORIES, moneyText, periodText,
  type PayslipColumn,
  type PayslipRow,
  type SentSlipRow,
} from '@/data/selfPayroll'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'

const rows = ref<PayslipRow[]>([])
const loading = shallowRef(false)
const loadErr = shallowRef('')
/** 展开行键集 (OaTable expandedKeys 受控; 原「查看明细」单开语义由 toggle 实现收放) */
const expandedIds = shallowRef<(string | number)[]>([])
const slipPage = shallowRef(1)
const slipSize = shallowRef(20)

// ──── 已下发的工资条 (刀8) ────
const sentRows = ref<SentSlipRow[]>([])
const sentLoading = shallowRef(false)
const expandedSentIds = shallowRef<(string | number)[]>([])
const sentPage = shallowRef(1)
const sentSize = shallowRef(20)

// 提交异议弹层 (Drawer 壳): disputeId 非空 = 开
const disputeId = shallowRef('')
const disputeText = shallowRef('')
const disputeBusy = shallowRef(false)
const { isDirty } = useFormDirty(() => disputeText.value, () => Boolean(disputeId.value))

const sentSeq = reqSeq()

async function reloadSent(): Promise<void> {
  const my = sentSeq.next()
  sentLoading.value = true
  try {
    const rows = await fetchSentSlips()
    if (!sentSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态
    sentRows.value = rows
  } catch (e) {
    if (!sentSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    sentRows.value = []
    loadErr.value = e instanceof Error && e.message ? e.message : '读取下发的工资条失败'
  } finally {
    if (sentSeq.isLatest(my)) sentLoading.value = false // 晚到不关新请求的 loading
  }
}

async function confirmSlip(row: SentSlipRow): Promise<void> {
  if (await submitWithToast(() => confirmSentSlip(row.id), '已确认本月工资条')) {
    await reloadSent()
  }
}

function openDispute(row: SentSlipRow): void {
  disputeId.value = row.id
  disputeText.value = ''
}

async function submitDispute(): Promise<void> {
  if (disputeBusy.value || !disputeId.value) return
  disputeBusy.value = true
  if (await submitWithToast(
    () => feedbackSentSlip(disputeId.value, disputeText.value), '异议已提交，人事会尽快处理')) {
    disputeId.value = ''
    disputeText.value = ''
    await reloadSent()
  }
  disputeBusy.value = false
}

/** 加/扣分组 (判据 itemCategory=2 扣项; 类别文案吃服务端单源, 这里只分栏) */
function groupsOf(row: PayslipRow): { adds: PayslipColumn[], deducts: PayslipColumn[] } {
  return {
    adds: row.columns.filter((c) => c.itemCategory !== ITEM_CATEGORIES.deduction),
    deducts: row.columns.filter((c) => c.itemCategory === ITEM_CATEGORIES.deduction),
  }
}

const myPayslipsSeq = reqSeq()

async function reload(): Promise<void> {
  const my = myPayslipsSeq.next()
  loading.value = true
  loadErr.value = ''
  try {
    const page = await fetchMyPayslips()
    if (!myPayslipsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新态
    rows.value = page
  } catch (e) {
    if (!myPayslipsSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    rows.value = []
    // 后端原句上屏 (红线 A9: data 只抛异常, 视图显式展示, 不回落假数据)
    loadErr.value = e instanceof Error && e.message ? e.message : '读取我的工资条失败'
  } finally {
    if (myPayslipsSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
  }
}

function toggleSent(id: string): void {
  expandedSentIds.value = expandedSentIds.value.includes(id) ? [] : [id]
}

function toggle(id: string): void {
  expandedIds.value = expandedIds.value.includes(id) ? [] : [id]
}

// ──── 列表列配置 (OaTable 统一壳, 列表控件统一刀2批2: 展开行首用 —— expandedKeys 受控 + expand
// 插槽整行接管, 查看明细钮走 actions 列 emit act 回页面翻键集; 金额三列 num 右对齐,
// 个税红/实发绿走全局色类 tdClass, 确认状态三态文字色走 cell 槽) ────

function sentIdOf(r: SentSlipRow): string {
  return r.id
}

const sentCols: OaCol<SentSlipRow>[] = [
  { key: 'period', title: '工资月份', filterType: 'text', filterValue: (r) => periodText(r), sortValue: (r) => `${r.statYear}-${String(r.statMonth).padStart(2, '0')}`, text: (r) => periodText(r) },
  { key: 'grossAmount', title: '应发合计', num: true, filterType: 'num', filterValue: (r) => r.grossAmount, sortValue: (r) => r.grossAmount, text: (r) => moneyText(r.grossAmount), tdClass: 'text-ink-2' },
  { key: 'taxAmount', title: '个税', num: true, filterType: 'num', filterValue: (r) => r.taxAmount, sortValue: (r) => r.taxAmount, text: (r) => moneyText(r.taxAmount), tdClass: 'text-down' },
  { key: 'netAmount', title: '实发合计', num: true, filterType: 'num', filterValue: (r) => r.netAmount, sortValue: (r) => r.netAmount, text: (r) => moneyText(r.netAmount), tdClass: 'font-bold text-up' },
  { key: 'confirm', title: '确认状态', filterType: 'enum', filterValue: (r) => r.confirmStatusText },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (r): OaRowAct[] => [
      { k: 'toggle', t: expandedSentIds.value.includes(r.id) ? '收起明细' : '查看明细', icon: 'eye' },
      ...(r.confirmStatus !== SLIP_CONFIRM.confirmed ? [{ k: 'confirm', t: '确认无误', icon: 'check' }] as OaRowAct[] : []),
      { k: 'dispute', t: '提交异议', icon: 'send' },
    ],
  },
]

function onSentAct(row: SentSlipRow, key: string): void {
  if (key === 'toggle') toggleSent(row.id)
  else if (key === 'confirm') void confirmSlip(row)
  else if (key === 'dispute') openDispute(row)
}

function slipIdOf(r: PayslipRow): string {
  return r.id
}

const slipCols: OaCol<PayslipRow>[] = [
  { key: 'period', title: '计薪月份', filterType: 'text', filterValue: (r) => periodText(r), sortValue: (r) => `${r.statYear}-${String(r.statMonth).padStart(2, '0')}`, text: (r) => periodText(r) },
  { key: 'grossAmount', title: '应发合计', num: true, filterType: 'num', filterValue: (r) => r.grossAmount, sortValue: (r) => r.grossAmount, text: (r) => moneyText(r.grossAmount), tdClass: 'text-ink-2' },
  { key: 'taxAmount', title: '个税', num: true, filterType: 'num', filterValue: (r) => r.taxAmount, sortValue: (r) => r.taxAmount, text: (r) => moneyText(r.taxAmount), tdClass: 'text-down' },
  { key: 'netAmount', title: '实发合计', num: true, filterType: 'num', filterValue: (r) => r.netAmount, sortValue: (r) => r.netAmount, text: (r) => moneyText(r.netAmount), tdClass: 'font-bold text-up' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (r): OaRowAct[] => [{ k: 'toggle', t: expandedIds.value.includes(r.id) ? '收起明细' : '查看明细', icon: 'eye' }],
  },
]

function onSlipAct(row: PayslipRow, key: string): void {
  if (key === 'toggle') toggle(row.id)
}

onMounted(() => {
  void reload()
  void reloadSent()
})
</script>

<template>
  <!-- 单根 + 收缩链: 嵌在员工中心页签内容区 (flex 列) 下, 根保持 min-h-0 让 OaTable 内滚; 面板不再自带视口帽 -->
  <div class="flex min-h-0 flex-col gap-4">
    <div
      v-if="loadErr"
      class="card py-16 text-center text-[13px] text-ink-3"
      data-test="payslip-err"
    >
      {{ loadErr }}
    </div>

    <template v-if="!loadErr">
      <!-- ──── 已下发的工资条 (刀8 站内信下发; 确认 / 提异议) ──── -->
      <div
        class="flex min-h-0 flex-col"
        data-test="sent-section"
      >
        <ListPane
          v-model:page="sentPage"
          v-model:page-size="sentSize"
          v-model:expanded-keys="expandedSentIds"
          header-filter
          :cols="sentCols"
          :rows="sentRows"
          :row-key="sentIdOf"
          empty-text="还没有发给我的工资条；公司发送后这里会出现，可确认无误或提交异议"
          @act="onSentAct"
        >
          <template #cell-confirm="{ row }">
            <span
              v-if="row.confirmStatus === SLIP_CONFIRM.confirmed"
              class="text-up"
            >{{ row.confirmStatusText }}</span>
            <span
              v-else-if="row.confirmStatus === SLIP_CONFIRM.disputed"
              class="text-down"
            >{{ row.confirmStatusText }}</span>
            <span
              v-else
              class="text-ink-2"
            >{{ row.confirmStatusText }}</span>
          </template>
          <template #expand="{ row }">
            <div class="px-1 pb-2.5 pt-1">
              <div
                v-for="c in row.items"
                :key="c.itemId"
                class="slip-line"
              >
                <span>{{ c.itemName }}</span>
                <span class="tabular-nums">{{ moneyText(c.amount) }}</span>
              </div>
              <div
                v-if="!row.items.length"
                class="slip-line text-ink-3"
              >
                <span>本条无列值明细</span>
              </div>
              <div
                v-if="row.feedbackText"
                class="slip-line text-ink-3"
              >
                <span>我的异议：{{ row.feedbackText }}</span>
              </div>
            </div>
          </template>
        </ListPane>
      </div>

      <!-- ──── 已确认的工资单 (加项/扣项展开) ──── -->
      <div class="flex min-h-0 flex-col">
        <ListPane
          v-model:page="slipPage"
          v-model:page-size="slipSize"
          v-model:expanded-keys="expandedIds"
          header-filter
          :cols="slipCols"
          :rows="rows"
          :row-key="slipIdOf"
          empty-text="尚无已确认的工资单，等待公司确认本月薪资后这里就能看到"
          @act="onSlipAct"
        >
          <template #expand="{ row }">
            <div
              class="slip"
              data-test="payslip-detail"
            >
              <div>
                <h4 class="slip-title">
                  加项
                </h4>
                <div
                  v-for="c in groupsOf(row).adds"
                  :key="c.itemId"
                  class="slip-line"
                >
                  <span>{{ c.itemName }}</span>
                  <span class="tabular-nums">{{ moneyText(c.amount) }}</span>
                </div>
                <div
                  v-if="!groupsOf(row).adds.length"
                  class="slip-line text-ink-3"
                >
                  <span>本月无加项</span>
                </div>
              </div>
              <div>
                <h4 class="slip-title">
                  扣项
                </h4>
                <div
                  v-for="c in groupsOf(row).deducts"
                  :key="c.itemId"
                  class="slip-line"
                >
                  <span>{{ c.itemName }}</span>
                  <span class="deduct-text tabular-nums">−{{ moneyText(c.amount) }}</span>
                </div>
                <div
                  v-if="!groupsOf(row).deducts.length"
                  class="slip-line text-ink-3"
                >
                  <span>本月无扣项</span>
                </div>
              </div>
              <div class="slip-total">
                <div class="slip-line">
                  <span>应发合计</span>
                  <span class="tabular-nums">{{ moneyText(row.grossAmount) }}</span>
                </div>
                <div class="slip-line">
                  <span>个税代扣</span>
                  <span class="deduct-text tabular-nums">−{{ moneyText(row.taxAmount) }}</span>
                </div>
                <div class="slip-line total-net">
                  <span>实发合计</span>
                  <span class="net-text tabular-nums">{{ moneyText(row.netAmount) }}</span>
                </div>
              </div>
            </div>
          </template>
        </ListPane>
      </div>
    </template>
  </div>

  <!-- ──── 提交异议弹层 (Drawer 壳, 遮罩不挂关闭) ──── -->
  <Drawer
    :open="Boolean(disputeId)"
    size="sm"
    module="personal"
    title="对这条工资条提交异议"
    :dirty="isDirty"
    :busy="disputeBusy"
    @close="disputeId = ''"
  >
    <template #subtitle>
      请写明有疑问的项目与金额；提交后由人事处理，确认状态会变为「有异议」
    </template>
    <OaModalCard>
      <OaFormField
        label="异议内容"
        required
      >
        <OaTextarea
          v-model="disputeText"
          maxlength="500"
          placeholder="异议内容（必填）"
          data-test="dispute-text"
        />
      </OaFormField>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          type="button"
          @click="disputeId = ''"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          type="button"
          :disabled="disputeBusy"
          data-test="dispute-submit"
          @click="submitDispute"
        >
          <Send class="h-3.5 w-3.5" /> {{ disputeBusy ? '提交中…' : '提交异议' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>

<style scoped>
.deduct-text {
  color: var(--color-down);
}
.net-text {
  font-weight: 700;
  color: var(--color-up);
}
.slip {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
  padding: 6px 2px 10px;
}
.slip-title {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--color-ink-3);
}
.slip-line {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 4px 0;
  font-size: 13px;
}
.slip-total {
  border-left: 1px solid var(--color-line);
  padding-left: 16px;
}
.slip-total .total-net {
  border-top: 1px solid var(--color-line);
  margin-top: 6px;
  padding-top: 8px;
  font-weight: 700;
}
@media (max-width: 720px) {
  .slip {
    grid-template-columns: 1fr;
  }
  .slip-total {
    border-left: none;
    padding-left: 2px;
  }
}
</style>
