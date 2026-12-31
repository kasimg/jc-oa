<script setup lang="ts">
// 候选人详情抽屉 — 基本档案 + 漏斗流转轨迹时间线 (append-only 留痕回显) + 该候选人面试列表 + 该候选人 Offer 历史
// 轨迹真值单源后端 GET /api/recruitment/candidate (stageLogs id 升序 = 时间正序);
// 建档行 fromStatus=null 只显「→ 待初筛」, 每条挂时刻与备注 (动因)。
// 面试段单源 GET /api/recruitment/candidate-interviews (时刻升序 = 轮次序, 一轮一条)。
// Offer 段单源 GET /api/recruitment/candidate-offers (id 升序 = 签发时序, 撤回重签的旧行留档可查)。
// 只读抽屉: 写动作 (流转/编辑/删除/排面/签发) 留在列表行按钮, 本层不重复挂钮 (红线 G YAGNI)。
import { ref, shallowRef, watch } from 'vue'
import { ArrowRight, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import {
  fetchCandidateInterviews, fetchCandidateOffers, fetchRecruitmentCandidateDetail,
  interviewStatusBadge, offerStatusBadge, stageBadge,
  type RecruitmentCandidateRow, type RecruitmentInterviewRow, type RecruitmentOfferRow, type RecruitmentStageLogRow,
} from '@/data/recruitment'
import { reqSeq } from '@/utils/reqSeq'
import { toast } from '@/stores/toast'

const props = defineProps<{
  /** 目标候选行 (列表「详情」传入, 只吃 id 再拉详情); null = 未选中 */
  candidate?: RecruitmentCandidateRow | null
}>()
const open = defineModel<boolean>('open', { default: false })

const detail = ref<RecruitmentCandidateRow | null>(null)
const stageLogs = ref<RecruitmentStageLogRow[]>([])
const interviews = ref<RecruitmentInterviewRow[]>([])
const offers = ref<RecruitmentOfferRow[]>([])
const loading = ref(false)
const detailSeq = reqSeq()

// ──── 两表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带统一分页
// (批2 详情子表先例), 换候选人回第一页; 原自绘轻量表随壳统一 .tbl 形态 (批5 board 先例);
// Offer 状态徽标悬浮意见走 tip; loading/空态外置分支照原保留 (空态词面原位) ────
const ivPage = shallowRef(1)
const ivPageSize = shallowRef(20)
const ofPage = shallowRef(1)
const ofPageSize = shallowRef(20)
watch(() => props.candidate, () => { ivPage.value = 1; ofPage.value = 1 })
const ivCols: OaCol<RecruitmentInterviewRow>[] = [
  { key: 'interviewAt', title: '时间', tdClass: 'text-ink-2', text: (iv) => iv.interviewAt },
  { key: 'wayText', title: '形式', tdClass: 'text-ink-2', text: (iv) => iv.wayText || '—' },
  { key: 'status', title: '状态', type: 'badge', text: (iv) => iv.statusText, tone: (iv) => interviewStatusBadge(iv.status) },
  { key: 'opinion', title: '意见/备注', tdClass: 'text-ink-2', text: (iv) => iv.opinion || iv.remark || '—' },
]
const ofCols: OaCol<RecruitmentOfferRow>[] = [
  { key: 'status', title: '状态', type: 'badge', text: (o) => o.statusText, tone: (o) => offerStatusBadge(o.status), tip: (o) => o.opinion },
  { key: 'salaryText', title: '薪资', tdClass: 'text-ink-2', text: (o) => o.salaryText },
  { key: 'entryDate', title: '预计入职日', tdClass: 'text-ink-2', text: (o) => o.entryDate || '—' },
  { key: 'validUntil', title: '有效期截止', tdClass: 'text-ink-2', text: (o) => o.validUntil || '—' },
  { key: 'sentAt', title: '发出时间', tdClass: 'text-ink-2', text: (o) => o.sentAt || '—' },
]

async function loadDetail(): Promise<void> {
  const id = props.candidate?.id
  if (!id) {
    detail.value = null
    stageLogs.value = []
    interviews.value = []
    offers.value = []
    return
  }
  const my = detailSeq.next()
  loading.value = true
  // 详情段与两个反查段并行读, 任一侧失败单独兜空 (反查读失败不把整个抽屉打空)
  const [detailOut, interviewsOut, offersOut] = await Promise.allSettled([
    fetchRecruitmentCandidateDetail(id),
    fetchCandidateInterviews(id),
    fetchCandidateOffers(id),
  ])
  if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中候选人
  if (detailOut.status === 'fulfilled') {
    detail.value = detailOut.value.candidate
    stageLogs.value = detailOut.value.stageLogs
  } else {
    const e = detailOut.reason
    toast(e instanceof Error && e.message ? e.message : '读取候选人详情失败，请重试', 'err')
    detail.value = null
    stageLogs.value = []
  }
  interviews.value = interviewsOut.status === 'fulfilled' ? interviewsOut.value : []
  offers.value = offersOut.status === 'fulfilled' ? offersOut.value : []
  loading.value = false
}

watch(() => [open.value, props.candidate?.id] as const, ([isOpen]) => {
  if (isOpen) void loadDetail()
}, { immediate: true })
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="`候选人详情 · ${detail?.name ?? candidate?.name ?? ''}`"
    @close="open = false"
  >
    <div class="mt-4 space-y-4">
      <!-- 基本档案 -->
      <section class="rounded-[10px] border border-line p-3">
        <dl class="grid grid-cols-2 gap-x-4 gap-y-2 text-[12.5px]">
          <div>
            <dt class="text-ink-3">
              手机号
            </dt>
            <dd class="mt-0.5 font-semibold text-ink">
              {{ detail?.mobile || candidate?.mobile || '—' }}
            </dd>
          </div>
          <div>
            <dt class="text-ink-3">
              当前档位
            </dt>
            <dd class="mt-0.5">
              <span
                v-if="detail"
                class="badge"
                :class="stageBadge(detail.status)"
              >{{ detail.statusText }}</span>
              <span
                v-else
                class="text-ink-2"
              >—</span>
            </dd>
          </div>
          <div>
            <dt class="text-ink-3">
              意向职位
            </dt>
            <dd class="mt-0.5 text-ink">
              {{ detail?.intentPosition || candidate?.intentPosition || '—' }}
            </dd>
          </div>
          <div>
            <dt class="text-ink-3">
              挂靠职位
            </dt>
            <dd class="mt-0.5 text-ink">
              {{ detail?.positionName || candidate?.positionName || '—' }}
            </dd>
          </div>
          <div>
            <dt class="text-ink-3">
              投递渠道
            </dt>
            <dd class="mt-0.5 text-ink">
              {{ detail?.channelName || candidate?.channelName || '—' }}
            </dd>
          </div>
          <div>
            <dt class="text-ink-3">
              投递日期
            </dt>
            <dd class="mt-0.5 text-ink">
              {{ detail?.applyDate || candidate?.applyDate || '—' }}
            </dd>
          </div>
          <div>
            <dt class="text-ink-3">
              建档时间
            </dt>
            <dd class="mt-0.5 text-ink">
              {{ detail?.createdAt || '—' }}
            </dd>
          </div>
        </dl>
        <p
          v-if="detail?.remark"
          class="mt-2 border-t border-line pt-2 text-[12.5px] leading-[1.7] text-ink-2"
        >
          备注：{{ detail.remark }}
        </p>
      </section>

      <!-- 流转轨迹时间线 -->
      <section>
        <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
          流转轨迹（{{ stageLogs.length }}）
        </div>
        <p
          v-if="loading"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          加载中…
        </p>
        <p
          v-else-if="!stageLogs.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          暂无轨迹留痕（读取失败或该候选人无留痕行）
        </p>
        <ol
          v-else
          class="space-y-0"
        >
          <li
            v-for="(log, i) in stageLogs"
            :key="log.id"
            class="relative pl-5"
            :class="i === stageLogs.length - 1 ? 'pb-1' : 'pb-4'"
          >
            <!-- 时间线竖轴 + 圆点 (纯装饰用伪元素样式太散, 这里两枚 div 直画) -->
            <span
              v-if="i !== stageLogs.length - 1"
              class="absolute bottom-0 left-[5px] top-3 w-[1.5px] bg-line"
              aria-hidden="true"
            />
            <span
              class="absolute left-0 top-[5px] h-2.5 w-2.5 rounded-full border-2 border-accent bg-panel"
              aria-hidden="true"
            />
            <div class="flex flex-wrap items-center gap-1.5 text-[12.5px]">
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
            </div>
            <p
              v-if="log.remark"
              class="mt-1 text-[12px] leading-[1.6] text-ink-2"
            >
              {{ log.remark }}
            </p>
          </li>
        </ol>
      </section>
      <!-- 该候选人面试列表 (时刻升序 = 轮次序; 只读回显, 排面/登记走面试页签) -->
      <section>
        <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
          面试记录（{{ interviews.length }}）
        </div>
        <p
          v-if="loading"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          加载中…
        </p>
        <p
          v-else-if="!interviews.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          该候选人还没有面试记录（录用/淘汰结论需先有已完成面试）
        </p>
        <OaTable
          v-else
          v-model:page="ivPage"
          v-model:page-size="ivPageSize"
          :cap="false"
          :cols="ivCols"
          :rows="interviews"
          :row-key="(iv: RecruitmentInterviewRow) => iv.id"
        />
      </section>
      <!-- 该候选人 Offer 历史 (id 升序 = 签发时序; 撤回重签的旧行留档可查; 只读回显, 签发/动作走 Offer 页签) -->
      <section>
        <div class="mb-1.5 text-[12.5px] font-semibold text-ink">
          Offer 记录（{{ offers.length }}）
        </div>
        <p
          v-if="loading"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          加载中…
        </p>
        <p
          v-else-if="!offers.length"
          class="rounded-[10px] border border-dashed border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
        >
          该候选人还没有 Offer 记录
        </p>
        <OaTable
          v-else
          v-model:page="ofPage"
          v-model:page-size="ofPageSize"
          :cap="false"
          :cols="ofCols"
          :rows="offers"
          :row-key="(o: RecruitmentOfferRow) => o.id"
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
