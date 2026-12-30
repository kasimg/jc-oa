<script setup lang="ts">
// 考勤管理「打卡方式」页签 — 地点与 WiFi 两段台账
// 读 GET /api/attendance/card-points|card-wifis 分页 (V144 刀1);
// 写经 AttendanceCardPointModal / AttendanceCardWifiModal (save) 与各自删除确认 (delete,
// 地点重名 ATT-1053 / WiFi 同 MAC ATT-1055 原句上屏)。
import { computed, onMounted, ref, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import AttendanceCardPointModal from '@/components/AttendanceCardPointModal.vue'
import AttendanceCardPointWifiDrawer from '@/components/AttendanceCardPointWifiDrawer.vue'
import AttendanceCardWifiModal from '@/components/AttendanceCardWifiModal.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ATT_CARD_POINTS, ATT_CARD_WIFIS, CARD_POINT_OPTIONS, deleteAttendanceCardPoint, deleteAttendanceCardWifi,
  fetchCardPointOptions, loadAttendanceCardPoints, loadAttendanceCardWifis,
  type AttendanceCardPointRow, type AttendanceCardWifiRow,
} from '@/data/attendanceconfig'
import {
  queryAttendanceCardPointFacets,
  queryAttendanceCardWifiFacets,
} from '@/data/attendanceHeaderFilter'
import { loadPersonCandidates } from '@/data/personSource'
import { receiverOptions } from '@/biz/people'
import {
  CHECKIN_LIVENESS, CHECKIN_LOCATION_PROVIDER, CHECKIN_PHOTO, CHECKIN_SUSPICIOUS_NOTIFY, PATCH_CARD_LIMIT,
  loadCheckinParams, saveCheckinLiveness, saveCheckinLocationProvider, saveCheckinPhoto,
  saveCheckinSuspiciousNotify, savePatchCardCurrentMonth, savePatchCardDays,
  type CheckinLocationProvider,
} from '@/data/system'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { submitWithToast, toast } from '@/stores/toast'

const pointKeyword = shallowRef('')
const wifiKeyword = shallowRef('')

// 打卡参数 (拍照/活体开关, 2026-11-26 自字典签移入): 行内直改免弹窗, 闸同后端 dict 点
const auth = useAuthStore()
const photoRequired = ref(CHECKIN_PHOTO.required)
const photoErr = ref('')
const livenessRequired = ref(CHECKIN_LIVENESS.required)
const livenessErr = ref('')
// 定位方式 (2026-12-24 定位方式切换刀): 全局配置, App 经 /checkin/self 的 locationProvider 感知
const locationProvider = shallowRef<CheckinLocationProvider>(CHECKIN_LOCATION_PROVIDER.provider)
const locationErr = shallowRef('')
const LOCATION_PROVIDER_OPTIONS: { v: CheckinLocationProvider; t: string }[] = [
  { v: 'amap', t: '高德定位（失败自动切换手机定位）' },
  { v: 'system', t: '手机定位' },
]
// 可疑打卡通知接收人 (2026-12-07 可疑卡通知刀): 选人件 + 显式保存, 闸同后端 dict 点
// 2026-12-16 样式收敛: 换项目负责人同型 MultiSelect (打字搜索/chip 在框/面板不关), 值域账号 id
const notifyIds = ref<string[]>([])
const notifyBusy = shallowRef(false)
const notifyOpts = computed(() => receiverOptions(notifyIds.value))
// 补卡时限/仅限当月 (2026-12-15 补卡时限刀): 行内直改免弹窗, 闸同后端 dict 点
const patchDays = shallowRef(PATCH_CARD_LIMIT.days)
const patchDaysErr = shallowRef('')
const patchMonthOnly = shallowRef(PATCH_CARD_LIMIT.currentMonthOnly)
const patchMonthErr = shallowRef('')

async function loadParams(): Promise<void> {
  try {
    await loadCheckinParams()
    photoRequired.value = CHECKIN_PHOTO.required
    livenessRequired.value = CHECKIN_LIVENESS.required
    locationProvider.value = CHECKIN_LOCATION_PROVIDER.provider
    notifyIds.value = [...CHECKIN_SUSPICIOUS_NOTIFY.userIds]
    patchDays.value = PATCH_CARD_LIMIT.days
    patchMonthOnly.value = PATCH_CARD_LIMIT.currentMonthOnly
  } catch {
    // 读失败保留默认勾选态, 保存时后端兜底校验
  }
}

/** 补卡仅限当月开关行内直改: 失败回滚勾选态 + 行内 err (照活体开关同形; 开关启停行内即时回显刻意静默) */
async function onPatchMonthToggle(ev: Event): Promise<void> {
  const next = (ev.target as HTMLInputElement).checked
  patchMonthErr.value = ''
  try {
    await savePatchCardCurrentMonth(next)
    patchMonthOnly.value = PATCH_CARD_LIMIT.currentMonthOnly
  } catch (e) {
    patchMonthOnly.value = !next
    patchMonthErr.value = e instanceof Error ? e.message : '保存失败'
  }
}

/** 补卡时限天数行内直改 (change = 失焦/回车触发): 非法/失败回滚输入框与台账值 + 行内 err */
async function onPatchDaysChange(ev: Event): Promise<void> {
  const input = ev.target as HTMLInputElement
  const next = Number(input.value)
  patchDaysErr.value = ''
  if (input.value.trim() === '' || !Number.isInteger(next) || next < 0) {
    patchDaysErr.value = '补卡时限天数只能是 0 或正整数（0 = 仅当天）'
    input.value = String(PATCH_CARD_LIMIT.days)
    patchDays.value = PATCH_CARD_LIMIT.days
    return
  }
  try {
    await savePatchCardDays(next)
    patchDays.value = PATCH_CARD_LIMIT.days
    input.value = String(PATCH_CARD_LIMIT.days)
  } catch (e) {
    input.value = String(PATCH_CARD_LIMIT.days)
    patchDays.value = PATCH_CARD_LIMIT.days
    patchDaysErr.value = e instanceof Error ? e.message : '保存失败'
  }
}

/** 保存可疑打卡通知接收人: 成功回灌台账规范化值, 失败保留编辑供重试 */
async function saveNotifyReceivers(): Promise<void> {
  if (notifyBusy.value) return
  notifyBusy.value = true
  if (await submitWithToast(() => saveCheckinSuspiciousNotify(notifyIds.value), '可疑打卡通知接收人已保存')) {
    notifyIds.value = [...CHECKIN_SUSPICIOUS_NOTIFY.userIds]
  }
  notifyBusy.value = false
}

/** 打卡需拍照开关行内直改: 失败回滚勾选态 + 行内 err (照字典签原口径) */
async function onPhotoToggle(ev: Event): Promise<void> {
  const next = (ev.target as HTMLInputElement).checked
  photoErr.value = ''
  try {
    await saveCheckinPhoto(next)
    photoRequired.value = CHECKIN_PHOTO.required
  } catch (e) {
    photoRequired.value = !next
    photoErr.value = e instanceof Error ? e.message : '保存失败'
  }
}

/** 打卡定位方式切换: 乐观切态 + 失败回滚 + 行内红字 + 成功回执 */
async function onLocationProviderChange(next: string | string[]): Promise<void> {
  if (typeof next !== 'string') return
  const target: CheckinLocationProvider = next === 'system' ? 'system' : 'amap'
  if (target === locationProvider.value) return
  const prev = locationProvider.value
  locationProvider.value = target
  locationErr.value = ''
  const ok = await submitWithToast(async () => {
    try {
      await saveCheckinLocationProvider(target)
      locationProvider.value = CHECKIN_LOCATION_PROVIDER.provider
    } catch (e) {
      locationProvider.value = prev
      locationErr.value = e instanceof Error ? e.message : '保存失败'
      throw e
    }
  }, '打卡定位方式已保存')
  if (!ok) locationProvider.value = prev
}

/** 打卡需活体开关行内直改: 失败回滚勾选态 + 行内 err */
async function onLivenessToggle(ev: Event): Promise<void> {
  const next = (ev.target as HTMLInputElement).checked
  livenessErr.value = ''
  try {
    await saveCheckinLiveness(next)
    livenessRequired.value = CHECKIN_LIVENESS.required
  } catch (e) {
    livenessRequired.value = !next
    livenessErr.value = e instanceof Error ? e.message : '保存失败'
  }
}

// ──── 列表 (ListPane 无筛选一卡两段, 两段台账服务端分页区内滚、上方钮钉住) ────

function pointIdOf(r: AttendanceCardPointRow): string {
  return r.id
}

const pointCols: OaCol<AttendanceCardPointRow>[] = [
  { key: 'name', title: '名称', strong: true, filterType: 'text' },
  { key: 'addressName', title: '详细地址', filterType: 'text', text: (r) => r.addressName || '—' },
  { key: 'cardRangeM', title: '有效范围', num: true, filterType: 'num', text: (r) => `${r.cardRangeM} 米` },
  { key: 'longitude', title: '经度', num: true, filterType: 'num', text: (r) => r.longitude || '—' },
  { key: 'latitude', title: '纬度', num: true, filterType: 'num', text: (r) => r.latitude || '—' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'wifi', t: 'WiFi', icon: 'link' },
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const pointFilter = useServerTableFilter<AttendanceCardPointRow>({
  cols: () => pointCols,
  total: () => ATT_CARD_POINTS.total,
  topFilterKey: () => pointKeyword.value.trim(),
  immediate: false,
  loadPage: (q) => loadAttendanceCardPoints({
    keyword: pointKeyword.value.trim(),
    page: q.page,
    size: q.pageSize,
    colFilters: q.colFilters,
    sort: q.sort,
  }),
  loadFacets: (colKey, kw, activeFilters) =>
    queryAttendanceCardPointFacets({ keyword: pointKeyword.value.trim() }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取打卡地点失败，请重试', 'err')
  },
})

function onPointAct(row: AttendanceCardPointRow, key: string): void {
  if (key === 'wifi') openPointWifi(row)
  else if (key === 'edit') openPointEdit(row)
  else if (key === 'del') delPointTarget.value = row
}

function wifiIdOf(r: AttendanceCardWifiRow): string {
  return r.id
}

/** WiFi 所属打卡点名 (V297 挂点; 候选台账解析, 未挂点出词面) */
function pointNameOf(id: string): string {
  return id ? (CARD_POINT_OPTIONS.find((p) => p.id === id)?.name ?? '—') : '未挂点'
}

const wifiCols: OaCol<AttendanceCardWifiRow>[] = [
  { key: 'ssid', title: '名称（SSID）', strong: true, filterType: 'text' },
  { key: 'mac', title: 'MAC', filterType: 'text' },
  { key: 'cardPointId', title: '所属打卡点', filterType: 'enum', filterValue: (r) => r.cardPointId, text: (r) => pointNameOf(r.cardPointId) },
  { key: 'createdAt', title: '创建时间', filterType: 'date', text: (r) => r.createdAt || '—' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const wifiFilter = useServerTableFilter<AttendanceCardWifiRow>({
  cols: () => wifiCols,
  total: () => ATT_CARD_WIFIS.total,
  topFilterKey: () => wifiKeyword.value.trim(),
  immediate: false,
  loadPage: async (q) => {
    await loadAttendanceCardWifis({
      keyword: wifiKeyword.value.trim(),
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    wifiFilter.seedLabels(
      'cardPointId',
      CARD_POINT_OPTIONS.map((p) => [p.id, p.name] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryAttendanceCardWifiFacets({ keyword: wifiKeyword.value.trim() }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取打卡 WiFi 失败，请重试', 'err')
  },
})

function onWifiAct(row: AttendanceCardWifiRow, key: string): void {
  if (key === 'edit') openWifiEdit(row)
  else if (key === 'del') delWifiTarget.value = row
}

async function reload(): Promise<void> {
  await Promise.all([
    fetchCardPointOptions().catch(() => {}),
    pointFilter.reload(),
    wifiFilter.reload(),
  ])
}

// ──── 地点 新增/编辑 + 删除 ────
const pointModalOpen = ref(false)
const pointEditRow = ref<AttendanceCardPointRow | null>(null)
function openPointCreate(): void {
  pointEditRow.value = null
  pointModalOpen.value = true
}
function openPointEdit(row: AttendanceCardPointRow): void {
  pointEditRow.value = row
  pointModalOpen.value = true
}
const pointWifiOpen = ref(false)
const pointWifiPoint = ref<AttendanceCardPointRow | null>(null)
function openPointWifi(row: AttendanceCardPointRow): void {
  pointWifiPoint.value = row
  pointWifiOpen.value = true
}
const delPointTarget = ref<AttendanceCardPointRow | null>(null)
const delPointBusy = ref(false)
async function confirmDeletePoint(): Promise<void> {
  const row = delPointTarget.value
  if (!row || delPointBusy.value) return
  delPointBusy.value = true
  if (await submitWithToast(() => deleteAttendanceCardPoint(row.id), '打卡地点已删除')) {
    delPointTarget.value = null
  }
  delPointBusy.value = false
}

// ──── WiFi 新增/编辑 + 删除 ────
const wifiModalOpen = ref(false)
const wifiEditRow = ref<AttendanceCardWifiRow | null>(null)
function openWifiCreate(): void {
  wifiEditRow.value = null
  wifiModalOpen.value = true
}
function openWifiEdit(row: AttendanceCardWifiRow): void {
  wifiEditRow.value = row
  wifiModalOpen.value = true
}
const delWifiTarget = ref<AttendanceCardWifiRow | null>(null)
const delWifiBusy = ref(false)
async function confirmDeleteWifi(): Promise<void> {
  const row = delWifiTarget.value
  if (!row || delWifiBusy.value) return
  delWifiBusy.value = true
  if (await submitWithToast(() => deleteAttendanceCardWifi(row.id), '打卡 WiFi 已删除')) {
    delWifiTarget.value = null
  }
  delWifiBusy.value = false
}

onMounted(() => {
  void reload()
  void loadParams()
  // 选人候选打开即拉 (D4②): 本签每次进签重挂, 静默重拉旧名单留原地兜底
  void loadPersonCandidates().catch(() => {})
})

/** 面板动作把手 (卡内钮行退役): 「新建地点 / 新建 WiFi」钮住考勤页页头 #tab-actions, 直调本面板开窗 */
defineExpose({ openPointCreate, openWifiCreate })
</script>

<template>
  <!-- 面板级滚动壳 (照抽屉「滚动归壳」旧约): 打卡参数卡随配置组长高 (接收人/补卡参数),
       若留在视口帽收缩链里会把 flex-1 min-h-0 的两段台账挤到零高 —— 台账定高地板 + 面板内滚,
       参数卡自然高随壳滚, 页头新建钮仍钉住 -->
  <div class="flex min-h-0 flex-1 flex-col gap-4 overflow-y-auto">
    <!-- 打卡地点 (新建钮上提页头 #tab-actions), 标题留卡上方 (ListPane 无卡头标题槽) -->
    <h2 class="text-[13.5px] font-semibold text-ink">
      打卡地点
    </h2>
    <!-- 定高地板防被参数卡挤零 (表体内滚照旧) -->
    <div class="flex h-[360px] flex-none flex-col">
      <ListPane
        v-model:search="pointKeyword"
        v-model:page="pointFilter.page.value"
        v-model:page-size="pointFilter.pageSize.value"
        v-model:col-filters="pointFilter.colFilters.value"
        v-model:sort="pointFilter.sort.value"
        header-filter
        search-enabled
        search-placeholder="搜索打卡地点/地址…"
        :cols="pointFilter.visibleCols.value"
        :rows="ATT_CARD_POINTS.rows"
        :total="ATT_CARD_POINTS.total"
        :row-key="pointIdOf"
        :conflict-cols="pointFilter.conflictCols.value"
        :facet-loader="pointFilter.facetLoader"
        :filter-epoch="pointFilter.filterEpoch.value"
        empty-text="还没有打卡地点"
        @act="onPointAct"
      />
    </div>

    <!-- 打卡 WiFi: 同上 -->
    <h2 class="text-[13.5px] font-semibold text-ink">
      打卡 WiFi
    </h2>
    <div class="flex h-[360px] flex-none flex-col">
      <ListPane
        v-model:search="wifiKeyword"
        v-model:page="wifiFilter.page.value"
        v-model:page-size="wifiFilter.pageSize.value"
        v-model:col-filters="wifiFilter.colFilters.value"
        v-model:sort="wifiFilter.sort.value"
        header-filter
        search-enabled
        search-placeholder="搜索 SSID / MAC…"
        :cols="wifiFilter.visibleCols.value"
        :rows="ATT_CARD_WIFIS.rows"
        :total="ATT_CARD_WIFIS.total"
        :row-key="wifiIdOf"
        :conflict-cols="wifiFilter.conflictCols.value"
        :facet-loader="wifiFilter.facetLoader"
        :filter-epoch="wifiFilter.filterEpoch.value"
        empty-text="还没有打卡 WiFi"
        @act="onWifiAct"
      />
    </div>

    <!-- 打卡参数 (拍照/活体开关, 自字典签移入; 闸同后端 dict 点) -->
    <h2 class="text-[13.5px] font-semibold text-ink">
      打卡参数
    </h2>
    <div class="card card-pad space-y-2">
      <label class="flex items-center gap-2 text-[13px]">
        <input
          class="h-4 w-4 accent-accent"
          type="checkbox"
          :checked="photoRequired"
          :disabled="!auth.hasPoint(PT['dict'])"
          @change="onPhotoToggle"
        >
        打卡需拍照（关闭后范围内打卡免拍照；外勤打卡仍必须拍照）
      </label>
      <div
        v-if="photoErr !== ''"
        class="text-[12px] text-danger"
      >
        {{ photoErr }}
      </div>
      <label class="flex items-center gap-2 text-[13px]">
        <input
          class="h-4 w-4 accent-accent"
          type="checkbox"
          :checked="livenessRequired"
          :disabled="!auth.hasPoint(PT['dict'])"
          @change="onLivenessToggle"
        >
        打卡需活体（关闭后跳过活体检测；活体效果仍取决于人脸通道配置）
      </label>
      <div
        v-if="livenessErr !== ''"
        class="text-[12px] text-danger"
      >
        {{ livenessErr }}
      </div>
      <div class="space-y-1.5 border-t border-line pt-2">
        <div class="text-[13px]">
          定位方式
        </div>
        <OaChoiceField
          type="radio"
          name="checkin-location-provider"
          layout="row"
          :options="LOCATION_PROVIDER_OPTIONS"
          :model-value="locationProvider"
          :disabled="!auth.hasPoint(PT['dict'])"
          @update:model-value="onLocationProviderChange"
        />
        <div
          v-if="locationErr !== ''"
          class="text-[12px] text-danger"
        >
          {{ locationErr }}
        </div>
      </div>
      <!-- 可疑打卡通知接收人 (2026-12-07 可疑卡通知刀): 有 dict 点才见配置块, 空名单 = 回落 hr 角色 -->
      <div
        v-if="auth.hasPoint(PT['dict'])"
        class="space-y-1.5 border-t border-line pt-2"
      >
        <div class="text-[13px]">
          可疑打卡通知接收人（未配置时默认推送给人事 hr 角色启用账号）
        </div>
        <MultiSelect
          v-model="notifyIds"
          class="w-full"
          :options="notifyOpts"
          placeholder="打字搜索接收人，可多选"
          empty-text="没有可选的启用账号 —— 候选是绑定且启用的在册真人"
        />
        <button
          class="btn primary"
          :disabled="notifyBusy"
          @click="saveNotifyReceivers"
        >
          保存接收人
        </button>
      </div>
      <!-- 补卡时限/仅限当月 (2026-12-15 补卡时限刀): 全局默认, 组级「可补最近几天」优先; 闸同 dict 点 -->
      <div class="flex items-center gap-2 border-t border-line pt-2 text-[13px]">
        <span>补卡时限（天）</span>
        <input
          class="inp h-9 w-24 text-[13px]"
          type="number"
          min="0"
          step="1"
          :value="patchDays"
          :disabled="!auth.hasPoint(PT['dict'])"
          @change="onPatchDaysChange"
        >
        <span class="text-[11.5px] text-ink-3">0 = 仅当天；考勤组级「可补最近几天」优先，留空跟此值</span>
      </div>
      <div
        v-if="patchDaysErr !== ''"
        class="text-[12px] text-danger"
      >
        {{ patchDaysErr }}
      </div>
      <label class="flex items-center gap-2 text-[13px]">
        <input
          class="h-4 w-4 accent-accent"
          type="checkbox"
          :checked="patchMonthOnly"
          :disabled="!auth.hasPoint(PT['dict'])"
          @change="onPatchMonthToggle"
        >
        补卡仅限当月（开启后不能补上个月的卡）
      </label>
      <div
        v-if="patchMonthErr !== ''"
        class="text-[12px] text-danger"
      >
        {{ patchMonthErr }}
      </div>
    </div>

    <AttendanceCardPointModal
      v-model:open="pointModalOpen"
      :edit-row="pointEditRow"
    />
    <AttendanceCardPointWifiDrawer
      v-model:open="pointWifiOpen"
      :point="pointWifiPoint"
      @saved="reload"
    />
    <AttendanceCardWifiModal
      v-model:open="wifiModalOpen"
      :edit-row="wifiEditRow"
    />

    <ConfirmBox
      v-if="delPointTarget"
      title="删除打卡地点"
      :consequence="`将删除打卡地点「${delPointTarget.name}」。`"
      ok-text="确认删除"
      :busy="delPointBusy"
      @close="delPointTarget = null"
      @ok="confirmDeletePoint"
    />
    <ConfirmBox
      v-if="delWifiTarget"
      title="删除打卡 WiFi"
      :consequence="`将删除 WiFi「${delWifiTarget.ssid}」（${delWifiTarget.mac}）。`"
      ok-text="确认删除"
      :busy="delWifiBusy"
      @close="delWifiTarget = null"
      @ok="confirmDeleteWifi"
    />
  </div>
</template>
