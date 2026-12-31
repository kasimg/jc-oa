<script setup lang="ts">
// 会计科目 /acctsubject —— 原站同步 F98（diff-R15 §6），页面结构逐块照 SRC web/src/pages/AcctSubjects.vue
// 只读页：SRC 的注释写得很直白 —— 改映射会改变所有后续凭证的走向，那要有留痕的入口，不该混在浏览表里顺手点掉。
// 数据单源 src/data/acct.ts（上线线 L19 起双轨: 真轨换水 GET /acct/subjects 的 subjects/expMaps，
// 域开关 domainOn('acct')；L23 起真轨初始空、失败挂 DataLoadBanner 警示不回落种子；mock 轨零网络种子照旧）。
// 刀3批4 迁 OaTable: 科目表是「父行高亮 + 叶子前缀」两层树表 (照刀2 批1 职位类别 cell-catName 槽先例走
// cell-name 槽), 父行 bg-panel-2 走 rowClass; 两表均原无分页迁后带统一分页
import { computed, ref, shallowRef } from 'vue'
import { Download } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { ACCT_EXP_MAPS, ACCT_SUBJECTS, acctSubjectNames, acctSubjectRows, acctSubjectsCsv, ensureAcct, refreshAcct } from '@/data/acct'
import type { AcctSubjectSeed, AcctExpMapSeed } from '@/data/acct'
import { toast } from '@/stores/toast'
import { downloadCsv } from '@/utils/csv'

const TABS = [
  { key: 'subjects', label: '科目表' },
  { key: 'expmaps', label: '细目映射' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = shallowRef<TabKey>('subjects')

// leaf 取编码树推导值（种子声明值不参与渲染，见 acct.ts 头注）
const rows = computed(() => acctSubjectRows(ACCT_SUBJECTS))
const names = computed(() => acctSubjectNames(rows.value))
const maps = ACCT_EXP_MAPS

// 极简顶栏搜索 + 表头合并排序筛选
const subjectKeyword = ref('')
const mapKeyword = ref('')
const subjectBase = computed(() => {
  const q = subjectKeyword.value.trim().toLowerCase()
  if (!q) return rows.value
  return rows.value.filter((s) =>
    [s.code, s.name, s.note].some((v) => String(v ?? '').toLowerCase().includes(q)))
})
const mapBase = computed(() => {
  const q = mapKeyword.value.trim().toLowerCase()
  if (!q) return maps
  return maps.filter((m) =>
    [m.node, m.debit, m.credit, m.note].some((v) => String(v ?? '').toLowerCase().includes(q)))
})

// 原无分页迁后带统一分页 (两签各持一对)
const subjectPage = shallowRef(1)
const subjectPageSize = shallowRef(20)
const mapPage = shallowRef(1)
const mapPageSize = shallowRef(20)

/** 6 列科目表 (ADR 0018 表头合并排序筛选): 树形层级 = 父行高亮 + 叶子前缀; aux 多值拆分 */
const subjectCols: OaCol<AcctSubjectSeed>[] = [
  { key: 'code', title: '编码', filterType: 'text', tdClass: 'font-mono text-[12.5px]' },
  { key: 'name', title: '名称', filterType: 'text' },
  { key: 'cat', title: '类别', filterType: 'enum' },
  { key: 'dir', title: '余额方向', filterType: 'enum' },
  { key: 'aux', title: '辅助核算', filterType: 'multi', filterValues: (s) => s.aux ?? [] },
  { key: 'note', title: '备注', filterType: 'text', filterValue: (s) => s.note || '' },
]

/** 4 列细目映射 (ADR 0018 表头合并排序筛选): 借/贷科目混合格与 ⚠ 说明格走 cell 槽 */
const mapCols: OaCol<AcctExpMapSeed>[] = [
  { key: 'node', title: '支出细目', filterType: 'text', tdClass: 'font-mono text-[12.5px]' },
  { key: 'debit', title: '借方科目', filterType: 'text', filterValue: (m) => (m.debit ? `${m.debit} ${subjectName(m.debit)}` : '') },
  { key: 'credit', title: '贷方科目', filterType: 'text', filterValue: (m) => (m.credit ? `${m.credit} ${subjectName(m.credit)}` : '') },
  { key: 'note', title: '说明', filterType: 'text', filterValue: (m) => m.warn || m.note || '' },
]

const subjectHF = useTableHeaderFilter(() => subjectBase.value, () => subjectCols, {
  topFilterKey: () => [subjectKeyword.value, rows.value.length],
})
const mapHF = useTableHeaderFilter(() => mapBase.value, () => mapCols, {
  topFilterKey: () => [mapKeyword.value, maps.length],
})

function resetSubjectFilters(): void {
  subjectKeyword.value = ''
  subjectHF.clearColFilters()
}
function resetMapFilters(): void {
  mapKeyword.value = ''
  mapHF.clearColFilters()
}

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): refreshAcct 清单飞槽真发 GET,
// 科目/细目映射两键露面见最新; 原首屏兜底挪进 activated (首启不双请求), 失败静默走 BOOT_ERRORS
useKeepAliveRefresh(() => void refreshAcct())

function subjectName(code: string): string {
  return names.value[code] || ''
}

function exportSubjects(): void {
  downloadCsv('会计科目表.csv', acctSubjectsCsv(rows.value))
  toast('已导出 会计科目表.csv')
}

useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'acct-export', label: '导出科目表', icon: Download, onClick: exportSubjects },
]))

const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => TABS.map((t) => ({
  name: `acctsubject:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))

useFilterRail(computed<FilterRailConfig>(() => {
  if (tab.value === 'subjects') {
    return {
      searchEnabled: true,
      search: subjectKeyword.value,
      searchPlaceholder: '搜索编码 / 名称 / 备注…',
      onUpdateSearch: (v) => { subjectKeyword.value = v; subjectPage.value = 1 },
      cols: subjectCols,
      colFilters: subjectHF.colFilters.value,
      conflictCols: subjectHF.conflictCols.value,
      facetLoader: subjectHF.facetLoader,
      onUpdateColFilters: (next) => { subjectHF.colFilters.value = next; subjectPage.value = 1 },
      onClearAll: resetSubjectFilters,
    }
  }
  return {
    searchEnabled: true,
    search: mapKeyword.value,
    searchPlaceholder: '搜索细目 / 科目编码 / 说明…',
    onUpdateSearch: (v) => { mapKeyword.value = v; mapPage.value = 1 },
    cols: mapCols,
    colFilters: mapHF.colFilters.value,
    conflictCols: mapHF.conflictCols.value,
    facetLoader: mapHF.facetLoader,
    onUpdateColFilters: (next) => { mapHF.colFilters.value = next; mapPage.value = 1 },
    onClearAll: resetMapFilters,
  }
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="会计科目" />

    <DataLoadBanner
      class="flex-none"
      tag="acct"
      :retry="() => void ensureAcct()"
    />

    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- ① 科目表: 极简顶栏 + 表头合并排序筛选 (ListPane) -->
      <ListPane
        v-if="tab === 'subjects'"
        v-model:search="subjectKeyword"
        v-model:col-filters="subjectHF.colFilters.value"
        v-model:sort="subjectHF.sort.value"
        v-model:page="subjectPage"
        v-model:page-size="subjectPageSize"
        header-filter
        hide-top-bar
        :cols="subjectCols"
        :rows="subjectHF.filteredRows.value"
        :facet-loader="subjectHF.facetLoader"
        :conflict-cols="subjectHF.conflictCols.value"
        :filter-epoch="subjectHF.filterEpoch.value"
        :row-key="(s: AcctSubjectSeed) => s.code"
        :row-class="(s: AcctSubjectSeed) => (s.leaf ? '' : 'bg-panel-2')"
        empty-text="还没有会计科目"
        @reset="resetSubjectFilters"
      >
        <template #cell-name="{ row }">
          {{ row.leaf ? '　' : '' }}{{ row.name }}
        </template>
        <template #cell-aux="{ row }">
          <span class="flex flex-wrap gap-[5px]">
            <span
              v-for="a in (row.aux || [])"
              :key="a"
              class="whitespace-nowrap text-[12px] font-medium text-ink-3"
            >{{ a }}</span>
          </span>
        </template>
      </ListPane>

      <!-- ② 细目映射: 极简顶栏 + 表头合并排序筛选 -->
      <ListPane
        v-else
        v-model:search="mapKeyword"
        v-model:col-filters="mapHF.colFilters.value"
        v-model:sort="mapHF.sort.value"
        v-model:page="mapPage"
        v-model:page-size="mapPageSize"
        header-filter
        hide-top-bar
        :cols="mapCols"
        :rows="mapHF.filteredRows.value"
        :facet-loader="mapHF.facetLoader"
        :conflict-cols="mapHF.conflictCols.value"
        :filter-epoch="mapHF.filterEpoch.value"
        :row-key="(m: AcctExpMapSeed) => m.node"
        empty-text="还没有细目映射"
        @reset="resetMapFilters"
      >
        <template #cell-debit="{ row }">
          <template v-if="row.debit">
            <span class="font-mono text-[12.5px]">{{ row.debit }}</span> {{ subjectName(row.debit) }}
          </template>
          <template v-else>
            —
          </template>
        </template>
        <template #cell-credit="{ row }">
          <template v-if="row.credit">
            <span class="font-mono text-[12.5px]">{{ row.credit }}</span> {{ subjectName(row.credit) }}
          </template>
          <template v-else>
            —
          </template>
        </template>
        <template #cell-note="{ row }">
          <!-- SRC 表内 badge down plain 被 .tbl .badge 抹成纯文本，故 ⚠ 不渲染胶囊 -->
          <span
            v-if="row.warn"
            class="text-[12px] font-medium text-ink"
          >⚠</span>
          {{ row.warn || row.note || '' }}
        </template>
      </ListPane>
    </OptionalPageTabs>
  </div>
</template>
