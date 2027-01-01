<script setup lang="ts">
// 项目详情(门户, 只读) — F140 对照 SRC pages/portal/PortalProject.vue (router /portal/projects/:id)
// 只读是刻意的: 项目任何字段都由我方维护, 供应商在这里只关注 计价明细 与 对账, 没有「编辑」。
// 数据纯前端现算, 与列表页同一份推导: 组合=parties 按本供应商过滤;
// 完成量走日报派生(itemDoneDerived = baseDone + 日报累计, 与 ProjItem.done 恒等式同口径);
// 对账=已确认日报 × 执行单价(itemApNow 当前生效价), 只认日报里的量;
// 执行价全脱敏(全 null)时隐藏价格列而不是显示 0 (SRC hasPrice)。
// mock 种子未铺日报行 → 对账页签 mock 轨恒空态, recon 逻辑由单测钉住(同 F136 先例)。
import { computed, onMounted, ref, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import { Search } from 'lucide-vue-next'
import { ensureProjectsBoot, itemDoneDerived, portalReconRows, portalReconTotal, PROJECTS, type PortalReconRow } from '@/data/projects'
import { itemApNow } from '@/biz/pricing'
import { qualityOf } from '@/biz/board'
import { intFmt, money } from '@/utils/format'
import Tabs from '@/components/Tabs.vue'
import OaActiveFilterBar from '@/components/OaActiveFilterBar.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { loadSession } from '../../session'

const route = useRoute()
const session = loadSession()
// 首屏兜一次换水 (API 轨): 登录前模块自发的 bootstrap 多半 401, 这里带会话重试 (列表页同款)
onMounted(() => {
  void ensureProjectsBoot()
})

const p = computed(() => PROJECTS.find((x) => x.id === route.params.id) ?? null)
const party = computed(() => (p.value ? p.value.parties.find((q) => q.sup === session?.sid) ?? null : null))
const mine = computed(() => (p.value ? (p.value.daily ?? []).filter((d) => d.sup === session?.sid) : []))

/** 计价组合行: 列表页与详情页同一份口径 (SRC fillCombos) */
const combos = computed(() => {
  if (!p.value || !party.value) return []
  const done = itemDoneDerived(p.value, party.value)
  return party.value.items.map((i, idx) => ({
    key: i.comboId ? `combo-${i.comboId}` : `${i.type}|${i.unit}|${i.stage}|${idx}`,
    type: i.type,
    unit: i.unit,
    stage: i.stage,
    ap: itemApNow(i),
    done: done[idx] ?? 0,
  }))
})
/** 执行价全脱敏(全 null)时隐藏价格列, 而不是显示 0 (SRC hasPrice) */
const hasPrice = computed(() => combos.value.some((c) => c.ap != null))

const kv = computed(() => {
  if (!p.value) return []
  const st: string | undefined = p.value.state // wire 行可能缺 state, 空值显「—」
  return [
    ['项目编号', p.value.id],
    ['状态', st || '—'],
  ['开始时间', p.value.started || '—'],
  ['计划结束', p.value.deadline || '—'],
  ['我方项目负责人', p.value.pm || '—'],
  ['我已填日报', `${new Set(mine.value.map((d) => d.date)).size} 天`],
    ['我的合格率', qualityOf(mine.value) === '' ? '—' : `${qualityOf(mine.value)}%`],
  ]
})

/* ── 月度对账: 已确认产量 × 执行单价 (SRC reconRows/reconTotal, 纯逻辑在数据层 portalReconRows/Total) ── */
const months = computed(() =>
  [...new Set(mine.value.map((d) => d.date.slice(0, 7)))].filter(Boolean).sort((a, b) => b.localeCompare(a)))
const month = ref('')
// SRC 语义: 手选 > 有产量的最新月 > 当前月
const curMonth = computed(() => month.value || months.value[0] || new Date().toISOString().slice(0, 7))
const recon = computed(() => (p.value && party.value ? portalReconRows(p.value, party.value, curMonth.value) : []))
const total = computed(() => portalReconTotal(recon.value))

const tab = ref(0)
const TABS = ['概览', '我的计价明细', '月度对账']

/* ── 刀3批6 迁 OaTable: 两页签小表列配置化 (详情页不挂视口帽, 批2 personneldetail 先例;
      原无分页迁后带统一分页 20/页; 空态仍是外置分支, OaTable 空态不触发照原);
      执行价全脱敏时价格列整列隐藏 (hasPrice), 列配置随 computed 动态 ── */
interface ComboRow {
  key: string
  type: string
  unit: string
  stage: string
  ap: number | null
  done: number
}

const comboCols = computed<OaCol<ComboRow>[]>(() => [
  { key: 'type', title: '数据类型', filterType: 'enum' },
  { key: 'unit', title: '计价单位', filterType: 'enum' },
  { key: 'stage', title: '验收环节', filterType: 'enum', text: (c) => c.stage || '—', filterValue: (c) => c.stage || '', sortValue: (c) => c.stage || '' },
  ...(hasPrice.value ? [{ key: 'ap', title: '执行单价', num: true, filterType: 'num' as const, text: (c: ComboRow) => (c.ap == null ? '—' : money(c.ap)), filterValue: (c: ComboRow) => c.ap, sortValue: (c: ComboRow) => c.ap }] : []),
  { key: 'done', title: '累计完成量', num: true, strong: true, filterType: 'num', text: (c) => intFmt(c.done), filterValue: (c) => c.done, sortValue: (c) => c.done },
])

const reconCols = computed<OaCol<PortalReconRow>[]>(() => [
  { key: 'type', title: '数据类型', filterType: 'enum' },
  { key: 'unit', title: '单位', filterType: 'enum' },
  { key: 'stage', title: '环节', filterType: 'enum', text: (r) => r.stage || '—', filterValue: (r) => r.stage || '', sortValue: (r) => r.stage || '' },
  { key: 'qty', title: '已确认产量', num: true, filterType: 'num', text: (r) => intFmt(r.qty), filterValue: (r) => r.qty, sortValue: (r) => r.qty },
  ...(hasPrice.value ? [
    { key: 'ap', title: '单价', num: true, filterType: 'num' as const, text: (r: PortalReconRow) => (r.ap == null ? '—' : money(r.ap)), filterValue: (r: PortalReconRow) => r.ap, sortValue: (r: PortalReconRow) => r.ap },
    { key: 'amount', title: '金额', num: true, filterType: 'num' as const, text: (r: PortalReconRow) => (r.amount == null ? '—' : money(r.amount)), filterValue: (r: PortalReconRow) => r.amount, sortValue: (r: PortalReconRow) => r.amount },
  ] : []),
])

const comboBarCols = computed(() => comboCols.value as unknown as OaCol<unknown>[])
const reconBarCols = computed(() => reconCols.value as unknown as OaCol<unknown>[])
const comboTableRef = ref<{ openColFilter?: (key: string, el?: HTMLElement) => void } | null>(null)
const reconTableRef = ref<{ openColFilter?: (key: string, el?: HTMLElement) => void } | null>(null)

const {
  colFilters: comboFilters,
  sort: comboSort,
  filteredRows: filteredCombos,
  conflictCols: comboConflictCols,
  facetLoader: comboFacetLoader,
  hasActiveColFilters: hasActiveComboFilters,
  filterEpoch: comboFilterEpoch,
  clearColFilters: clearComboFilters,
} = useTableHeaderFilter(() => combos.value, () => comboCols.value)

const {
  colFilters: reconFilters,
  sort: reconSort,
  filteredRows: filteredRecon,
  conflictCols: reconConflictCols,
  facetLoader: reconFacetLoader,
  hasActiveColFilters: hasActiveReconFilters,
  filterEpoch: reconFilterEpoch,
  clearColFilters: clearReconFilters,
} = useTableHeaderFilter(() => recon.value, () => reconCols.value, {
  topFilterKey: () => curMonth.value,
})

const filteredReconTotal = computed(() => portalReconTotal(filteredRecon.value))

// 统一分页档位 (原无分页, 刀3批6 既定口径 20/页)
const comboPage = shallowRef(1)
const comboPageSize = shallowRef(20)
const reconPage = shallowRef(1)
const reconPageSize = shallowRef(20)
</script>

<template>
  <div class="page-bounded">
    <!-- L24 换水失败显式化: 必须在「没找到」空态之前 —— 换水失败时 PROJECTS 空, 不挂条的话
         失败会被下面的空态卡吞成「没找到这个项目」假象 (suppliers 域警示条在壳上) -->
    <DataLoadBanner
      tag="projects"
      :retry="() => void ensureProjectsBoot()"
    />
    <!-- 没找到: 不在名单 / 已结束 (SRC EmptyState) -->
    <div
      v-if="!p"
      class="card"
    >
      <div class="grid justify-items-center px-6 py-12 text-center">
        <div class="grid h-11 w-11 place-items-center rounded-[12px] bg-accent-soft text-accent">
          <Search class="h-5 w-5" />
        </div>
        <div class="mt-3 text-[13.5px] font-semibold text-ink">
          没找到这个项目
        </div>
        <div class="mt-1 max-w-[40ch] text-[12.5px] leading-[1.7] text-ink-3">
          它可能已经结束，或者你已不在这个项目的供应商名单里
        </div>
      </div>
    </div>
    <template v-else>
      <h1 class="text-[22px] font-bold tracking-[-.02em] text-ink">
        {{ p.name }}
      </h1>
      <p class="mt-1 text-[13px] text-ink-3">
        {{ p.id }} · {{ p.state }} · 只读 —— 项目信息由我方维护，你在这里只需要关注计价明细与产量
      </p>

      <div class="mb-4 mt-5">
        <Tabs
          v-model="tab"
          :tabs="TABS"
        />
      </div>

      <!-- 概览 -->
      <section
        v-if="tab === 0"
        class="card p-[18px]"
      >
        <div class="kv">
          <div
            v-for="it in kv"
            :key="it[0]"
            class="kv-item"
            :class="{ wide: (it[1] ?? '').length > 24 }"
          >
            <div class="kv-k">
              {{ it[0] }}
            </div>
            <div class="kv-v">
              {{ it[1] }}
            </div>
          </div>
        </div>
      </section>

      <!-- 我的计价明细 -->
      <section
        v-else-if="tab === 1"
        class="card"
      >
        <div class="border-b border-line px-[18px] py-[14px]">
          <div class="text-[14px] font-semibold text-ink">
            我的计价明细
          </div>
          <div class="mt-0.5 text-[12.5px] text-ink-3">
            这就是你能填报、能结算的全部组合 —— 填报下拉里的选项与这张表一字不差
          </div>
        </div>
        <div
          v-if="!combos.length"
          class="grid justify-items-center px-6 py-12 text-center"
        >
          <div class="mt-3 text-[13.5px] font-semibold text-ink">
            还没有你的计价明细
          </div>
          <div class="mt-1 max-w-[40ch] text-[12.5px] leading-[1.7] text-ink-3">
            计价由我方商务在项目里配置，配好之前你无法填报产量
          </div>
        </div>
        <template v-else>
          <div
            v-if="hasActiveComboFilters"
            class="border-b border-line px-[18px] py-2"
          >
            <OaActiveFilterBar
              :cols="comboBarCols"
              :col-filters="comboFilters"
              :conflict-cols="comboConflictCols"
              @open="(k, el) => comboTableRef?.openColFilter?.(k, el)"
              @remove="(k) => { const next = { ...comboFilters }; delete next[k]; comboFilters = next }"
              @clear-all="clearComboFilters"
            />
          </div>
          <OaTable
            ref="comboTableRef"
            v-model:col-filters="comboFilters"
            v-model:sort="comboSort"
            v-model:page="comboPage"
            v-model:page-size="comboPageSize"
            header-filter
            :cols="comboCols"
            :rows="filteredCombos"
            :facet-loader="comboFacetLoader"
            :conflict-cols="comboConflictCols"
            :filter-epoch="comboFilterEpoch"
            :has-active-filter="hasActiveComboFilters"
            :row-key="(c: ComboRow) => c.key"
            empty-text="没有符合条件的计价明细"
            @clear-all="clearComboFilters"
          />
        </template>
      </section>

      <!-- 月度对账 -->
      <section
        v-else
        class="card"
      >
        <div class="flex items-start justify-between border-b border-line px-[18px] py-[14px]">
          <div>
            <div class="text-[14px] font-semibold text-ink">
              月度对账
            </div>
            <div class="mt-0.5 text-[12.5px] text-ink-3">
              已确认产量 × 执行单价 · 只认我方已确认的量，还在待确认的草稿不进这张表
            </div>
          </div>
          <OaSelect
            v-if="months.length"
            v-model="month"
            class="shrink-0"
            :placeholder="months[0]"
            :options="months"
          />
        </div>
        <div
          v-if="!recon.length"
          class="grid justify-items-center px-6 py-12 text-center"
        >
          <div class="mt-3 text-[13.5px] font-semibold text-ink">
            {{ curMonth }} 没有已确认的产量
          </div>
          <div class="mt-1 max-w-[40ch] text-[12.5px] leading-[1.7] text-ink-3">
            你提交的日报要等我方项目负责人确认后才会进对账
          </div>
        </div>
        <template v-else>
          <div
            v-if="hasActiveReconFilters"
            class="border-b border-line px-[18px] py-2"
          >
            <OaActiveFilterBar
              :cols="reconBarCols"
              :col-filters="reconFilters"
              :conflict-cols="reconConflictCols"
              @open="(k, el) => reconTableRef?.openColFilter?.(k, el)"
              @remove="(k) => { const next = { ...reconFilters }; delete next[k]; reconFilters = next }"
              @clear-all="clearReconFilters"
            />
          </div>
          <OaTable
            ref="reconTableRef"
            v-model:col-filters="reconFilters"
            v-model:sort="reconSort"
            v-model:page="reconPage"
            v-model:page-size="reconPageSize"
            header-filter
            :cols="reconCols"
            :rows="filteredRecon"
            :facet-loader="reconFacetLoader"
            :conflict-cols="reconConflictCols"
            :filter-epoch="reconFilterEpoch"
            :has-active-filter="hasActiveReconFilters"
            :row-key="(r: PortalReconRow) => r.key"
            empty-text="没有符合条件的对账记录"
            @clear-all="clearReconFilters"
          />
          <div class="px-[18px] pb-4 pt-3 text-[12.5px]">
            <span
              v-if="total == null || filteredReconTotal == null"
              class="text-ink-3"
            >有计价档没有单价，合计算不出来 —— 一个少算了一档的总数比没有总数更糟</span>
            <span v-else>合计 <b class="text-ink">{{ money(filteredReconTotal) }}</b> 元（含税与奖惩以结算申请为准）</span>
          </div>
        </template>
      </section>
    </template>
  </div>
</template>
