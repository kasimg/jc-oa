<script setup lang="ts">
// 供应商与量页签 — 对照 docs/sync/diff-R12-project-domain.md §1.6 (F73, 0924-01 起)
// 表加分页 (SRC DataTable page-size 10) + 搜索 (search-keys=['sup'] 即只搜供应商名); 供应商格副行「本月已收到 N 条结算申请」(biz/settle supMonthApplies);
// 填日报按钮已删 —— 日报不再按供应商分开填, 统一在「日报」页签填当天总量; 催办改弹窗, 行尾钮 title 回显上次催办
// 2026-11-18 刀2c: 卡头退役 —— 标题删 (页签标题已带「供应商与量」单源), 「新增供应商」经 defineExpose 把手
// 进父页页头, 手写搜索/计数删 (归 ListPane 筛选签与分页条单源), 自绘 #empty 壳删 (留标准空态词面)。
import { computed, shallowRef } from 'vue'
import {
  applyTone,
  supMonthApplies,
} from '@/biz/settle';
import { APPLY_STATES } from '@/biz/state-texts.gen';
import { SETTLE_APPLIES, supName } from '@/data/settles'
import { settleBlockedTitle } from '@/data/suppliers'
import { todayText } from '@/utils/format'
import type { Project, ProjUrge } from '@/data/projects'
import ListPane from '@/components/ListPane.vue'
import ProjRemoveSupplierDrawer from '@/components/ProjRemoveSupplierDrawer.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const props = defineProps<{ project: Project }>()
const auth = useAuthStore() // P2 按钮闸: party-add/urge=project.party, pricing-save=project.price, /settle/create=settle.apply

/** byState 去掉 done (已完成不挂徽标): 行级派生收进 rows 算一次, 模板不再过滤 */
const rows = computed<PartyRow[]>(() => {
  const month = todayText().slice(0, 7)
  return props.project.parties.map((q) => {
    const stat = supMonthApplies(SETTLE_APPLIES, props.project.id, q.sup, month)
    return {
      sup: q.sup,
      stat,
      pendingByState: stat.byState.filter((y) => y.state !== APPLY_STATES.done),
    }
  })
})
/** 搜索命中供应商名 (SRC DataTable :search-keys="['sup']", 行里 sup 已是显示名) */
const kw = shallowRef('')
const shown = computed(() => {
  const k = kw.value.trim().toLowerCase()
  return k ? rows.value.filter((r) => supName(r.sup).toLowerCase().includes(k)) : rows.value
})

const page = shallowRef(1)
const pageSize = shallowRef(20)

// ──── 列表 (OaTable 刀3批1: 行按钮三钮按权限点条件出列, 原蓝钮 sm 形态不变) ────
const emit = defineEmits<{ add: [], urge: [supId: string], pricing: [supId: string], settle: [supId: string], saved: [] }>()
const removeOpen = shallowRef(false)
const removeSup = shallowRef('')

/** 面板动作把手 (卡头退役, 刀2c): 「新增供应商」钮住父页页头, 本面板只转发现有 add 事件
 *  (新增弹窗与 requirePricing 闸都留父页, 逻辑不动) */
export interface ProjPartiesHandle { addSupplier(): void }
function addSupplier(): void {
  emit('add')
}
defineExpose<ProjPartiesHandle>({ addSupplier })

interface PartyRow {
  sup: string, stat: ReturnType<typeof supMonthApplies>,
  pendingByState: { state: string, n: number }[]
}

const partyCols: OaCol<PartyRow>[] = [
  { key: 'sup', title: '供应商', strong: true, filterType: 'text', filterValue: (r) => supName(r.sup), sortValue: (r) => supName(r.sup) },
  // 各单位完成量 / 完成量合计 / 应付 三列已退役 (2026-11-11): 日报汇总单轨后新行 sup 恒 __ALL__,
  // 按 sup 过滤的 done 派生不再进数 —— 三列是死数; 结算金额真值看行内结算统计副行与结算页项目月报
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    actsMax: 4,
    acts: (r): OaRowAct[] => [
      ...(auth.hasPoint(PT['settle.apply'])
        ? ([{ k: 'settle', t: '发起结算', icon: 'banknote', disabled: !!settleBlockedTitle(r.sup), title: settleBlockedTitle(r.sup) || undefined }] as OaRowAct[])
        : []),
      ...(auth.hasPoint(PT['project.party'])
        ? ([{ k: 'urge', t: '催办', icon: 'bell', title: urgeTitle(r.sup) }] as OaRowAct[])
        : []),
      ...(auth.hasPoint(PT['project.price']) ? ([{ k: 'pricing', t: '计价明细', icon: 'list' }] as OaRowAct[]) : []),
      ...(auth.hasPoint(PT['project.price'])
        ? ([{ k: 'remove', t: '移除供应商', icon: 'trash', danger: true }] as OaRowAct[])
        : []),
    ],
  },
]

/** 催办钮悬浮: 有催办回显时间, 无则纯通知说明 (原 :title 三元) */
function urgeTitle(sup: string): string {
  const u = lastUrge(sup)
  return u ? `上次催办：${u.at}` : '纯通知，不改变任何流程状态'
}

function onPartyAct(row: PartyRow, key: string): void {
  if (key === 'settle') emit('settle', row.sup)
  else if (key === 'urge') emit('urge', row.sup)
  else if (key === 'pricing') emit('pricing', row.sup)
  else if (key === 'remove') {
    removeSup.value = row.sup
    removeOpen.value = true
  }
}

/** 本仓徽标色 = 令牌类名直挂; mute(草稿) 在本仓样式里就是素色 badge */
function toneCls(st: string): string {
  const t = applyTone(st)
  return t === 'mute' ? '' : t
}
/** 该供应商最近一次催办 —— urges 新行在前, find 即最新 */
function lastUrge(sup: string): ProjUrge | null {
  return (props.project.urges ?? []).find((u) => u.sup === sup) ?? null
}
</script>
<template>
  <!-- 一卡两段 (ListPane, 刀2c): 关键字筛选签 + 表格同卡; 计数归分页条单源 -->
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:search="kw"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      search-enabled
      search-placeholder="搜索供应商…"
      :cols="partyCols"
      :rows="shown"
      :row-key="(r: PartyRow) => r.sup"
      empty-text="还没有供应商"
      @act="onPartyAct"
    >
      <!-- 供应商列: bold 主名 + 本月结算申请统计副行 (原形态) -->
      <template #cell-sup="{ row }">
        {{ supName(row.sup) }}
        <div class="mt-0.5 text-[12px] font-normal text-ink-3">
          <template v-if="row.stat.total">
            本月已收到 <b>{{ row.stat.total }}</b> 条结算申请，<b>{{ row.stat.passed }}</b> 条已通过
            <span
              v-for="x in row.pendingByState"
              :key="x.state"
              class="badge plain ml-1"
              :class="toneCls(x.state)"
            >{{ x.state }} {{ x.n }}</span>
          </template>
          <template v-else>
            本月还没有收到结算申请
          </template>
        </div>
      </template>
    </ListPane>
    <ProjRemoveSupplierDrawer
      v-model:open="removeOpen"
      :project="project"
      :sup-id="removeSup"
      @saved="emit('saved')"
    />
  </div>
</template>
