// @vitest-environment jsdom
// FA5 签字段区组件单测 (field-acl-registry §3.4): 挂载出数 / 三态选择与保存请求体 / 来源层三层标记
// (R1 翻案: money 短路已废, 全字段可配) / 拒写提示走 envelope 文案 / 金额类展开全角色 / 分页换装
// / B0-② 搜索过滤与未分类分组壳 / B1b 分类分组+下拉筛选+SYSTEM 锁定灰显 (bootstrap退役计划 §七4)
// 形状照 render.test.ts (createApp mount) + sysadmin.test.ts (stubEnv mock 轨) 既有惯例; 数据层两函数
// vi.mock 替身, 不铺端到端
// 2026-11-05 下拉换装 OaSelect: 三态/分类筛选的 DOM 取值口径换 .oas 壳 (helpers/oa-select), 断言语义不变
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h } from 'vue'
import { toasts } from '@/stores/toast'
import { injectSystemBaseline } from './fixtures/system-baseline'
import { flushPromises } from './helpers/flushPromises'
import { oaOptionsOf, oaSelectedOf, pickOa } from './helpers/oa-select'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
const fetchAcl = vi.hoisted(() => vi.fn<() => Promise<unknown>>())
const saveAcl = vi.hoisted(() => vi.fn<() => Promise<unknown>>())

vi.mock('@/data/sysadmin', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/data/sysadmin')>()),
  fetchRoleFieldAcl: fetchAcl,
  saveRoleFieldAcl: saveAcl,
}))
const SysFieldAclPanel = (await import('@/components/SysFieldAclPanel.vue')).default

const ROLE = {
  code: 'finance', name: '财务', base: 'finance', parent: null, desc: '', preset: true, enabled: true, users: 0, points: [],
}

const VIEW = {
  role: 'finance', base: 'finance', money: true,
  override: [{ key: 'customers.name', state: 'VISIBLE' }],
  fields: [
    { readKey: 'bankFlows', field: 'amount', state: 'VISIBLE', source: 'baseline' },
    { readKey: 'customers', field: 'name', state: 'VISIBLE', source: 'override' },
    { readKey: 'customers', field: 'short', state: 'MASK', source: 'baseline' },
    { readKey: 'suppliers', field: 'amount', state: 'HIDE', source: 'registered' },
  ],
}

async function mountPanel(): Promise<HTMLElement> {
  const app = createApp({ render: () => h(SysFieldAclPanel, { role: ROLE }) })
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  return el
}

const flush = async (): Promise<void> => { await flushPromises() }

function clickButton(el: HTMLElement, text: string): void {
  const btn = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(text))
  expect(btn, `未找到文案含「${text}」的按钮`).toBeTruthy()
  btn?.click()
}

/** OaSelect 助手适配 (2026-11-05 下拉换装): 本仓测试轨不装 @vue/test-utils (helper 的 DOMWrapper 只是 type import),
    这里把裸 DOM 元素包成 helper 运行时吃的最小方法面, 交互口径 (点壳/mousedown/flush) 仍单源收在 helpers/oa-select */
interface OaLike {
  element: Element
  exists(): boolean
  text(): string
  attributes(name: string): string | undefined
  classes(): string[]
  trigger(type: string): Promise<void>
  find(sel: string): OaLike | { exists: () => false }
  findAll(sel: string): OaLike[]
}

function oaWrap(node: Element): OaLike {
  const wrap = (el: Element): OaLike => ({
    element: el,
    exists: () => true,
    text: () => el.textContent ?? '',
    attributes: (name) => el.getAttribute(name) ?? undefined,
    classes: () => [...el.classList],
    trigger: async (type) => {
      el.dispatchEvent(new MouseEvent(type, { bubbles: true }))
    },
    find: (sel) => {
      const hit = el.querySelector(sel)
      return hit ? wrap(hit) : { exists: () => false }
    },
    findAll: (sel) => [...el.querySelectorAll(sel)].map(wrap),
  })
  return wrap(node)
}

/** OaSelect 壳取桩 (2026-11-05 下拉换装): data-key/data-test 等 attr 透传在 .oas 根上, 原 select[data-key] 同位换选择器 */
function oasOf(el: HTMLElement, selector: string, why: string): OaLike {
  const node = el.querySelector(selector)
  expect(node, why).toBeTruthy()
  return oaWrap(node!)
}

function selectOf(el: HTMLElement, key: string): OaLike {
  return oasOf(el, `.oas[data-key="${key}"]`, `未找到 ${key} 的三态选择`)
}

/** OaSelect 交互: 点壳开弹层 → mousedown 选中词面 (替代原 select.value= + change, 口径收 helpers/oa-select) */
async function pickOf(el: HTMLElement, key: string, label: string): Promise<void> {
  const w = selectOf(el, key)
  await pickOa(w, w, label)
}

let restoreBaseline = (): void => undefined

beforeEach(() => {
  restoreBaseline = injectSystemBaseline() // 四张表出厂恒空 (2026-10-21 演示行清出 src)
  fetchAcl.mockReset()
  saveAcl.mockReset()
  fetchAcl.mockResolvedValue(VIEW)
  toasts.splice(0) // toast 是模块级单例数组, 清了防用例间串扰
})

afterEach(() => restoreBaseline())

describe('签字段区 (FA5 SysFieldAclPanel)', () => {
  it('挂载: 按角色拉取视图, 登记字段行 + 生效态 + 来源层出数', async () => {
    const el = await mountPanel()
    expect(fetchAcl).toHaveBeenCalledWith('finance')
    expect(el.innerHTML).toContain('签字段权限 · 财务')
    expect(el.innerHTML).toContain('bankFlows.amount')
    expect(el.innerHTML).toContain('suppliers.amount')
    expect(el.innerHTML).toContain('>掩码</span>') // customers.short 生效态 = MASK
  })

  it('来源层标记: 三层文案照落, 全字段三态可配 (R1 翻案: money 短路已废)', async () => {
    const el = await mountPanel()
    expect(el.innerHTML).toContain('角色覆盖')
    expect(el.innerHTML).toContain('基线默认')
    expect(el.innerHTML).toContain('登记默认')
    expect(el.innerHTML).not.toContain('money')
    expect(selectOf(el, 'bankFlows.amount').classes()).not.toContain('dis') // 金额字段照配 (基线承接, 覆盖可压; 禁用态 = .dis 灰显档)
    expect(selectOf(el, 'customers.name').classes()).not.toContain('dis')
  })

  it('三态选择 + 保存调用: 待存值整行提交, 「跟随默认」不进请求体', async () => {
    const el = await mountPanel()
    saveAcl.mockResolvedValue(VIEW)
    // customers.name 原覆盖 VISIBLE → 改回「跟随默认」; customers.short 无覆盖 → 配成 MASK
    await pickOf(el, 'customers.name', '跟随默认')
    await pickOf(el, 'customers.short', '掩码')
    await flush()
    clickButton(el, '保存')
    await flush()
    expect(saveAcl).toHaveBeenCalledTimes(1)
    expect(saveAcl).toHaveBeenCalledWith('finance', { 'customers.short': 'MASK' })
  })

  it('拒写提示: 后端 envelope 文案原文走全局 toast err, 不清待存值 (走查反馈收编)', async () => {
    const el = await mountPanel()
    saveAcl.mockRejectedValueOnce(new Error('存在未登记的字段配置项'))
    clickButton(el, '保存')
    await flush()
    expect(toasts.some((t) => t.msg === '存在未登记的字段配置项' && t.kind === 'err')).toBe(true)
  })

  it('金额类展开全角色: 逐角色现查读端点, 各角色生效态出数', async () => {
    const el = await mountPanel()
    clickButton(el, '全角色')
    await flush()
    expect(fetchAcl.mock.calls.length).toBeGreaterThan(1) // 本角色之外又现查了其余角色
    expect(el.innerHTML).toContain('各角色生效态')
    expect(el.innerHTML).toContain('管理员')
    expect(el.innerHTML).toContain('隐藏（登记默认）') // suppliers.amount 各角色 HIDE/registered
  })

  it('字段分页: 超过每页条数截断, 分页条出数 (刀4批D 迁 OaTable 内建分页, 组头合成行计入切片配额)', async () => {
    fetchAcl.mockResolvedValue({
      ...VIEW,
      fields: Array.from({ length: 12 }, (_, i) => ({
        readKey: 'customers', field: `f${i}`, state: 'VISIBLE', source: 'registered',
      })),
    })
    const el = await mountPanel()
    expect(el.innerHTML).toContain('共 13 条') // 12 数据行 + 1 组头合成行 (组头占行槽, 每页数据行 9~10 属迁移微差)
    expect(el.innerHTML).toContain('第 1–10 条')
    expect(el.innerHTML).toContain('customers.f8')
    expect(el.innerHTML).not.toContain('customers.f9') // f9 落第二页 (组头占一格后首页数据行 9 个)
    expect(el.innerHTML).not.toContain('customers.f10')
    expect(el.innerHTML).not.toContain('customers.f11')
  })

  it('搜索 (B0-②): 匹配模块/字段中文名与键名, 空格多词取交集, 清空恢复全量', async () => {
    const el = await mountPanel()
    const inp = el.querySelector('[data-test="acl-search"] input') as HTMLInputElement
    const type = async (v: string): Promise<void> => {
      inp.value = v
      inp.dispatchEvent(new Event('input'))
      inp.dispatchEvent(new Event('blur')) // 刀2 起 OaSearch 输入防抖 300ms: 失焦立即落值
      await flush()
    }
    await type('客户') // 模块中文名 → customers 两行
    expect(el.innerHTML).toContain('customers.name')
    expect(el.innerHTML).toContain('customers.short')
    expect(el.innerHTML).not.toContain('bankFlows.amount')
    expect(el.innerHTML).not.toContain('suppliers.amount')
    await type('客户 name') // 模块+字段组合取交集
    expect(el.innerHTML).toContain('customers.name')
    expect(el.innerHTML).not.toContain('customers.short')
    await type('amount') // 键名参与匹配
    expect(el.innerHTML).toContain('bankFlows.amount')
    expect(el.innerHTML).toContain('suppliers.amount')
    expect(el.innerHTML).not.toContain('customers.name')
    await type('找不到的词xyz')
    expect(el.innerHTML).toContain('没有匹配「找不到的词xyz」的字段')
    await type('') // 清空 = 全量
    expect(el.innerHTML).toContain('bankFlows.amount')
    expect(el.innerHTML).toContain('customers.short')
    expect(el.innerHTML).toContain('共 5 条') // 4 数据 + 1 组头合成行
  })

  it('分组壳 (B0-②): fields[] 无 category 全归「未分类」一组 (组头恰一次), 过滤后组头仍在', async () => {
    const el = await mountPanel()
    // 组头钉 <td> 形态 (B1b 起分类下拉选项里也有「未分类」二字, 不能裸数出现次数)
    expect((el.innerHTML.match(/font-semibold text-ink-2">未分类<\/div>/g) ?? []).length).toBe(1)
    const inp = el.querySelector('[data-test="acl-search"] input') as HTMLInputElement
    inp.value = '供应商'
    inp.dispatchEvent(new Event('input'))
    inp.dispatchEvent(new Event('blur')) // 刀2 起 OaSearch 输入防抖 300ms: 失焦立即落值
    await flush()
    expect(el.innerHTML).toContain('font-semibold text-ink-2">未分类</div>')
    expect(el.innerHTML).toContain('suppliers.amount')
    expect(el.innerHTML).not.toContain('customers.name')
  })

  it('分组激活 (B1b): category 到位按中文标签分组, 分类下拉只出数据里真有的类, 筛选与清空自适应', async () => {
    fetchAcl.mockResolvedValue({
      ...VIEW,
      fields: [
        { readKey: 'bankFlows', field: 'amount', state: 'HIDE', source: 'registered', category: 'money' },
        { readKey: 'customers', field: 'name', state: 'MASK', source: 'registered', category: 'identity' },
        { readKey: 'customers', field: 'short', state: 'MASK', source: 'registered', category: 'identity' },
        { readKey: 'suppliers', field: 'note', state: 'VISIBLE', source: 'registered' },
      ],
    })
    const el = await mountPanel()
    expect(el.innerHTML).toContain('>金额<')
    expect(el.innerHTML).toContain('>身份<')
    expect(el.innerHTML).toContain('>未分类<')
    // 分类下拉只出真出现的分类 (金额/身份/未分类), 「全部分类」不作选项 (E8), 空态词面走 placeholder
    // (其余 v=t=分类名, 清空回全集走组件 ❌ 钮)
    const cat = oasOf(el, '.oas[data-test="acl-cat"]', '未找到分类筛选 OaSelect')
    expect(oaSelectedOf(cat, cat)).toBe('全部分类') // 空值态 placeholder 露「全部分类」
    await cat.trigger('click')
    await flush()
    expect(oaOptionsOf(cat, cat)).toEqual(['金额', '身份', '未分类'])
    // 选「身份」只剩 customers 两行; 点 ❌ 清空 (有值才出) 恢复全量
    await pickOa(cat, cat, '身份')
    await flush()
    expect(el.innerHTML).toContain('customers.name')
    expect(el.innerHTML).toContain('customers.short')
    expect(el.innerHTML).not.toContain('bankFlows.amount')
    expect(el.innerHTML).not.toContain('suppliers.note')
    const clearBtn = cat.element.querySelector('.oas-x') as HTMLButtonElement | null
    expect(clearBtn, '有值态应出 ❌ 清空钮').toBeTruthy()
    clearBtn!.click()
    await flush()
    expect(el.innerHTML).toContain('bankFlows.amount')
    expect(el.innerHTML).toContain('suppliers.note')
    expect(oaSelectedOf(cat, cat)).toBe('全部分类') // 清空后 placeholder 露回
  })

  it('SYSTEM 类锁定 (B1b §七-5): 系统键行灰显, 三态选择禁用, 不入保存链', async () => {
    fetchAcl.mockResolvedValue({
      ...VIEW,
      fields: [
        { readKey: 'customers', field: 'id', state: 'VISIBLE', source: 'registered', category: 'system' },
        { readKey: 'customers', field: 'name', state: 'MASK', source: 'registered', category: 'identity' },
      ],
    })
    const el = await mountPanel()
    expect(el.innerHTML).toContain('>系统键<')
    expect(el.innerHTML).toContain('系统键锁定')
    const idSel = selectOf(el, 'customers.id')
    expect(idSel.classes()).toContain('dis') // SYSTEM 行三态禁用 = .dis 灰显档
    await idSel.trigger('click') // 锁定 = 点壳也开不出弹层
    await flushPromises()
    expect(idSel.find('.oa-pop').exists()).toBe(false)
    expect(selectOf(el, 'customers.name').classes()).not.toContain('dis')
    saveAcl.mockResolvedValue({ ...VIEW })
    await pickOf(el, 'customers.name', '明文')
    await flush()
    clickButton(el, '保存')
    await flush()
    expect(saveAcl).toHaveBeenCalledWith('finance', { 'customers.name': 'VISIBLE' }) // 锁定行不在请求体
  })
})
