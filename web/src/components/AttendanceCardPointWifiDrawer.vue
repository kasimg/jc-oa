<script setup lang="ts">
// 打卡点 WiFi 挂接抽屉 — 查看已挂该点的 WiFi (取消挂接) + 从未挂点 WiFi 中挂接到该点。
// 只改 cardPointId 挂接关系 (saveAttendanceCardWifi 保留 ssid/mac), 不新建不删除 WiFi
// (新建/删除仅在「打卡 WiFi」段)。照 AttendanceSpecialDayDrawer 行抽屉先例; ref 态避重置守卫。
import { ref, shallowRef, watch } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import {
  CARD_WIFI_OPTIONS, fetchCardWifiOptions, saveAttendanceCardWifi,
  type AttendanceCardPointRow, type AttendanceCardWifiRow,
} from '@/data/attendanceconfig'
import { readWithToast, submitWithToast } from '@/stores/toast'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  /** 目标打卡点 (列表「WiFi」传入); null = 未选中 */
  point?: AttendanceCardPointRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const linked = ref<AttendanceCardWifiRow[]>([])
const unlinked = ref<AttendanceCardWifiRow[]>([])
const loading = ref(false)
const busyId = ref('')
const linkedPage = shallowRef(1)
const unlinkedPage = shallowRef(1)
const pageSize = shallowRef(20)

const linkedCols: OaCol<AttendanceCardWifiRow>[] = [
  { key: 'ssid', title: '名称（SSID）', strong: true },
  { key: 'mac', title: 'MAC' },
  { key: 'op', title: '操作', width: 'w-[100px]', type: 'actions', acts: (r) => [{ k: 'unlink', t: '取消挂接', icon: 'x', disabled: busyId.value === r.id }] },
]
const unlinkedCols: OaCol<AttendanceCardWifiRow>[] = [
  { key: 'ssid', title: '名称（SSID）', strong: true },
  { key: 'mac', title: 'MAC' },
  { key: 'op', title: '操作', width: 'w-[100px]', type: 'actions', acts: (r) => [{ k: 'link', t: '挂到该点', icon: 'link', disabled: busyId.value === r.id }] },
]

const reloadSeq = reqSeq()

async function reload(): Promise<void> {
  const id = props.point?.id
  if (!id) {
    linked.value = []
    unlinked.value = []
    return
  }
  const my = reloadSeq.next()
  loading.value = true
  await readWithToast(async () => {
    await fetchCardWifiOptions()
    if (!reloadSeq.isLatest(my)) return
    linked.value = CARD_WIFI_OPTIONS.filter((w) => w.cardPointId === id)
    unlinked.value = CARD_WIFI_OPTIONS.filter((w) => !w.cardPointId)
  }, '读取打卡 WiFi 失败，请重试')
  loading.value = false
}

watch(() => [open.value, props.point?.id] as const, ([isOpen]) => {
  if (isOpen) {
    linkedPage.value = 1
    unlinkedPage.value = 1
    void reload()
  }
}, { immediate: true })

/** 改挂接关系 (只动 cardPointId, 保留 ssid/mac): 挂到该点 / 取消挂接 (置空, 不删 WiFi) */
async function relink(w: AttendanceCardWifiRow, cardPointId: string, msg: string): Promise<void> {
  if (busyId.value) return
  busyId.value = w.id
  if (await submitWithToast(() => saveAttendanceCardWifi({ id: w.id, ssid: w.ssid, mac: w.mac, cardPointId }), msg)) {
    emit('saved')
    await reload()
  }
  busyId.value = ''
}

function onLinkedAct(r: AttendanceCardWifiRow, k: string): void {
  if (k === 'unlink') void relink(r, '', '已取消挂接')
}
function onUnlinkedAct(r: AttendanceCardWifiRow, k: string): void {
  const id = props.point?.id
  if (k === 'link' && id) void relink(r, id, 'WiFi 已挂到该打卡点')
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="`打卡 WiFi · ${point?.name ?? ''}`"
    @close="open = false"
  >
    <div class="mt-4 space-y-4">
      <p class="text-[12px] text-ink-3">
        此处只调整 WiFi 挂接关系，不新建 / 删除 WiFi。
      </p>

      <!-- 已挂该点 -->
      <section>
        <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
          已挂该点 WiFi（{{ linked.length }}）
        </div>
        <p
          v-if="loading"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          加载中…
        </p>
        <p
          v-else-if="!linked.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          该点暂无挂接 WiFi
        </p>
        <OaTable
          v-else
          v-model:page="linkedPage"
          v-model:page-size="pageSize"
          :cap="false"
          :cols="linkedCols"
          :rows="linked"
          :row-key="(r: AttendanceCardWifiRow) => r.id"
          @act="onLinkedAct"
        />
      </section>

      <!-- 未挂点 (可挂接) -->
      <section>
        <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
          未挂点 WiFi（可挂到该点，{{ unlinked.length }}）
        </div>
        <p
          v-if="!loading && !unlinked.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          暂无未挂点 WiFi
        </p>
        <OaTable
          v-else-if="!loading"
          v-model:page="unlinkedPage"
          v-model:page-size="pageSize"
          :cap="false"
          :cols="unlinkedCols"
          :rows="unlinked"
          :row-key="(r: AttendanceCardWifiRow) => r.id"
          @act="onUnlinkedAct"
        />
      </section>
    </div>
    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>