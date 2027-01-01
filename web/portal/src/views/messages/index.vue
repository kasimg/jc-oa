<script setup lang="ts">
// 门户消息中心 — 对照 docs/shots/sync/sync-ref-portal-messages.png
// 左「全部消息」列表 + 右「自动触发节点」「推送渠道」卡；「去处理」按消息类型跳门户内页
// 数据与主站同一份 src/data/messages (GET /api/messages, 后端按会话 receiver 过滤):
// 供应商账号收到的结算流转通知就是后台 NotifyWriteService 写进 sys_message 的行。
import { Check, Send } from 'lucide-vue-next'
import { computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { messagesSorted } from '@/biz/messages'
import { MSGS, ensureMsgsBoot, markAllRead, markRead, unreadCount, type Msg } from '@/data/messages'
import { toast } from '@/stores/toast'
import DataLoadBanner from '@/components/DataLoadBanner.vue'

const router = useRouter()

// 供应商侧自动触发的通知节点(供应商词面): 待你确认 → 已结算可发起 → 待上传材料 → 付款结果
const TRIGGER_NODES = ['结算申请待你确认', '结算申请已结算', '结算单待上传材料', '付款结果通知']

const sorted = computed(() => messagesSorted(MSGS))
/** 未读数: data 层已是 computed (MSGS 变更自动跟随), 模板自动解包 */
const unread = unreadCount

onMounted(() => {
  // 门户只认后端真相: 空表就展示「没有消息」, 不播主站演示种子 (否则真缺通知时被假消息盖住)
  void ensureMsgsBoot()
})

async function readAll(): Promise<void> {
  try {
    await markAllRead()
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}

/** 站内信 link 由后端路由行直出 (/portal/settle); mock 种子的裸路径兜到门户内页 */
function portalLink(link: string): string {
  if (link.startsWith('/portal')) return link
  return link.includes('settle') ? '/portal/settle' : '/portal/messages'
}

async function goHandle(m: Msg): Promise<void> {
  try {
    await markRead(m.id)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
  void router.push(portalLink(m.link))
}
</script>

<template>
  <div class="page-bounded">
    <div class="flex items-center justify-between gap-4">
      <p class="min-w-0 text-[13px] text-ink-3">
        站内消息一定会发 · 外部渠道可叠加 · 每个人只看得到发给自己的消息
      </p>
      <button
        class="btn shrink-0"
        @click="readAll"
      >
        <Check class="h-[15px] w-[15px]" /> 全部已读
      </button>
    </div>

    <DataLoadBanner
      tag="msg"
      class="mt-4"
      :retry="() => { void ensureMsgsBoot() }"
    />

    <div class="mt-5 grid grid-cols-1 items-start gap-4 lg:grid-cols-[1fr_380px]">
      <div class="card">
        <div class="flex items-center justify-between border-b border-line px-[18px] pb-3 pt-4">
          <span class="text-[15px] font-bold">全部消息</span>
          <span class="badge down">{{ unread }} 条未读</span>
        </div>
        <div
          v-for="m in sorted"
          :key="m.id"
          class="flex items-start gap-3 border-b border-line px-[18px] py-[14px] last:border-0"
        >
          <span class="mt-[2px] grid h-9 w-9 shrink-0 place-items-center rounded-full bg-accent-soft text-accent">
            <Send class="h-[16px] w-[16px]" />
          </span>
          <div class="min-w-0 flex-1">
            <div class="flex items-center gap-2">
              <span
                class="truncate text-[13.5px] font-semibold"
                :class="m.read ? 'text-ink-2' : 'text-ink'"
              >{{ m.title }}</span>
              <span class="badge info shrink-0">{{ m.type }}</span>
            </div>
            <p class="mt-1 truncate text-[12.5px] text-ink-3">
              {{ m.body }}
            </p>
          </div>
          <div class="flex shrink-0 items-center gap-3 pt-[3px]">
            <button
              class="btn sm"
              @click="goHandle(m)"
            >
              去处理
            </button>
            <span class="text-[12px] text-ink-3">{{ m.at }}</span>
          </div>
        </div>
        <div
          v-if="!MSGS.length"
          class="px-6 py-[72px] text-center text-[13px] text-ink-3"
        >
          没有消息
        </div>
      </div>

      <div class="flex flex-col gap-4">
        <div class="card">
          <div class="border-b border-line px-[18px] pb-3 pt-4 text-[15px] font-bold">
            自动触发节点
          </div>
          <div class="pb-2 pt-1">
            <div
              v-for="node in TRIGGER_NODES"
              :key="node"
              class="flex items-center justify-between border-b border-line px-[18px] py-[11px] last:border-0"
            >
              <span class="text-[13px]">{{ node }}</span>
              <span class="badge up">已启用</span>
            </div>
          </div>
        </div>

        <div class="card">
          <div class="border-b border-line px-[18px] pb-3 pt-4 text-[15px] font-bold">
            推送渠道
          </div>
          <div class="px-[18px] py-4 text-[12.5px] leading-[1.7] text-ink-3">
            还没有配置外部渠道 —— 站内消息不受影响
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
