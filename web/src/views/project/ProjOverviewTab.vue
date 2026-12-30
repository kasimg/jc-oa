<script setup lang="ts">
// 项目详情 · 概览签 (样式统一刀3 概览=看板): KpiStrip 数字行 (完成三项带 ↗ 下钻, 毛利带色档)
// + PaneRow split [按单位完成率图表卡 ↦ 信息卡]。今日日报不在此签 —— 归「日报」签顶部 (摘要由页面算好传入)。
// 只读数据吃 props (基础信息 kv 键序/fallback 文案单源在父页), 跳签/开抽屉只 emit 回父页。
import { computed, onMounted } from 'vue'
import ChartCard from '@/components/ChartCard.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ColChart from '@/components/ColChart.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import KvSection from '@/components/KvSection.vue'
import type { KvItem } from '@/components/KvSection.vue'
import PaneRow from '@/components/PaneRow.vue'
import ProjForecastPanel from '@/components/ProjForecastPanel.vue'
import ProjInquiriesTab from '@/views/project/ProjInquiriesTab.vue'
import type { PaneJump } from '@/composables/usePaneJump'
import type { BucketRow } from '@/biz/chart'
import { projectDoneByUnit, projectEst } from '@/biz/pricing'
import { PROJ_HIDDEN_FIELDS, type Project } from '@/data/projects'
import { ensureSettleUnifiedBoot, projectUnifiedStats } from '@/data/settleUnified'
import { bootErrorText } from '@/data/helpers'
import { toast } from '@/stores/toast'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { intFmt, money } from '@/utils/format'

const props = defineProps<{
  project: Project
  /** 基础信息键值行 (键序/fallback 文案单源在父页) */
  baseKv: KvItem[]
  /** 已付(现金) 摘要: 明细抽屉住父页 */
  paidCount: number
  paidCash: number
}>()

defineEmits<{ pick: [jump: PaneJump]; paid: [] }>()

// 收支口径改吃项目月度对账台账 (GET /api/reconcileLedger 单源; 客户侧字段由服务端按角色脱敏)
function reloadUnified(): void {
  void ensureSettleUnifiedBoot().catch((e: unknown) => { toast(bootErrorText(e), 'err') })
}
onMounted(reloadUnified)
// KeepAlive 露面重拉 (红线 §1.3): 上一次拉完后 ensureSettleUnifiedBoot 再调即真重拉; 首挂与 onMounted 同飞不双发
useKeepAliveRefresh(reloadUnified)

// —— 执行完成量按单位分列 (不混加不同单位); 客户预估量按客户计价行只计一次 ——
const unitRows = computed<BucketRow[]>(() => projectDoneByUnit(props.project).map((r) => ({ label: r.unit, value: r.done, note: `${r.done}` })))
const unitDoneText = computed(() => (unitRows.value.length ? unitRows.value.map((r) => `${r.label} ${r.note}`).join(' · ') : '—'))

// —— 收支: 统一口径 (项目应收/供应商应付/待结算/其他应付/项目应付/双侧差额/项目结余) ——
const unified = computed(() => projectUnifiedStats(props.project.id))
// 字段 ACL (P3): 钩子壳 hiddenColumns 裁掉的键整行/整项不渲染
const hiddenFin = computed(() => new Set(PROJ_HIDDEN_FIELDS[props.project.id] ?? []))
const showAr = computed(() => !hiddenFin.value.has('ar'))
const showAp = computed(() => !hiddenFin.value.has('ap'))

// —— 数字行: 客户预估量 + 分单位执行完成量 (无完成率) ——
const kpi = computed<KpiStripItem[]>(() => [
  { label: '客户预估量', value: intFmt(projectEst(props.project)), jump: { pane: 'pricing' } },
  { label: '执行完成量（分单位）', value: unitDoneText.value, jump: { pane: 'daily' } },
])

// —— 收支信息卡: 直接摆 KvSection (kv-grid-b6 样板位钉「基础信息一节 11 格一网格」, 不拆节) ——
// KvGrid 的 sections 分支不透传具名插槽, 标签 chips 与「已付明细」入口都要插槽,
// 故按 KvSection「可单独用于信息段」的口径同构使用 ——
const finKv = computed<KvItem[]>(() => {
  const u = unified.value
  const rows: KvItem[] = []
  if (showAr.value) {
    rows.push({ k: '项目应收', v: !u.customerEntered ? '未结算' : u.receivable === null ? '—' : money(u.receivable) })
  }
  if (showAp.value) {
    rows.push({ k: '供应商应付', v: money(u.supplierPayable) })
    rows.push({ k: '待结算金额', v: money(u.pendingTotal) })
    rows.push({ k: '其他应付', v: money(u.otherPayable) })
    rows.push({ k: '项目应付', v: money(u.payable) })
    rows.push({ k: '内部基地成本', v: money(u.internalBaseCost) })
  }
  if (showAr.value && showAp.value) {
    rows.push({ k: '双侧结算差额', v: u.dualDiff === null ? '—' : money(u.dualDiff) })
    rows.push({ k: '项目结余', v: u.balance === null ? '—' : money(u.balance) })
  }
  rows.push({ k: '已付（现金）', v: '', slot: 'paid' })
  return rows
})
</script>

<template>
  <div class="space-y-4">
    <DataLoadBanner
      tag="settleUnified"
      :retry="reloadUnified"
    />
    <PaneRow>
      <KpiStrip
        :items="kpi"
        @pick="$emit('pick', $event)"
      />
    </PaneRow>

    <PaneRow template="split">
      <ChartCard
        title="按单位执行完成量"
        note="分单位显示，不混加不同单位"
      >
        <ColChart
          :rows="unitRows"
          empty="这个项目还没有执行完成量"
        />
      </ChartCard>

      <div class="card card-pad grid gap-3.5">
        <KvSection
          title="基础信息"
          :items="baseKv"
        >
          <template #tags>
            <template v-if="project.tags.length">
              <span
                v-for="t in project.tags"
                :key="t"
                class="tag-chip"
              >{{ t }}</span>
            </template>
            <template v-else>
              未打标签（非必填）
            </template>
          </template>
        </KvSection>
        <KvSection
          title="收支"
          :items="finKv"
        >
          <template #paid>
            <button
              type="button"
              class="inline-flex cursor-pointer items-center gap-1 border-0 bg-transparent p-0 text-[13px] font-semibold text-accent hover:underline"
              @click="$emit('paid')"
            >
              {{ money(paidCash) }}
              <span class="rounded-[5px] bg-panel-2 px-1.5 text-[11px] font-normal text-ink-3">{{ paidCount }} 单</span>
            </button>
          </template>
        </KvSection>
      </div>
    </PaneRow>

    <!-- 全期预估与经营核算 (ticket 07): 全期预计收支/偏差/核算状态; 收入侧按字段脱敏隐藏 -->
    <PaneRow>
      <ProjForecastPanel :project-code="project.id" />
    </PaneRow>

    <!-- 询报价 (ticket 03): 项目立项前的询报价记录与计价条件可追溯 -->
    <PaneRow>
      <ProjInquiriesTab :project-code="project.id" />
    </PaneRow>
  </div>
</template>
