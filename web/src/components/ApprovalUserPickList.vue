<script setup lang="ts">
// 发起弹窗选人列表 (审批解耦刀收编): 抄送人与审批链手选两块同构 —— 下拉候选 +
// 已选列表 (可移出), 收成一件喂两处 (红线 G: 同语义两处必须收敛)。
// 2026-11-05 一步到位刀: 选中即入列 (免「加入链」两步交互, 消除「选了却没生效」歧义),
// 候选 2026-11-07 起吃 personSource 账号域 PERSON_ACCOUNTS (绑定且启用的在册真人,
// 打开重拉由父级 ApprovalApplyModal 挂), 读失败显原因留旧名单兜底; 选取去重, 上限外禁加。
// 2026-11-18 自选追加范围刀: allowedUserIds 非 null 时候选只出允许集内成员 (null/缺省 = 不限;
// 仅渲染处过滤, 数据源与控件不变) —— 审批/抄送两队列各传各的允许集, 互不串用。
import { computed, ref, watch } from 'vue'
import { X } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import { BOOT_ERRORS } from '@/data/helpers'
import { PERSON_ACCOUNTS } from '@/data/personSource'

const props = defineProps<{
  /** 人数上限 (抄送 20 / 链 10, 上限外禁加) */
  max: number
  /** 下拉占位词（（选择抄送人）/（选择审批人）） */
  placeholder: string
  /** 列表项带序号前缀 (审批链「1. 名」形态) */
  numbered?: boolean
  /** 移出按钮 title */
  removeTitle: string
  /** 自选追加允许集 (sys_user id 数组; null/缺省 = 不限 = 全量候选) */
  allowedUserIds?: string[] | null
}>()

/** 已选 sys_user id 列表 (顺序即语义; 直改引用交给 v-model) */
const ids = defineModel<string[]>({ required: true })

const pickId = ref('')

/** 允许集查表 (null = 不限); 候选过滤只在渲染处, 台账与控件形状不变 */
const allowedSet = computed<Set<string> | null>(() =>
  props.allowedUserIds ? new Set(props.allowedUserIds) : null)

/** 允许集收窄 (切型/flowdef 重拉) 与初挂载时清掉越界已选, 避免提交必撞 APR-1135/1136 */
watch(allowedSet, (set) => {
  if (!set) return
  const next = ids.value.filter((id) => set.has(id))
  if (next.length !== ids.value.length) ids.value = next
}, { immediate: true })

/** 候选下拉 (2026-11-05 统一刀换装 OaSelect): 头部空值槽 = 占位词 (add 判 !pickId 即「未选」), 词面 名（#id）照原 */
const candidateOpts = computed(() => [
  { v: '', t: props.placeholder },
  ...PERSON_ACCOUNTS
    .filter((r) => !allowedSet.value || allowedSet.value.has(r.userId))
    .map((r) => ({ v: r.userId, t: `${r.nickname}（#${r.userId}）` })),
])

/** 选中即入列 (change 即加, 免按钮; 上限外/重复禁加, 下拉一律复位到占位词) */
function add(): void {
  if (!pickId.value) return
  const picked = pickId.value
  pickId.value = ''
  if (ids.value.length >= props.max || ids.value.includes(picked)) return
  ids.value = [...ids.value, picked]
}

function removeAt(i: number): void {
  ids.value = ids.value.filter((_, idx) => idx !== i)
}

const nameOf = (id: string): string =>
  PERSON_ACCOUNTS.find((r) => r.userId === id)?.nickname ?? `用户 #${id}`
</script>

<template>
  <div>
    <!-- 选中即入列: OaSelect 无 change 事件, v-model 先落值再直挂 add (add 读 pickId 并复位到占位词) -->
    <OaSelect
      v-if="PERSON_ACCOUNTS.length"
      v-model="pickId"
      class="w-full"
      size="md"
      :title="ids.length >= max ? `已达上限 ${max} 人` : placeholder"
      :options="candidateOpts"
      @update:model-value="add"
    />
    <p
      v-else
      class="text-[11.5px] text-ink-3"
    >
      {{ BOOT_ERRORS.personCandidates
        ? `候选读取失败：${BOOT_ERRORS.personCandidates}（可跳过，或稍后重开弹窗重试）`
        : '候选加载中…' }}
    </p>
    <ol
      v-if="ids.length"
      class="mt-2 space-y-1.5"
    >
      <li
        v-for="(id, i) in ids"
        :key="`${id}-${i}`"
        class="flex items-center justify-between rounded-[8px] border border-line px-3 py-1.5 text-[12.5px]"
      >
        <span class="text-ink">{{ numbered ? `${i + 1}. ${nameOf(id)}` : nameOf(id) }}</span>
        <button
          class="icon-btn"
          :title="removeTitle"
          @click="removeAt(i)"
        >
          <X class="h-3.5 w-3.5" />
        </button>
      </li>
    </ol>
  </div>
</template>
