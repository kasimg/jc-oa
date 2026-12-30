<script setup lang="ts">
// 系统管理·渠道管理页签 — M1 自 /system 页整块搬入 (只动容器, 行为零变化)
import { onMounted, ref, shallowRef } from 'vue'
import SysChannelModal from '@/components/SysChannelModal.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import {
  INLAND_MSG_LOCK,
  SYS_CHANNELS,
  syncSystemFromApi,
  toggleChannel,
  type SysChannel,
} from '@/data/system'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const channels = ref<SysChannel[]>([...SYS_CHANNELS])
const showChannelModal = ref(false)
const toggling = ref('')
const chanErr = ref('')
// P2 按钮闸 (刀5-F2): 行内启停走 /system/channelToggle, writeAcl 点 channel 与树点 act:channel 同名
const auth = useAuthStore()

// 渠道表 (刀3批5 迁 OaTable): 状态色点格走 cell 槽, 启停钮收编 actions (busy 词面「提交中…」随 acts 派生);
// 原无分页迁后带统一分页 (批1 口径); 原表外置空态词面搬 empty-text
const page = shallowRef(1)
const pageSize = shallowRef(20)
const chanActs = (c: SysChannel): OaRowAct[] =>
  auth.hasPoint(PT['channel'])
    ? [{
        k: 'toggle',
        t: toggling.value === c.name ? '提交中…' : c.enabled ? '停用' : '启用',
        icon: c.enabled ? 'lock' : 'play', danger: c.enabled,
        disabled: toggling.value === c.name,
      }]
    : []
const chanCols: OaCol<SysChannel>[] = [
  { key: 'name', title: '渠道名称', strong: true, filterType: 'text' },
  { key: 'type', title: '类型', filterType: 'enum' },
  { key: 'note', title: '用途', filterType: 'text', filterValue: (c) => c.note || '', tdClass: 'max-w-[220px] truncate', tip: (c) => c.note },
  { key: 'status', title: '状态', filterType: 'enum', filterValue: (c) => (c.enabled ? '启用' : '停用') },
  { key: 'acts', title: '操作', type: 'actions', acts: chanActs },
]
function onChanAct(c: SysChannel, key: string): void {
  if (key === 'toggle') void onChannelToggled(c)
}

// bootstrap 预取与页容器共用同一单飞 Promise, 换水后重建本地表格
onMounted(async () => {
  try {
    await syncSystemFromApi()
  } catch {
    // 失败文案由页容器的横幅回显, 这里照旧用 mock 快照
  }
  channels.value = [...SYS_CHANNELS]
})

async function onChannelToggled(c: SysChannel): Promise<void> {
  if (toggling.value) return
  // 站内消息按名称拦 (F118 · SRC System.vue:212 同判据同文), 行内红字回显不进 busy 态
  if (c.name === '站内消息') {
    chanErr.value = INLAND_MSG_LOCK
    toast(INLAND_MSG_LOCK, 'err')
    return
  }
  const wasEnabled = c.enabled // await 前抓翻转前状态, 防 mock 轨原地改致成功文案方向反 (T3 坑)
  toggling.value = c.name
  chanErr.value = ''
  try {
    await toggleChannel(c.name)
    channels.value = [...SYS_CHANNELS]
    toast(wasEnabled ? `已停用「${c.name}」` : `已启用「${c.name}」`)
  } catch (e) {
    chanErr.value = e instanceof Error ? e.message : String(e)
    toast(chanErr.value, 'err')
  } finally {
    toggling.value = ''
  }
}
function onChannelSaved(): void {
  showChannelModal.value = false
  chanErr.value = ''
  channels.value = [...SYS_CHANNELS]
}
// 新增渠道钮住页头 (容器), 经 ref 调进来
function openCreate(): void {
  showChannelModal.value = true
}
defineExpose({ openCreate })
</script>

<template>
  <div>
    <div class="card mt-4">
      <div class="px-[18px] pb-3 pt-4">
        <div class="text-[15px] font-bold">
          渠道管理
        </div>
      </div>
      <div class="border-t border-line">
        <OaTable
          v-model:page="page"
          v-model:page-size="pageSize"
          header-filter
          :cols="chanCols"
          :rows="channels"
          :row-key="(c: SysChannel) => c.name"
          empty-text="还没有外部渠道 —— 站内消息不受影响，照常发。"
          @act="onChanAct"
        >
          <template #cell-type="{ row }">
            <span class="tag-chip">{{ row.type }}</span>
          </template>
          <template #cell-status="{ row }">
            <span class="inline-flex items-center gap-1.5">
              <span
                class="h-1.5 w-1.5 rounded-full"
                :class="row.enabled ? 'bg-up' : 'bg-ink-3'"
              />
              {{ row.enabled ? '启用' : '停用' }}
            </span>
          </template>
        </OaTable>
        <div
          v-if="chanErr"
          class="border-t border-line px-[18px] py-2.5 text-[12.5px] font-semibold text-down"
        >
          {{ chanErr }}
        </div>
      </div>
    </div>

    <SysChannelModal
      :open="showChannelModal"
      @close="showChannelModal = false"
      @saved="onChannelSaved"
    />
  </div>
</template>
