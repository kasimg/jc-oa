<script setup lang="ts">
// 计价配置页签 — 主表 = 执行价格条目表 (2026-12-17 口径统一): 一行 = 一条组合行 (执行环节 + 因子值 + 队列 +
// 备注 + 执行价/完成量); 共用字段 (承接价/预估量/人数) 同维度组每行重复显示; 「供应商价格」= 供应商折叠 × 价格条目
// (comboId 对齐组合行) × 时间线区间行, 区间 CRUD 走 ProjRangeEditModal + 删除确认;
// 写路径统一走 data/projects 的 saveRange/deleteRange (mock 轨本地 mutate+留痕, 接后端轨 await /api/project/range-*)
// 2026-11-18 刀2c: 卡头退役 —— 标题删 (页签标题已带「计价配置」单源), 「维护计价配置」经 defineExpose 把手
// 进父页页头; 计价表迁 ListPane (无筛选签, 表格从卡顶开始), 供应商价格/变更记录两段归独立信息卡。
import { computed, onMounted, reactive, shallowRef, watch } from 'vue'
import { History, Plus, TriangleAlert } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import PriceChangeReasonField from '@/components/PriceChangeReasonField.vue'
import ProjDetailBaseMountModal from '@/components/ProjDetailBaseMountModal.vue'
import ProjDetailPriceHistoryDrawer from '@/components/ProjDetailPriceHistoryDrawer.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  PROJ_HIDDEN_FIELDS,
  deleteRange,
  pricingWriteError,
  saveRange,
  type PriceRange,
  type ProjCombo,
  type ProjItem,
  type ProjLine,
  type ProjPricingBaseMount,
  type Project,
} from '@/data/projects'
import { PRICING_CONFIG, loadPricingConfig } from '@/data/pricingConfig'
import {
  baseMountSummary, comboApText, comboDimLabel, comboValsText, detailLockReasonText, detailLockText,
  detailLockTone, displayRanges, itemApNow, pricingItemsOf, rangesAdjacent, type PricingItem,
} from '@/biz/pricing'
import { intFmt } from '@/utils/format'
import { effectiveText } from '@/biz/money'
import { supName } from '@/data/settles'
import ProjRangeEditModal from './ProjRangeEditModal.vue'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast, toast } from '@/stores/toast'
import { PT } from '@/permPoints'

const props = defineProps<{ project: Project }>()

const emit = defineEmits<{ maintain: []; saved: [] }>()

/** 面板动作把手 (卡头退役, 刀2c): 「维护计价配置」钮住父页页头, 本面板只转发现有 maintain 事件
 *  (维护抽屉留父页, 逻辑不动) */
export interface ProjPricingHandle { maintain(): void }
function maintain(): void {
  emit('maintain')
}
defineExpose<ProjPricingHandle>({ maintain })

const auth = useAuthStore() // P2 按钮闸: pricing-save/range-save/range-del = project.price

const today = new Date().toISOString().slice(0, 10)

const modal = reactive({
  open: false, mode: 'add' as 'add' | 'edit', idx: -1, supId: '', itemIdx: -1,
})
const del = reactive({ open: false, supId: '', itemIdx: -1, rgIdx: -1 })
const delReason = shallowRef('')
const rangeBusy = shallowRef(false)
const delBusy = shallowRef(false)

// 因子序/因子文案吃配置面快照 (模板 factorCodes): 消费点露面即拉 (D4②)
onMounted(() => {
  void loadPricingConfig().catch(() => {})
})
const templateCodes = (templateId?: string): string[] =>
  PRICING_CONFIG.templates.find((t) => t.id === templateId)?.factorCodes ?? []
const comboById = (comboId?: string): { line: ProjLine; combo: ProjCombo } | null => {
  if (!comboId) return null
  for (const l of props.project.lines ?? []) {
    const c = l.combos.find((x) => x.id === comboId)
    if (c) return { line: l, combo: c }
  }
  return null
}
function comboOf(i: ProjItem): string {
  return `${i.type} · ${i.unit} · ${i.stage || '-'}`
}
/** 供应商挂载行显示名: 优先按 comboId 对齐组合行 (V297 三层, 统一口径: 执行环节 · 因子值 · 队列 · 备注),
 *  legacy 投影行回退平铺三元组 */
function comboLabel(i: ProjItem): string {
  const hit = comboById(i.comboId)
  return hit
    ? comboDimLabel(hit.line.stage, comboValsText(hit.combo.vals, templateCodes(hit.line.templateId)), hit.combo.queue, hit.combo.remark)
    : comboOf(i)
}
function activeCount(items: ProjItem[]): number {
  return items.filter((i) => itemApNow(i, today) != null).length
}
function itemOf(supId: string, idx: number): ProjItem | null {
  return props.project.parties.find((q) => q.sup === supId)?.items[idx] ?? null
}
function delRange(): PriceRange | null {
  const item = itemOf(del.supId, del.itemIdx)
  return item ? displayRanges(item)[del.rgIdx] ?? null : null
}
/** 与上一条首尾相接 (前一条止 +1 天 = 后一条起): 合法且是最常见的调价方式, 时间线上标「接续」 */
function isAdjacent(it: ProjItem, ri: number): boolean {
  const rs = displayRanges(it)
  return ri > 0 && rangesAdjacent(rs[ri - 1], rs[ri])
}
function openAdd(supId: string, itemIdx: number): void {
  Object.assign(modal, { open: true, mode: 'add', idx: -1, supId, itemIdx })
}
function openEdit(supId: string, itemIdx: number, rgIdx: number): void {
  Object.assign(modal, { open: true, mode: 'edit', idx: rgIdx, supId, itemIdx })
}
function openDel(supId: string, itemIdx: number, rgIdx: number): void {
  delReason.value = ''
  Object.assign(del, { open: true, supId, itemIdx, rgIdx })
}

async function onRangeSaved(rg: PriceRange, reason: string): Promise<void> {
  if (rangeBusy.value) return
  rangeBusy.value = true
  try {
    await saveRange(props.project.id, modal.supId, supName(modal.supId), modal.itemIdx, modal.mode, modal.idx, rg, reason)
    modal.open = false
    toast(modal.mode === 'add' ? '价格区间已新增' : '价格区间已保存')
    emit('saved')
  } catch (e) {
    // 保存失败保持弹窗开启, 不丢用户输入; 错误走全局 toast
    toast(pricingWriteError(e), 'err')
  } finally {
    rangeBusy.value = false
  }
}
async function confirmDel(): Promise<void> {
  if (delBusy.value) return
  delBusy.value = true
  try {
    const ok = await submitWithToast(async () => {
      try {
        await deleteRange(props.project.id, del.supId, supName(del.supId), del.itemIdx, del.rgIdx, delReason.value)
      } catch (e) {
        throw new Error(pricingWriteError(e))
      }
    }, '价格区间已删除')
    if (ok) {
      del.open = false
      emit('saved')
    }
  } finally {
    delBusy.value = false
  }
}

// ──── 执行价格条目表: 一行 = 一个组合行 (执行环节 + 因子值 + 队列 + 备注 + 执行价/完成量), 严格不合并不去重 ────
const page = shallowRef(1)
const pageSize = shallowRef(20)
const items = computed<PricingItem[]>(() => pricingItemsOf(props.project, templateCodes))
const baseMountModal = reactive<{ open: boolean; detail: PricingItem | null }>({ open: false, detail: null })
const historyDrawer = reactive<{ open: boolean; detailId: string; label: string }>({
  open: false, detailId: '', label: '',
})

const comboDetails = computed(() => items.value.filter((i) => !!i.comboId))

function openBaseMount(r: PricingItem): void {
  baseMountModal.detail = r
  baseMountModal.open = true
}

function openPriceHistory(detailId = '', label = ''): void {
  historyDrawer.detailId = detailId
  historyDrawer.label = label
  historyDrawer.open = true
}

function onBaseMountSaved(): void {
  baseMountModal.open = false
  baseMountModal.detail = null
  emit('saved')
}

interface BasePartyGroup {
  baseId: string
  baseName: string
  entries: Array<{ item: PricingItem; mount: ProjPricingBaseMount }>
}

const basePartyGroups = computed<BasePartyGroup[]>(() => {
  const map = new Map<string, BasePartyGroup>()
  for (const item of items.value) {
    for (const mount of item.baseMounts) {
      let g = map.get(mount.baseId)
      if (!g) {
        g = { baseId: mount.baseId, baseName: mount.baseName, entries: [] }
        map.set(mount.baseId, g)
      }
      g.entries.push({ item, mount })
    }
  }
  return Array.from(map.values())
})

const hiddenFin = computed(() => new Set(PROJ_HIDDEN_FIELDS[props.project.id] ?? []))

const baseCols: OaCol<PricingItem>[] = [
  { key: 'customerStage', title: '客户环节', strong: true, filterType: 'enum', filterValue: (r) => r.customerStageName || r.customerStageId || '', text: (r) => (r.customerFirst ? (r.customerStageName || r.customerStageId || '—') : '') },
  { key: 'customerType', title: '客户类型', filterType: 'enum', filterValue: (r) => r.customerType || '', text: (r) => (r.customerFirst ? (r.customerType || '—') : '') },
  { key: 'customerUnit', title: '客户单位', filterType: 'enum', filterValue: (r) => r.customerUnit || '', text: (r) => (r.customerFirst ? (r.customerUnit || '—') : '') },
  { key: 'customerQueue', title: '客户队列', filterType: 'enum', filterValue: (r) => r.customerQueue || '', text: (r) => (r.customerFirst ? (r.customerQueue || '—') : '') },
  { key: 'customerRemark', title: '客户备注', tdClass: 'max-w-[180px] truncate', filterType: 'text', filterValue: (r) => r.customerRemark || '', tip: (r) => r.customerRemark, text: (r) => (r.customerFirst ? (r.customerRemark || '—') : '') },
  { key: 'ar', title: '承接价', num: true, filterType: 'num', filterValue: (r) => r.ar ?? null, sortValue: (r) => r.ar ?? null, text: (r) => (r.customerFirst ? (r.ar == null ? '价未定' : effectiveText(r.ar)) : '') },
  { key: 'est', title: '预估量', num: true, filterType: 'num', filterValue: (r) => (r.est === '' ? null : r.est), sortValue: (r) => (r.est === '' ? null : r.est), text: (r) => (r.customerFirst ? (r.est === '' || r.est === 0 ? '—' : intFmt(r.est)) : '') },
  { key: 'people', title: '人数', num: true, filterType: 'num', filterValue: (r) => r.people ?? 0, sortValue: (r) => r.people ?? 0, text: (r) => (r.customerFirst ? String(r.people ?? 0) : '') },
  { key: 'stage', title: '执行环节', filterType: 'enum', filterValue: (r) => r.stage || '', text: (r) => r.stage || '—' },
  { key: 'type', title: '执行类型', filterType: 'enum' },
  { key: 'unit', title: '执行单位', filterType: 'enum' },
  { key: 'queue', title: '执行队列', filterType: 'enum', filterValue: (r) => r.queue || '', text: (r) => r.queue || '—' },
  { key: 'ap', title: '执行价（AP）', num: true, filterType: 'num', filterValue: (r) => r.ap ?? null, sortValue: (r) => r.ap ?? null, text: (r) => (r.ap == null ? '价未定' : comboApText(r.ap)) },
  { key: 'done', title: '完成量', num: true, filterType: 'num', filterValue: (r) => r.done, sortValue: (r) => r.done, text: (r) => String(r.done) },
  { key: 'remark', title: '执行备注', tdClass: 'max-w-[180px] truncate', filterType: 'text', filterValue: (r) => r.remark || '', tip: (r) => r.remark, text: (r) => r.remark || '—' },
]
const rowCols = computed<OaCol<PricingItem>[]>(() => baseCols.filter((c) => !hiddenFin.value.has(c.key)))

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
} = useTableHeaderFilter(() => items.value, () => rowCols.value)

watch(hiddenFin, (hid) => {
  if (sort.value.key && hid.has(sort.value.key)) sort.value = { key: '', dir: '' }
  const next = { ...colFilters.value }
  let changed = false
  for (const k of Object.keys(next)) {
    if (hid.has(k)) { delete next[k]; changed = true }
  }
  if (changed) colFilters.value = next
})
</script>

<template>
  <div class="space-y-4">
    <!-- 执行价格条目表 (ListPane, 表头合并排序筛选; 受字段 ACL 隐藏的价格列不渲染且不可筛选) -->
    <ListPane
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :cols="rowCols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      empty-text="还没有计价行"
    />

    <div class="card card-pad">
      <div class="text-[13.5px] font-bold text-ink">
        供应商价格
      </div>

      <div class="mt-3 space-y-3">
        <details
          v-for="q in project.parties"
          :key="q.sup"
          class="group overflow-hidden rounded-[12px] border border-line"
        >
          <summary class="flex cursor-pointer list-none items-center gap-1.5 bg-panel-2 px-4 py-[11px] text-[13px] marker:hidden before:mr-1 before:content-['▸'] group-open:before:rotate-90">
            <b class="text-ink">{{ supName(q.sup) }}</b>
            <span class="badge plain ml-2">{{ q.items.length }} 个价格条目</span>
            <span class="ml-auto text-[12px] text-ink-3">{{ activeCount(q.items) }} 个当前有生效价</span>
          </summary>
          <div class="px-4 py-3">
            <div
              v-for="(it, ii) in q.items"
              :key="ii"
              class="border-b border-dashed border-line py-2.5 last:border-0"
            >
              <div class="flex items-center gap-2">
                <b class="text-[12.5px] text-ink">{{ comboLabel(it) }}</b>
                <span
                  v-if="itemApNow(it, today) != null"
                  class="badge up plain"
                > 当前价 {{ effectiveText(itemApNow(it, today)) }}</span>
                <span
                  v-else
                  class="badge down plain"
                >当前无生效区间</span>
                <button
                  v-if="auth.hasPoint(PT['project.price'])"
                  class="btn sm ml-auto"
                  @click="openAdd(q.sup, ii)"
                >
                  <Plus class="h-[13px] w-[13px]" /> 新增区间
                </button>
              </div>

              <div
                v-if="displayRanges(it).length"
                class="range-tl mt-2"
              >
                <div
                  v-for="(rg, ri) in displayRanges(it)"
                  :key="ri"
                  class="range-row"
                  :class="{ on: !!it.ranges?.length && rg.from <= today && today <= rg.to }"
                >
                  <span class="rg-span font-mono">{{ rg.from }} ~ {{ rg.to }}</span>
                  <span>执行价 <b>{{ rg.ap == null ? '价未定' : effectiveText(rg.ap) }}</b></span>
                  <span>承接价 <b>{{ rg.ar == null ? '价未定' : effectiveText(rg.ar) }}</b></span>
                  <span
                    v-if="it.ranges?.length && rg.from <= today && today <= rg.to"
                    class="badge up plain"
                  >生效中</span>
                  <span
                    v-if="isAdjacent(it, ri)"
                    v-oa-tip="'与上一区间首尾相接，合法'"
                    class="adj-hint"
                  >接续</span>
                  <span
                    v-if="rg.note"
                    class="text-[11.5px] text-ink-3"
                  >{{ rg.note }}</span>
                  <span
                    v-if="auth.hasPoint(PT['project.price'])"
                    class="ml-auto flex gap-1.5"
                  >
                    <button
                      class="text-[12px] font-semibold text-ink-2 hover:text-accent"
                      @click="openEdit(q.sup, ii, ri)"
                    >
                      编辑
                    </button>
                    <button
                      class="text-[12px] font-semibold text-ink-2 hover:text-down"
                      @click="openDel(q.sup, ii, ri)"
                    >
                      删除
                    </button>
                  </span>
                </div>
              </div>
              <div
                v-else
                class="py-1.5 text-[12px] leading-[1.7] text-ink-3"
              >
                还没有价格区间 —— 没有区间就没有价格，该条目在任何结算周期都会提示「无价格」而不可结算。
              </div>
            </div>
            <div
              v-if="!q.items.length"
              class="py-3 text-center text-[12.5px] text-ink-3"
            >
              该供应商还没有价格条目
            </div>
          </div>
        </details>
        <div
          v-if="!project.parties.length"
          class="rounded-[9px] border border-line px-4 py-5 text-center text-[12.5px] text-ink-3"
        >
          还没有供应商价格条目 —— 新增供应商后自动建立
        </div>
      </div>

      <div class="mt-6 border-t border-line pt-4">
        <div class="flex items-center justify-between gap-2">
          <div class="text-[13.5px] font-bold text-ink">
            基地执行参考价
          </div>
          <button
            type="button"
            class="btn sm"
            @click="openPriceHistory('', '全部调价记录')"
          >
            <History class="h-[13px] w-[13px]" /> 查阅调价记录
          </button>
        </div>

        <div
          v-if="comboDetails.length"
          class="mt-3 divide-y divide-line rounded-[9px] border border-line"
        >
          <div
            v-for="d in comboDetails"
            :key="d.key"
            class="flex flex-wrap items-center gap-2 px-4 py-2.5 text-[12.5px]"
          >
            <b class="text-ink">{{ comboDimLabel(d.stage, d.valsText, d.queue, d.remark) }}</b>
            <span
              class="badge plain"
              :class="detailLockTone(d)"
              :title="detailLockReasonText(d)"
            >{{ detailLockText(d) }}</span>
            <span class="text-ink-3">挂载基地：{{ baseMountSummary(d.baseMounts) }}</span>
            <div class="ml-auto flex items-center gap-2">
              <button
                type="button"
                class="btn sm"
                @click="openPriceHistory(d.comboId, `${d.stage || '—'} · ${d.type} · ${d.unit}`)"
              >
                调价记录
              </button>
              <button
                v-if="auth.hasPoint(PT['project.price'])"
                type="button"
                class="btn sm"
                @click="openBaseMount(d)"
              >
                挂载基地
              </button>
            </div>
          </div>
        </div>

        <div class="mt-3 space-y-3">
          <details
            v-for="g in basePartyGroups"
            :key="g.baseId"
            open
            class="group overflow-hidden rounded-[12px] border border-line"
          >
            <summary class="flex cursor-pointer list-none items-center gap-1.5 bg-panel-2 px-4 py-[11px] text-[13px] marker:hidden before:mr-1 before:content-['▸'] group-open:before:rotate-90">
              <b class="text-ink">{{ g.baseName }}</b>
              <span class="badge plain ml-2">{{ g.entries.length }} 个明细条目</span>
            </summary>
            <div class="divide-y divide-dashed divide-line px-4 py-2">
              <div
                v-for="e in g.entries"
                :key="e.item.key"
                class="flex flex-wrap items-center gap-2 py-2.5"
              >
                <b class="text-[12.5px] text-ink">{{ comboDimLabel(e.item.stage, e.item.valsText, e.item.queue, e.item.remark) }}</b>
                <span
                  v-if="e.mount.ap != null && e.mount.ap !== ''"
                  class="badge up plain"
                >执行参考价 {{ effectiveText(e.mount.ap) }}</span>
                <span
                  v-else
                  class="badge down plain"
                >价未定</span>
                <span
                  class="badge plain"
                  :class="detailLockTone(e.item)"
                  :title="detailLockReasonText(e.item)"
                >{{ detailLockText(e.item) }}</span>
                <div class="ml-auto flex items-center gap-2">
                  <button
                    v-if="e.item.comboId"
                    type="button"
                    class="btn sm"
                    @click="openPriceHistory(e.item.comboId, `${e.item.stage || '—'} · ${e.item.type} · ${e.item.unit}`)"
                  >
                    调价记录
                  </button>
                  <button
                    v-if="e.item.comboId && auth.hasPoint(PT['project.price'])"
                    type="button"
                    class="btn sm"
                    @click="openBaseMount(e.item)"
                  >
                    维护参考价 / 解绑
                  </button>
                </div>
              </div>
            </div>
          </details>
          <div
            v-if="!basePartyGroups.length"
            class="rounded-[9px] border border-line px-4 py-5 text-center text-[12.5px] text-ink-3"
          >
            暂无已挂载基地
          </div>
        </div>
      </div>

      <div class="mt-6 border-t border-line pt-4">
        <div class="text-[13.5px] font-bold text-ink">
          变更记录
        </div>
        <div class="mt-3 divide-y divide-line rounded-[9px] border border-line">
          <div
            v-for="(l, i) in project.pricingLogs ?? []"
            :key="i"
            class="px-4 py-[9px] text-[12.5px]"
          >
            <div class="font-semibold text-ink">
              {{ l.act }} · {{ l.target }}
            </div>
            <div class="mt-0.5 text-ink-3">
              {{ l.who }} · {{ l.at }}
            </div>
            <div class="mt-0.5 text-ink-2">
              {{ l.to }}
            </div>
          </div>
          <div
            v-if="!(project.pricingLogs ?? []).length"
            class="px-4 py-5 text-center text-[12.5px] text-ink-3"
          >
            还没有价格区间的改动记录
          </div>
        </div>
      </div>
    </div>

    <ProjRangeEditModal
      :open="modal.open"
      :mode="modal.mode"
      :idx="modal.idx"
      :sup-name="supName(modal.supId)"
      :combo-label="itemOf(modal.supId, modal.itemIdx) ? comboLabel(itemOf(modal.supId, modal.itemIdx)!) : ''"
      :item="itemOf(modal.supId, modal.itemIdx)"
      @close="modal.open = false"
      @saved="onRangeSaved"
    />

    <!-- 删除价格区间确认 — 对照 docs/shots/ref-pricing-delete-confirm.png (原站 ** 星号是 markdown bug, 本仓渲染加粗)
         (K3: 自绘居中壳收编 ConfirmBox, 副题与警示框走默认 slot) -->
    <ConfirmBox
      v-if="del.open && delRange()"
      title="删除价格区间"
      ok-text="确认删除"
      cancel-text="取消"
      :busy="delBusy"
      @close="del.open = false"
      @ok="confirmDel"
    >
      <div class="mt-1 text-[12.5px] text-ink-3">
        {{ supName(del.supId) }} · {{ itemOf(del.supId, del.itemIdx) ? comboLabel(itemOf(del.supId, del.itemIdx)!) : '' }}
      </div>
      <div class="mt-4 flex items-start gap-2.5 rounded-sm border border-warn/30 bg-warn-soft px-4 py-3 text-[13px] leading-[1.8] text-warn">
        <TriangleAlert class="mt-[3px] h-4 w-4 shrink-0" />
        <span>删除 <b>{{ delRange()?.from }} ~ {{ delRange()?.to }}</b> 这一档价。 删掉之后这段时间就<b>没有价格</b>，落在这段时间的结算周期会提示「无价格」而不可结算。</span>
      </div>
      <PriceChangeReasonField
        v-model="delReason"
        class="mt-3"
        placeholder="删除已有报价区间时必填"
      />
    </ConfirmBox>
    <ProjDetailBaseMountModal
      :open="baseMountModal.open"
      :project="project"
      :detail="baseMountModal.detail"
      @close="baseMountModal.open = false"
      @saved="onBaseMountSaved"
    />

    <ProjDetailPriceHistoryDrawer
      :open="historyDrawer.open"
      :project-code="project.id"
      :detail-id="historyDrawer.detailId"
      :detail-label="historyDrawer.label"
      @close="historyDrawer.open = false"
    />
  </div>
</template>

<style scoped>
/* scoped 样式里 @apply 需 @reference(本仓约定, 见 CustomerDrawer), 这里直接用设计令牌 */
.combo-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  border-radius: 4px;
  background: var(--color-panel-2);
  padding: 6px 10px;
  font-size: 12px;
  color: var(--color-ink-2);
}
.combo-row b {
  color: var(--color-ink);
}
.range-tl {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.range-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  border-radius: 4px;
  background: var(--color-panel-2);
  padding: 6px 10px;
  font-size: 12px;
  color: var(--color-ink-2);
}
.range-row.on {
  background: var(--color-info-soft);
  color: var(--color-ink);
}
.range-row .rg-span {
  white-space: nowrap;
  font-size: 11.5px;
}
.range-row b {
  color: var(--color-ink);
}
/* 「接续」小标 — 照 SRC ProjectDetail.vue:997 的 .hint 档 (11.5px / ink-3) */
.range-row .adj-hint {
  color: var(--color-ink-3);
  font-size: 11.5px;
  white-space: nowrap;
}
</style>
