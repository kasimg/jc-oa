// 结算记录四标签数据口径、聚合、角标与横幅代表行（自 SettleRecordPanel 抽出守 800 行红线）
import { computed, onMounted, ref, shallowRef, watch, type Ref } from 'vue'
import { PROJECTS, type Project } from '@/data/projects'
import { SETTLE_APPLIES, SETTLE_API_ON, type SettleApply } from '@/data/settles'
import {
  MY_SETTLE_BIZ, MY_SETTLE_MINE, MY_SETTLE_PENDING, MY_SETTLE_TAB_ROWS,
  ensureMySettlesBoot, refreshMySettles,
} from '@/data/settleStore'
import { bootErrorText } from '@/data/helpers'
import { appliesNewestFirst, applyActionable, SETTLE_RETURNED } from '@/biz/settle'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { applyBatchKey, groupApplyBatches, type ApplyBatchRow } from '@/biz/settleBatch'
import { MOCK_PENDING_STATES, bizRowsOf, recordTabsOf, type RecordTab } from '@/biz/settleTabs'
import { toast } from '@/stores/toast'
import { PT } from '@/permPoints'

export interface UseSettleRecordScopeOptions {
  project: () => Project | null | undefined
  by: Ref<string>
  hasPoint: (point: string) => boolean
  role: () => string | undefined
}

export function useSettleRecordScope(opts: UseSettleRecordScopeOptions) {
  const tick = ref(0)
  function bump(): void { tick.value += 1 }

  const mockMine = computed(() => new Set(SETTLE_APPLIES.filter((a) => a.pm === opts.by.value).map((a) => a.id)))
  const mockPending = computed(() => new Set(SETTLE_APPLIES
    .filter((a) => a.pm !== opts.by.value && MOCK_PENDING_STATES.has(a.state))
    .map((a) => a.id)))
  const mockBiz = computed(() => new Set(bizRowsOf(SETTLE_APPLIES, PROJECTS, opts.by.value).map((a) => a.id)))
  const mineIds = computed(() => (SETTLE_API_ON ? MY_SETTLE_MINE : mockMine.value))
  const pendingIds = computed(() => (SETTLE_API_ON ? MY_SETTLE_PENDING : mockPending.value))
  const bizIds = computed(() => (SETTLE_API_ON ? MY_SETTLE_BIZ : mockBiz.value))
  const allVisible = computed(() => (SETTLE_API_ON ? opts.hasPoint(PT['settle.record.all']) : opts.role() === '管理员'))
  const recordTabs = computed(() => recordTabsOf(allVisible.value))
  const recordTab = shallowRef<RecordTab>('mine')
  let recordTabTouched = false

  watch(() => pendingIds.value.size, (n) => {
    if (!recordTabTouched) recordTab.value = n ? 'pending' : 'mine'
  }, { immediate: true })

  function selectRecordTab(k: RecordTab): void {
    recordTabTouched = true
    recordTab.value = k
  }

  const mockVisible = computed(() => SETTLE_APPLIES.filter((a) => a.state !== APPLY_STATES.draft || a.pm === opts.by.value))
  const mockTabRows = computed<SettleApply[]>(() => {
    if (recordTab.value === 'mine') return mockVisible.value.filter((a) => mockMine.value.has(a.id))
    if (recordTab.value === 'pending') return mockVisible.value.filter((a) => mockPending.value.has(a.id))
    if (recordTab.value === 'biz') return mockVisible.value.filter((a) => mockBiz.value.has(a.id))
    return [...mockVisible.value]
  })
  const sourceRows = computed<SettleApply[]>(() => {
    void tick.value
    const pid = opts.project()?.id
    if (pid) return (SETTLE_API_ON ? SETTLE_APPLIES : mockVisible.value).filter((a) => a.proj === pid)
    return SETTLE_API_ON ? MY_SETTLE_TAB_ROWS[recordTab.value] : mockTabRows.value
  })
  const union = computed<SettleApply[]>(() => {
    if (opts.project() || !SETTLE_API_ON) return (opts.project() ? sourceRows.value : mockVisible.value).map((a) => ({ ...a }))
    const seen = new Map<string, SettleApply>()
    for (const a of sourceRows.value) if (!seen.has(a.id)) seen.set(a.id, { ...a })
    for (const k of ['mine', 'pending', 'biz', 'all'] as const) if (k !== recordTab.value) for (const a of MY_SETTLE_TAB_ROWS[k]) if (!seen.has(a.id)) seen.set(a.id, { ...a })
    return [...seen.values()]
  })
  const all = computed<SettleApply[]>(() => sourceRows.value.map((a) => ({ ...a })))
  const allBatches = computed<ApplyBatchRow[]>(() => groupApplyBatches(appliesNewestFirst(all.value)))

  const recordCountOf = (ids: Set<string>): number => new Set(
    union.value.filter((a) => ids.has(a.id)).map((a) => applyBatchKey(a)),
  ).size
  const recordBadges = computed(() => (allVisible.value
    ? [recordCountOf(mineIds.value), recordCountOf(pendingIds.value), recordCountOf(bizIds.value), groupApplyBatches(union.value).length]
    : [recordCountOf(mineIds.value), recordCountOf(pendingIds.value), recordCountOf(bizIds.value)]))

  const actionIds = computed(() => {
    if (opts.project()) return new Set<string>()
    const ids = new Set<string>(pendingIds.value)
    for (const a of union.value) {
      if (mineIds.value.has(a.id) && (a.state === APPLY_STATES.draft || a.state === SETTLE_RETURNED)) ids.add(a.id)
    }
    return ids
  })
  const actionRows = computed<SettleApply[]>(() => groupApplyBatches(appliesNewestFirst(union.value)
    .filter((a) => actionIds.value.has(a.id))).map((b) => b.rows[0]).filter((r): r is SettleApply => !!r))
  const actionKeys = computed(() => new Set(actionRows.value.map((r) => applyBatchKey(r))))
  const todo = computed<SettleApply[]>(() => (opts.project()
    ? groupApplyBatches(appliesNewestFirst(all.value))
      .filter((b) => b.rows.some(applyActionable))
      .map((b) => b.rows[0]).filter((r): r is SettleApply => !!r)
    : []))

  function isMineRow(a: SettleApply): boolean { return mineIds.value.has(a.id) }
  function hasMineRow(b: ApplyBatchRow): boolean { return b.rows.some(isMineRow) }
  function loadRecordTab(k: RecordTab): void {
    if (opts.project() || !SETTLE_API_ON) return
    void ensureMySettlesBoot(k).catch((e: unknown) => { toast(bootErrorText(e), 'err') })
  }
  onMounted(() => { loadRecordTab(recordTab.value) })
  watch(recordTab, (k) => { loadRecordTab(k) })

  function liveRowOf(id: string): SettleApply | undefined {
    const rows = opts.project() || !SETTLE_API_ON
      ? SETTLE_APPLIES
      : [...MY_SETTLE_TAB_ROWS.mine, ...MY_SETTLE_TAB_ROWS.pending, ...MY_SETTLE_TAB_ROWS.biz, ...MY_SETTLE_TAB_ROWS.all]
    return rows.find((x) => x.id === id)
  }
  function liveRows(rows: SettleApply[]): SettleApply[] {
    return rows.map((r) => liveRowOf(r.id) ?? r)
  }
  async function afterWrite(): Promise<void> {
    if (!opts.project() && SETTLE_API_ON) await refreshMySettles(recordTab.value)
    bump()
  }

  return {
    recordTabs, recordTab, selectRecordTab, recordBadges,
    union, allBatches, actionRows, actionKeys, todo,
    hasMineRow, liveRowOf, liveRows, afterWrite,
  }
}
