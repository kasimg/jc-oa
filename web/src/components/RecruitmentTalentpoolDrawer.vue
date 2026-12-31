<script setup lang="ts">
// 人才库详情抽屉 — 池位信息 + 原候选人档案 + 漏斗流转轨迹 (只读引用)
// 数据单源后端 GET /api/recruitment/talentpool (rows = {pool, candidate, stageLogs[]});
// 轨迹 id 升序 = 时间正序, 与候选人详情抽屉同构回显 —— 终局档不可逆 (后端 REC-1022),
// 本层只给看, 不提供任何「转候选人重新跟进」入口 (后端显式不做, 后置登记 recruitment.md 回填)。
import { ref, watch } from 'vue'
import { ArrowRight, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import {
  fetchRecruitmentTalentpoolDetail, stageBadge,
  type RecruitmentCandidateRow, type RecruitmentStageLogRow, type RecruitmentTalentpoolRow,
} from '@/data/recruitment'
import { reqSeq } from '@/utils/reqSeq'
import { toast } from '@/stores/toast'

const props = defineProps<{
  /** 目标池位行 (列表「详情」传入, 只吃 id 再拉详情); null = 未选中 */
  pool?: RecruitmentTalentpoolRow | null
}>()
const open = defineModel<boolean>('open', { default: false })

const detail = ref<{ pool: RecruitmentTalentpoolRow; candidate: RecruitmentCandidateRow; stageLogs: RecruitmentStageLogRow[] } | null>(null)
const loading = ref(false)
const detailSeq = reqSeq()

async function loadDetail(): Promise<void> {
  const id = props.pool?.id
  if (!id) {
    detail.value = null
    return
  }
  const my = detailSeq.next()
  loading.value = true
  try {
    const d = await fetchRecruitmentTalentpoolDetail(id)
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中池位
    detail.value = d
  } catch (e) {
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到失败不再弹错
    toast(e instanceof Error && e.message ? e.message : '读取人才库详情失败，请重试', 'err')
    detail.value = null
  } finally {
    if (detailSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
  }
}

watch(() => [open.value, props.pool?.id] as const, ([isOpen]) => {
  if (isOpen) void loadDetail()
}, { immediate: true })
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="`人才库详情 · ${detail?.pool.candidateName || pool?.candidateName || ''}`"
    @close="open = false"
  >
    <template #subtitle>
      终局档不可逆。
    </template>

    <div class="mt-4 space-y-4">
      <p
        v-if="loading"
        class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
      >
        加载中…
      </p>
      <p
        v-else-if="!detail"
        class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
      >
        暂无池位详情（读取失败，或该记录已出池）
      </p>
      <template v-else>
        <!-- 池位信息 -->
        <section class="rounded-[10px] border border-line p-3">
          <div class="mb-2 text-[12.5px] font-semibold text-ink">
            池位信息
          </div>
          <dl class="grid grid-cols-2 gap-x-4 gap-y-2 text-[12.5px]">
            <div>
              <dt class="text-ink-3">
                入池时间
              </dt>
              <dd class="mt-0.5 text-ink">
                {{ detail.pool.joinedAt || '—' }}
              </dd>
            </div>
            <div>
              <dt class="text-ink-3">
                入池时档位
              </dt>
              <dd class="mt-0.5">
                <span
                  class="badge"
                  :class="stageBadge(detail.pool.status)"
                >{{ detail.pool.statusText || '—' }}</span>
              </dd>
            </div>
          </dl>
          <div
            v-if="detail.pool.tags.length"
            class="mt-2 flex flex-wrap gap-1.5"
          >
            <span
              v-for="t in detail.pool.tags"
              :key="t"
              class="tag-chip"
            >{{ t }}</span>
          </div>
          <p
            v-if="detail.pool.remark"
            class="mt-2 border-t border-line pt-2 text-[12.5px] leading-[1.7] text-ink-2"
          >
            入池备注：{{ detail.pool.remark }}
          </p>
        </section>

        <!-- 原候选人档案 -->
        <section class="rounded-[10px] border border-line p-3">
          <div class="mb-2 text-[12.5px] font-semibold text-ink">
            原候选人档案
          </div>
          <dl class="grid grid-cols-2 gap-x-4 gap-y-2 text-[12.5px]">
            <div>
              <dt class="text-ink-3">
                手机号
              </dt>
              <dd class="mt-0.5 font-semibold text-ink">
                {{ detail.candidate.mobile || '—' }}
              </dd>
            </div>
            <div>
              <dt class="text-ink-3">
                意向职位
              </dt>
              <dd class="mt-0.5 text-ink">
                {{ detail.candidate.intentPosition || '—' }}
              </dd>
            </div>
            <div>
              <dt class="text-ink-3">
                投递渠道
              </dt>
              <dd class="mt-0.5 text-ink">
                {{ detail.candidate.channelName || '—' }}
              </dd>
            </div>
            <div>
              <dt class="text-ink-3">
                投递日期
              </dt>
              <dd class="mt-0.5 text-ink">
                {{ detail.candidate.applyDate || '—' }}
              </dd>
            </div>
          </dl>
        </section>

        <!-- 漏斗轨迹只读引用 -->
        <section>
          <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
            漏斗轨迹（{{ detail.stageLogs.length }}，只读引用）
          </div>
          <p
            v-if="!detail.stageLogs.length"
            class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
          >
            该候选人没有流转留痕行
          </p>
          <ol
            v-else
            class="space-y-2"
          >
            <li
              v-for="log in detail.stageLogs"
              :key="log.id"
              class="flex flex-wrap items-center gap-1.5 text-[12.5px]"
            >
              <span
                v-if="log.fromStatus !== null"
                class="text-ink-3"
              >{{ log.fromStatusText }}</span>
              <ArrowRight
                v-if="log.fromStatus !== null"
                class="h-3.5 w-3.5 text-ink-3"
              />
              <span
                class="badge"
                :class="stageBadge(log.toStatus)"
              >{{ log.toStatusText }}</span>
              <span class="ml-auto text-[11.5px] text-ink-3">{{ log.createdAt }}</span>
              <p
                v-if="log.remark"
                class="w-full text-[12px] leading-[1.6] text-ink-2"
              >
                {{ log.remark }}
              </p>
            </li>
          </ol>
        </section>
      </template>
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
