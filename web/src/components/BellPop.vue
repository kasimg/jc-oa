<script setup lang="ts">
// 顶栏铃铛浮层 — 照 SRC components/BellPop.vue:20-64 (原站 BR-MSG-11)，主站与门户共用这一个组件。
// 铃铛从前是个直达链接：点一下整页跳到消息中心，正在填的表单就没了。先给「最近 8 条」的浮层，
// 看一眼就能决定要不要真的跳过去。排序吃 biz/messages 的同一份函数（bellRows），
// 两处各写一遍排序是「浮层里的第一条不是列表里的第一条」的根源。
// 尺寸与形状照 docs/reference/original.css 的 .bell-pop / .bell-item / .bell-more 真实规则抄：
// width 340、top calc(--topbar 60px − 6px)=54px、right 26px、radius 14、列表 max-height min(52vh,420px)。
// 未读整行极淡底色（.bell-item.unread）沿用契约 §5-B7 的既有裁决不搬：本仓一律用未读点 + 标题浓淡。
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { bellRows, type BellRow } from '@/biz/messages'
import NotifyBadge from '@/components/NotifyBadge.vue'

const props = defineProps<{ rows: BellRow[], allPath: string }>()
const emit = defineEmits<{ close: [], pick: [row: BellRow] }>()

const router = useRouter()
const list = computed(() => bellRows(props.rows))

/* 点外面关掉：监听下一拍才挂 —— 同一次点击既打开又关闭的话，浮层永远弹不出来 */
const onDoc = (): void => emit('close')
onMounted(() => setTimeout(() => document.addEventListener('click', onDoc), 0))
onBeforeUnmount(() => document.removeEventListener('click', onDoc))

function showAll(): void {
  emit('close')
  void router.push(props.allPath)
}

/** 点条目：先收浮层再交给壳子跳转 (SRC pick 的 emit('close') 在前 —— 浮层留在原地会盖住目标页) */
function pick(m: BellRow): void {
  emit('close')
  emit('pick', m)
}
</script>

<template>
  <!-- 点浮层内部不关：要能在里面挨条看完再决定跳不跳 -->
  <div
    class="absolute right-[26px] top-[54px] z-[var(--z-popover)] w-[340px] overflow-hidden rounded-lg border border-line bg-panel shadow-overlay"
    data-test="bell-pop"
    @click.stop
  >
    <div class="flex items-center border-b border-line px-[14px] py-[11px] text-[13px]">
      <b>消息</b>
    </div>
    <div class="max-h-[min(52vh,420px)] overflow-y-auto">
      <div
        v-for="m in list"
        :key="m.id"
        class="cursor-pointer border-b border-line px-[14px] py-[10px] hover:bg-panel-2"
        data-test="bell-item"
        @click="pick(m)"
      >
        <div class="flex items-center gap-[6px]">
          <NotifyBadge v-if="!m.read" />
          <span
            class="truncate text-[13px] font-semibold"
            :class="m.read ? 'text-ink-2' : 'text-ink'"
          >{{ m.title }}</span>
        </div>
        <div
          v-if="m.body"
          class="mt-[2px] line-clamp-2 text-[12px] leading-[1.6] text-ink-3"
        >
          {{ m.body }}
        </div>
        <div class="mt-1 text-[11px] text-ink-3">
          {{ m.type }} · {{ m.at || m.createdAt || '' }}
        </div>
      </div>
      <div
        v-if="!list.length"
        class="px-[14px] py-[22px] text-center text-[12px] text-ink-3"
      >
        没有消息
      </div>
    </div>
    <button
      class="block w-full cursor-pointer border-0 bg-panel-2 px-0 py-[10px] text-[12px] font-semibold text-accent"
      data-test="bell-all"
      @click="showAll"
    >
      查看全部消息
    </button>
  </div>
</template>
