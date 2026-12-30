<script setup lang="ts">
// 结算申请·单供应商块 (2026-12-21 批次抽屉刀): 自 SettleDetailModal 抽出 —— KvGrid 三节 + 结算明细
// OaTable + 审批节点时间轴 + 已回退意见; 块头 = 供应商名 / 单号 / 状态徽标 / 待供应商确认时的确认徽标。
// 块内不放动作按钮 (整批动作归抽屉页脚); 默认槽给调用方挂抽屉级内容 (门户附件原序占位)。
import { computed, shallowRef, watch } from 'vue'
import { AlertTriangle } from 'lucide-vue-next'
import ApprovalFlow from '@/components/ApprovalFlow.vue'
import KvGrid from '@/components/KvGrid.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { PROJECTS, projBizOwners } from '@/data/projects'
import {
  applyBonus,
  applyFlow,
  applyNetAmount,
  applyPendingAfter,
  applyScaled,
  applyTone,
  applyTotal,
  byUnit,
  lineBonus,
  lineCalcSummary,
  lineCalcTip,
  lineCoef,
  lineEff,
  lineListPrice,
  lineTotal,
  payNodeText,
  splitBatch,
  unitText,
} from '@/biz/settle'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { PORTAL_APPLY_STATES, applyPortalBillLine, applyPortalFlow, applyPortalStatus, applyPortalTone } from '@/biz/settlePortal'
import { payerFull, SETTLE_BILLS, projName } from '@/data/settles'
import type { SettleApply } from '@/data/settles'
import { approverPersons, supplierPersons } from '@/biz/people'
import { money, todayText } from '@/utils/format'
import { decText } from '@/biz/decimal'

const props = withDefaults(defineProps<{
  apply: SettleApply
  /** 门户形态不渲染块头 (只保留既有 kv / 明细 / 审批节点) */
  showHead?: boolean
  /** 主站形态块内不渲染审批节点/回退意见（整批时间轴在抽屉底部唯一一张卡）；门户不传，保持原样 */
  showFlow?: boolean
  /** 门户形态: 词面走 settlePortal (kv 当前状态/结算单行/单节点/回退横幅), 隐商务负责人 */
  portal?: boolean
}>(), { showHead: true, showFlow: true, portal: false })

const a = computed(() => props.apply)
const portalStatus = computed(() => applyPortalStatus(a.value))
/** 五态词面取 settlePortal 单源（A8 禁状态比较散字面量） */
const PORTAL_DONE = PORTAL_APPLY_STATES[3]
const PORTAL_RETURNED = PORTAL_APPLY_STATES[4]
const proj = computed(() => PROJECTS.find((p) => p.id === a.value.proj) ?? null)
/** kv 区 = KvGrid V2 分节: 行序照 SRC ApplyDetail.vue:44-62 逐条抄, 申请单号/结算数量/打款公司/奖惩/当前节点
 *  是从列表挪进来的（0924-01），从列表点进来要找的就是它们，所以排在最前面 */
const rest = computed(() => applyPendingAfter(a.value).map((n) => n.n).join(' → '))
const batch = computed(() => splitBatch(applyTotal(a.value), a.value.way, a.value.payMonth, todayText()))
const detailSections = computed<KvSectionData[]>(() => {
  const x = a.value
  const biz = projBizOwners(proj.value).join('、')
  const bonus = applyBonus(x)
  const p = props.portal
  const stateItem = p
    ? { k: '当前状态', v: portalStatus.value }
    : { k: '当前节点', v: x.state + (rest.value ? `（后续：${rest.value}）` : '') }
  const billItem = p
    ? (portalStatus.value === PORTAL_DONE ? [{ k: '结算单', v: applyPortalBillLine({ id: x.id }, SETTLE_BILLS) }] : [])
    : (x.state === APPLY_STATES.done ? [{ k: '结算单', v: payNodeText(SETTLE_BILLS, x) }] : [])
  return [
    {
      title: '申请信息',
      items: [
        { k: '申请单号', v: x.id + (x.ver > 1 ? ` · v${x.ver}` : '') },
        stateItem,
        ...billItem,
        { k: '项目', v: projName(x.proj) || x.proj },
        { k: '供应商', v: x.supplierName || x.sup },
        { k: '结算周期', v: x.month },
      ],
    },
    {
      title: '付款信息',
      items: [
        { k: '付款方式', v: x.way || '—' },
        { k: '付款月份', v: `${x.payMonth} · ${batch.value.note}` },
        { k: '打款公司', v: x.payer ? `${x.payer} · ${payerFull(x.payer)}` : '—' },
        { k: '发起人', v: x.pm || '—' },
        ...(p ? [] : [{ k: '商务负责人', v: biz || '未指定（商务审批无人可批，请到项目信息里指定）' }]),
        { k: '发起时间', v: x.at || '—' },
      ],
    },
    {
      title: '金额与数量',
      items: [
        { k: '结算金额', v: `${money(applyNetAmount(x))} 元` },
        { k: '奖惩金额', v: `${bonus > 0 ? '+' : ''}${money(bonus)} 元` },
        { k: '金额合计', v: `${money(applyTotal(x))} 元（= 结算金额 × 系数 + 奖惩）` },
        { k: '结算数量（按单位）', v: unitText(byUnit(x.lines.map((l) => [l.unit, l.qty] as [string, number]))) },
        { k: '版本', v: `v${x.ver || 1}` },
      ],
    },
  ]
})

/** 时间线单源：主站五节点 + 已结算只读付款格；门户单节点「供应商确认」 */
const flow = computed(() => (props.portal
  ? applyPortalFlow(a.value)
  : applyFlow(a.value, SETTLE_BILLS, {
      bizOwners: projBizOwners(proj.value),
      finance: approverPersons('finance'),
      gm: approverPersons('gm'),
      supplier: supplierPersons(a.value.sup),
    })))

const sumAmount = computed(() => applyNetAmount(a.value))
const sumScaled = computed(() => applyScaled(a.value))
const sumBonus = computed(() => applyBonus(a.value))
/** 「已改价」配置价只读申请落库快照 (list_price), 缺失不以现价冒充 */
function listPrice(l: SettleApply['lines'][number]): string {
  const v = lineListPrice(l)
  return v === null ? '' : money(v)
}

type SettleLine = SettleApply['lines'][number]
const linePage = shallowRef(1)
const linePageSize = shallowRef(20)
watch(a, () => { linePage.value = 1 })
const lineCols: OaCol<SettleLine>[] = [
  { key: 'type', title: '数据类型', strong: true, text: (l) => l.type },
  { key: 'unit', title: '结算单位', width: 'w-[90px]', text: (l) => l.unit },
  { key: 'stage', title: '执行环节', width: 'w-[100px]', tdClass: 'whitespace-nowrap', text: (l) => l.stage || '—' },
  { key: 'queue', title: '队列', width: 'w-[90px]', tdClass: 'whitespace-nowrap', text: (l) => l.queue || '—' },
  { key: 'pricingRemark', title: '计价备注', width: 'w-[140px]', tdClass: 'max-w-[170px] truncate', tip: (l) => l.pricingRemark ?? '', text: (l) => l.pricingRemark || '—' },
  { key: 'qty', title: '结算数量', num: true, width: 'w-[100px]', text: (l) => decText(l.qty) },
  { key: 'price', title: '定价（含税）', num: true, width: 'w-[110px]' },
  { key: 'eff', title: '结算金额', num: true, width: 'w-[120px]' },
  { key: 'coef', title: '系数', num: true, width: 'w-[70px]', text: (l) => `${lineCoef(l)}%` },
  { key: 'bonus', title: '奖惩金额', num: true, width: 'w-[110px]' },
  { key: 'total', title: '小计', num: true, width: 'w-[120px]', strong: true },
  { key: 'note', title: '备注', tdClass: 'max-w-[200px] truncate text-[12px] text-ink-3', tip: (l) => l.note, text: (l) => l.note || '—' },
]
</script>

<template>
  <div class="card p-[18px]">
    <div
      v-if="showHead"
      class="mb-3 flex flex-wrap items-center gap-2"
    >
      <span class="text-[13.5px] font-bold text-ink">{{ a.supplierName || a.sup }}</span>
      <span class="text-[12.5px] text-ink-3">{{ a.id }}</span>
      <span
        class="badge"
        :class="portal ? applyPortalTone(portalStatus) : applyTone(a.state)"
      >{{ portal ? portalStatus : a.state }}</span>
      <template v-if="!portal && a.state === APPLY_STATES.sup">
        <span
          v-if="a.supplierConfirmed"
          class="badge up"
        >已确认</span>
        <span
          v-else
          class="badge warn"
        >待确认</span>
      </template>
    </div>

    <div class="space-y-4">
      <KvGrid :sections="detailSections" />

      <div>
        <div class="mb-2 text-[13.5px] font-bold text-ink">
          结算明细
        </div>
        <OaTable
          v-model:page="linePage"
          v-model:page-size="linePageSize"
          :cap="false"
          :cols="lineCols"
          :rows="a.lines"
        >
          <template #cell-price="{ row }">
            {{ row.price === '' ? '—' : decText(row.price) }}
            <div
              v-if="row.priceEdited"
              v-oa-tip="'发起人手动改过定价，与计价配置里该结算周期的执行价不同'"
              class="mt-[2px] text-[11.5px] font-normal text-ink-3"
            >
              已改价<template v-if="listPrice(row)">
                （配置价 {{ decText(listPrice(row)) }}）
              </template>
            </div>
          </template>
          <template #cell-eff="{ row }">
            {{ money(lineEff(row)) }}
            <div
              v-if="row.amountEdited"
              class="mt-[2px] text-[11.5px] font-normal text-ink-3"
            >
              手动覆盖
            </div>
          </template>
          <template #cell-bonus="{ row }">
            <span
              :class="lineBonus(row) < 0 ? 'text-down' : ''"
            >{{ lineBonus(row) ? `${lineBonus(row) > 0 ? '+' : ''}${money(lineBonus(row))}` : '—' }}</span>
          </template>
          <template #cell-total="{ row }">
            {{ money(lineTotal(row)) }}
            <div
              v-if="row.calc"
              v-oa-tip="lineCalcTip(row)"
              class="mt-[2px] text-[11.5px] font-normal text-ink-3"
            >
              {{ lineCalcSummary(row) }}
            </div>
          </template>
          <template #foot>
            <tr class="border-t-2 border-line">
              <td
                colspan="6"
                class="font-bold text-ink"
              >
                合计
              </td>
              <td />
              <td class="num font-semibold text-ink">
                {{ money(sumAmount) }}
              </td>
              <td class="num text-[12px] font-normal text-ink-3">
                × 后 {{ money(sumScaled) }}
              </td>
              <td class="num font-semibold text-ink">
                {{ sumBonus > 0 ? '+' : '' }}{{ money(sumBonus) }}
              </td>
              <td class="num font-bold text-ink">
                {{ money(applyTotal(a)) }}
              </td>
              <td />
            </tr>
          </template>
        </OaTable>
      </div>

      <slot />

      <div
        v-if="showFlow"
        class="border-t border-line pt-4"
      >
        <div class="mb-2 text-[13.5px] font-bold text-ink">
          审批节点
        </div>
        <ApprovalFlow :flow="flow" />
        <div
          v-if="portal ? portalStatus === PORTAL_RETURNED : a.state === APPLY_STATES.returned"
          class="mt-3 flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[13px] leading-[1.7] text-ink"
        >
          <AlertTriangle class="mt-[3px] h-[16px] w-[16px] shrink-0 text-warn" />
          <div>{{ portal ? '已退回我方发起人' : '已回退到发起人' }}。意见：{{ a.note || '—' }}</div>
        </div>
      </div>
    </div>
  </div>
</template>
