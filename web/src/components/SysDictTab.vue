<script setup lang="ts">
// 系统管理·字典管理页签 — M1 自 /system 页整块搬入 (只动容器, 行为零变化)
// 页签下挂 打款公司 / 付款时机 两卡随迁 (原同块内容); tagVals 行的「维护」行内直弹标签抽屉
// (标签管理页签已裁, 2026-11-04: 项目标签就在字典里维护, 不再单独一页)。
import { computed, onMounted, ref, shallowRef } from 'vue'
import { Pencil, Plus } from 'lucide-vue-next'
import { dictChipText, dictEntries } from '@/biz/dict'
import { MID_DAY } from '@/biz/settle'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import { useAuthStore } from '@/stores/auth'
import ListPane from '@/components/ListPane.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import SysDictDrawer from '@/components/SysDictDrawer.vue'
import SysDemandDefaultHandlerModal from '@/components/SysDemandDefaultHandlerModal.vue'
import SysDictTypeModal from '@/components/SysDictTypeModal.vue'
import SysPayerModal from '@/components/SysPayerModal.vue'
import SysPayTimingModal from '@/components/SysPayTimingModal.vue'
import SysTagDrawer from '@/components/SysTagDrawer.vue'
import { SYS_ACCOUNTS } from '@/data/sysadmin'
import {
  DEMAND_DEFAULT_HANDLER,
  DICT_ROWS,
  PAY_COMPANIES,
  PAY_TIMING,
  SYS_TAG_GROUPS,
  syncSystemFromApi,
    type DictRow,
    type PayCompany,
  } from '@/data/system'
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F2): 本页签写动作 (dictSave/dictTypeSave/payerSave/payTimingSave) 全挂 writeAcl 点
// dict, 对 seed 树点 act:dict 同名 —— 维护/新增打款公司/编辑/付款时机维护四入口一闸
const auth = useAuthStore()
const keyword = ref('')
const dict = ref<DictRow | null>(null)
const rows = ref<DictRow[]>([...DICT_ROWS])
const tagGroups = ref([...SYS_TAG_GROUPS])
const payCompanies = ref<PayCompany[]>([...PAY_COMPANIES])
// 付款时机卡读的是本地 ref，bootstrap 的 config 键回灌后要跟着换水 (L04③)
const timingDay = ref(PAY_TIMING.expectedDay)
// 需求默认受理人卡 (external agent demand): 同走 config 键回灌
const defaultHandlerId = ref(DEMAND_DEFAULT_HANDLER.userId)
const showDemandDefaultHandler = ref(false)

/** 数组是普通常量 (非响应式)，回灌后要重建本地副本才会重渲染 */
function reload(): void {
  rows.value = [...DICT_ROWS]
  tagGroups.value = [...SYS_TAG_GROUPS]
  payCompanies.value = [...PAY_COMPANIES]
  timingDay.value = PAY_TIMING.expectedDay
  defaultHandlerId.value = DEMAND_DEFAULT_HANDLER.userId
}

// bootstrap 预取与页容器共用同一单飞 Promise (模块作用域已发第一枪), 这里只管换水后重建表格
onMounted(async () => {
  try {
    await syncSystemFromApi()
  } catch {
    // 失败文案由页容器的横幅回显, 这里照旧用 mock 快照重建
  }
  reload()
})

/** 字典行集 = 18 本字典 + 每个标签分类一行 tagVals.<分类> (values 只放名称, 枚举值数口径不变;
 *  chip 文案唯一出口 dictChipText, 缺标识纯名称, 不再造「(1)(2)」序号占位 —— 见 chipTexts)
 *  全列表照 SRC 按名称 zh 排序; 「付款主体」不入列表 (DICT_ELSEWHERE · F116) */
const dictRowsAll = computed<DictRow[]>(() => [
  ...rows.value,
  ...tagGroups.value.map((g) => ({
    code: `tagVals.${g.name}`,
    name: g.name,
    values: g.values.map((x) => x.t),
  })),
].sort((a, b) => a.name.localeCompare(b.name, 'zh')))

/** 枚举值列的 chip 文案: tagVals.* 行吃标签分类的 {标识符,名称} 走 dictChipText; 普通行走 dictEntries */
function chipTexts(row: DictRow): string[] {
  if (row.code.startsWith('tagVals.')) {
    const g = tagGroups.value.find((x) => `tagVals.${x.name}` === row.code)
    return (g?.values ?? []).map((x) => dictChipText({ label: x.t, code: x.v }))
  }
  return dictEntries(row).map(dictChipText)
}

const filtered = computed(() =>
  dictRowsAll.value.filter(
    (r) => !keyword.value || r.name.includes(keyword.value) || r.code.includes(keyword.value),
  ),
)
/** 标签分类行 (tagVals.*) 不进字典抽屉 —— 行内直弹标签维护抽屉 (F117 真抽屉; 标签页签已裁 2026-11-04) */
function openDict(row: DictRow): void {
  if (row.code.startsWith('tagVals.')) {
    tagEdit.value = row.code.slice('tagVals.'.length)
    return
  }
  dict.value = row
}
function onDictSaved(): void {
  dict.value = null
  rows.value = [...DICT_ROWS]
}
// 标签抽屉: 保存/改名回写在 SysTagDrawer 内, 这里只收回显 (重建 tagGroups 让 chip 与枚举值数跟上)
const tagEdit = ref<string | null>(null)
function onTagSaved(): void {
  tagEdit.value = null
  reload()
}
const showDictTypeModal = ref(false)
function openTypeModal(): void {
  showDictTypeModal.value = true
}
defineExpose({ openTypeModal })

// 打款公司: 新增/编辑弹窗 + 「已被结算单据引用」现算 (单源 settles.ts, 付款主体命中任一申请/结算单)
const showPayerModal = ref(false)
const payerEdit = ref<PayCompany | null>(null)
const referencedPayers = computed(() => new Set<string>([
  ...SETTLE_APPLIES.map((a) => a.payer),
  ...SETTLE_BILLS.map((b) => b.payer),
]))
function openPayerAdd(): void {
  payerEdit.value = null
  showPayerModal.value = true
}
function openPayerEdit(c: PayCompany): void {
  payerEdit.value = c
  showPayerModal.value = true
}
function onPayerSaved(): void {
  showPayerModal.value = false
  payCompanies.value = [...PAY_COMPANIES]
}

// 付款时机: 阈值下线后仅剩「期望完成日」可配, 其余三行为派生展示
const showPayTiming = ref(false)
// 月中批/兜底两行跟 SRC 一样走固定 MID_DAY=15 (biz/settle.ts 同源), 不随期望完成日联动 (F118)
const timingRows = computed(() => {
  const d = timingDay.value
  return [
    { k: '期望完成日', v: `${d} 号（结算申请须全部完成）` },
    { k: '月中批付款日', v: `${MID_DAY} 号（付款月份的 15 号）` },
    { k: '月末批付款日', v: '付款月份的月末' },
    { k: '唯一兜底', v: '付款月 = 当月且 15 号已过 → 月中批并入月末批' },
  ]
})
function onPayTimingSaved(): void {
  showPayTiming.value = false
  timingDay.value = PAY_TIMING.expectedDay
}

const defaultHandlerText = computed(() => {
  if (!defaultHandlerId.value) return '未配置（员工经 Agent 提交且未指定受理人时将无法提交）'
  const account = SYS_ACCOUNTS.find((a) => String(a.id) === defaultHandlerId.value)
  return account ? `${account.name}（${account.user}）` : `用户 ID ${defaultHandlerId.value}`
})
function onDemandDefaultHandlerSaved(): void {
  showDemandDefaultHandler.value = false
  defaultHandlerId.value = DEMAND_DEFAULT_HANDLER.userId
}

const page = shallowRef(1)
const pageSize = shallowRef(20)

// ──── 三张表表头合并排序筛选 (统一标准单列三态排序，原无键 sortDir 退役) ────
const dictActs = (): OaRowAct[] =>
  auth.hasPoint(PT['dict']) ? [{ k: 'edit', t: '维护', icon: 'pencil' }] as OaRowAct[] : []
const dictCols: OaCol<DictRow>[] = [
  { key: 'name', title: '字典名称', strong: true, filterType: 'text' },
  { key: 'code', title: '字典编码', filterType: 'text', tdClass: 'font-mono text-ink-2' },
  { key: 'values', title: '枚举值数', num: true, filterType: 'num', filterValue: (r) => r.values.length, sortValue: (r) => r.values.length, text: (r) => String(r.values.length) },
  { key: 'chips', title: '枚举值', filterType: 'multi', filterValues: chipTexts, sortable: false },
  { key: 'acts', title: '操作', type: 'actions', acts: dictActs },
]
function onDictAct(row: DictRow, key: string): void {
  if (key === 'edit') openDict(row)
}

const payerPage = shallowRef(1)
const payerPageSize = shallowRef(20)
const payerActs = (): OaRowAct[] =>
  auth.hasPoint(PT['dict']) ? [{ k: 'edit', t: '编辑', icon: 'pencil' }] as OaRowAct[] : []
const payerCols: OaCol<PayCompany>[] = [
  { key: 'short', title: '简称', filterType: 'text', tdClass: 'align-top' },
  { key: 'full', title: '全称', filterType: 'text' },
  { key: 'addr', title: '地址', filterType: 'text' },
  { key: 'tel', title: '电话', filterType: 'text', tdClass: 'font-mono' },
  { key: 'acts', title: '操作', type: 'actions', acts: payerActs },
]
function onPayerAct(c: PayCompany, key: string): void {
  if (key === 'edit') openPayerEdit(c)
}

const timingPage = shallowRef(1)
const timingPageSize = shallowRef(20)
type TimingRow = { k: string, v: string }
const timingCols: OaCol<TimingRow>[] = [
  { key: 'k', title: '配置项', width: 'w-[200px]', strong: true, filterType: 'text' },
  { key: 'v', title: '说明', filterType: 'text' },
]
</script>

<template>
  <div>
    <!-- 字典主表: 极简顶栏 + 表头合并排序筛选 -->
    <div class="mt-4">
      <ListPane
        v-model:search="keyword"
        v-model:page="page"
        v-model:page-size="pageSize"
        header-filter
        search-enabled
        search-placeholder="搜字典名称 / 编码…"
        :cols="dictCols"
        :rows="filtered"
        :row-key="(r: DictRow) => r.code"
        empty-text="还没有字典"
        @reset="keyword = ''"
        @act="onDictAct"
      >
        <template #cell-chips="{ row }">
          <div class="flex flex-wrap gap-1.5">
            <span
              v-for="(v, i) in chipTexts(row)"
              :key="`${row.code}-${i}`"
              class="tag-chip"
            >{{ v }}</span>
          </div>
        </template>
      </ListPane>
    </div>

    <div class="card mt-4">
      <div class="px-[18px] pt-4 text-[15px] font-bold">
        打款公司
      </div>
      <div class="flex items-center justify-end px-[18px] pb-3">
        <button
          v-if="auth.hasPoint(PT['dict'])"
          class="btn sm"
          @click="openPayerAdd"
        >
          <Plus class="h-4 w-4" /> 新增打款公司
        </button>
      </div>
      <div class="border-t border-line">
        <OaTable
          v-model:page="payerPage"
          v-model:page-size="payerPageSize"
          header-filter
          :cols="payerCols"
          :rows="payCompanies"
          :row-key="(c: PayCompany) => c.short"
          empty-text="还没有打款公司"
          @act="onPayerAct"
        >
          <template #cell-short="{ row }">
            <div class="font-semibold text-ink">
              {{ row.short }}
            </div>
            <div
              v-if="referencedPayers.has(row.short)"
              class="mt-0.5 text-[11.5px] text-ink-3"
            >
              已被结算单据引用
            </div>
          </template>
        </OaTable>
      </div>
    </div>

    <div class="card mt-4">
      <div class="flex items-start justify-between px-[18px] pb-3 pt-4">
        <div class="text-[15px] font-bold">
          付款时机
        </div>
        <button
          v-if="auth.hasPoint(PT['dict'])"
          class="btn sm"
          @click="showPayTiming = true"
        >
          <Pencil class="h-3.5 w-3.5" /> 维护
        </button>
      </div>
      <div class="border-t border-line">
        <OaTable
          v-model:page="timingPage"
          v-model:page-size="timingPageSize"
          header-filter
          :cols="timingCols"
          :rows="timingRows"
          :row-key="(r: TimingRow) => r.k"
          empty-text="暂无配置"
        />
      </div>
    </div>

    <div class="card mt-4">
      <div class="flex items-start justify-between px-[18px] pb-3 pt-4">
        <div class="text-[15px] font-bold">
          需求默认受理人
        </div>
        <button
          v-if="auth.hasPoint(PT['dict'])"
          class="btn sm"
          @click="showDemandDefaultHandler = true"
        >
          <Pencil class="h-3.5 w-3.5" /> 维护
        </button>
      </div>
      <div class="border-t border-line px-[18px] py-3 text-[13px] text-ink-2">
        {{ defaultHandlerText }}
      </div>
    </div>

    <SysDictDrawer
      :open="!!dict"
      :dict="dict"
      @close="dict = null"
      @saved="onDictSaved"
    />

    <SysTagDrawer
      :open="!!tagEdit"
      :cat="tagEdit"
      @close="tagEdit = null"
      @saved="onTagSaved"
    />

    <SysDictTypeModal
      :open="showDictTypeModal"
      @close="showDictTypeModal = false"
      @saved="reload"
    />

    <SysPayerModal
      :open="showPayerModal"
      :company="payerEdit"
      @close="showPayerModal = false"
      @saved="onPayerSaved"
    />

    <SysPayTimingModal
      :open="showPayTiming"
      @close="showPayTiming = false"
      @saved="onPayTimingSaved"
    />

    <SysDemandDefaultHandlerModal
      :open="showDemandDefaultHandler"
      @close="showDemandDefaultHandler = false"
      @saved="onDemandDefaultHandlerSaved"
    />
  </div>
</template>
