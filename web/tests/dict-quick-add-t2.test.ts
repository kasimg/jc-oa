// @vitest-environment jsdom
// CT5 二期 T2 钉: 快捷入口权限闸 (dict.add ∨ dict 纯映射) + mock 轨 appendDictValue 联动
// (plain 留空自动取号 / keyed INSERT-only 走 9010 段发号, reactive DICT_ROWS 立即可见)
import { describe, expect, it, vi } from 'vitest'

// 'mock' 关掉 system 模块自挂的换水预取 (不发真请求, ct4 同款)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createPinia, setActivePinia } from 'pinia'
import { createApp, h } from 'vue'
import { nextFreeDictCode } from '@/biz/dict'
import { appendDictValue, findDictRow, saveDictValues } from '@/data/system'
import DictQuickAdd from '@/components/DictQuickAdd.vue'
import { useAuthStore } from '@/stores/auth'

describe('nextFreeDictCode · 两位自动取号', () => {
  it('空表/keys 缺省 → 01', () => {
    expect(nextFreeDictCode(undefined)).toBe('01')
    expect(nextFreeDictCode([])).toBe('01')
    expect(nextFreeDictCode(['', '  '])).toBe('01')
  })
  it('已占跳过 (忽略大小写), 取最小未占用', () => {
    expect(nextFreeDictCode(['01'])).toBe('02')
    expect(nextFreeDictCode(['03', 'x2', '01'])).toBe('02')
    expect(nextFreeDictCode(['X2'])).not.toBe('x2')
  })
  it('01~99 全占 → undefined (两位封顶不外溢)', () => {
    const full = Array.from({ length: 99 }, (_, i) => String(i + 1).padStart(2, '0'))
    expect(nextFreeDictCode(full)).toBeUndefined()
    expect(nextFreeDictCode([...full.slice(1), '100'])).toBe('01') // 三位数不占两位号位
  })
})

/** 挂载钉工厂: can 给数组 = 注入 pinia 会话 (hasPoint 纯映射, mock 轨 can 缺数组恒放行, 故显式设数组); can 缺省 = 无 pinia 裸挂载 (门户形态) */
function mountWith(can?: string[]): { html: () => string; unmount: () => void } {
  const app = createApp({ render: () => h(DictQuickAdd, { code: 'industry' }) })
  if (can) {
    const pinia = createPinia()
    app.use(pinia)
    useAuthStore(pinia).account = { user: 't', name: '测试', role: '测试', can }
  }
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  return { html: () => el.innerHTML, unmount: () => { app.unmount(); el.remove() } }
}

describe('DictQuickAdd · 权限闸 (dict.add ∨ dict)', () => {
  it('只有 dict.add / 只有 dict / 双有 → 按钮在场', () => {
    for (const can of [['dict.add'], ['dict'], ['dict.add', 'dict']]) {
      const m = mountWith(can)
      expect(m.html(), JSON.stringify(can)).toContain('新增')
      m.unmount()
    }
  })
  it('can 空数组 (双无点) / 无关点 → 整组件不渲染', () => {
    for (const can of [[], ['customer.edit']]) {
      const m = mountWith(can)
      expect(m.html(), JSON.stringify(can)).not.toContain('新增')
      m.unmount()
    }
  })
  it('无 pinia 裸挂载 (门户形态, bare createApp 不装 pinia) → 不抛异常, 快捷入口整体隐藏', () => {
    setActivePinia(undefined) // 前序测试 app.use(pinia) 会留模块级 active pinia, 清掉才还原门户形态
    const m = mountWith()
    expect(m.html()).not.toContain('新增') // 修前 mountWith 裸挂载抛 getActivePinia 错 (门户首进白屏根因)
    m.unmount()
  })
})

describe('appendDictValue · mock 轨联动', () => {
  it('plain 留空自动取号: findDictRow 同行立即可见, keys 尾格落号', async () => {
    const row = findDictRow('industry')
    expect(row).toBeDefined()
    const values = [...(row?.values ?? [])]
    const blankKeys = values.map(() => '') // industry 种子无 keys: 还原要显式空串补齐 (saveDictValues 对 undefined 不落 keys)
    await appendDictValue('industry', 'T2临时值', '')
    const after = findDictRow('industry')
    expect(after?.values).toContain('T2临时值')
    expect(after?.keys?.at(-1)).toBe(nextFreeDictCode([...blankKeys]))
    await saveDictValues('industry', values, blankKeys) // 还原种子态
    expect(findDictRow('industry')?.values).not.toContain('T2临时值')
  })
  it('keyed INSERT-only: 存量行 id 不动, 新行走 9010 段发号, keys 尾格落标识', async () => {
    const row = findDictRow('assetOrg')
    expect(row).toBeDefined()
    const values = [...(row?.values ?? [])]
    const keys = [...(row?.keys ?? [])]
    const ids = [...(row?.ids ?? [])]
    await appendDictValue('assetOrg', '服务器 / 存储', 'FWQ')
    const after = findDictRow('assetOrg')
    expect(after?.values).toEqual([...values, '服务器 / 存储'])
    expect(after?.ids?.slice(0, ids.length)).toEqual(ids)
    expect(Number(after?.ids?.at(-1))).toBeGreaterThan(9000) // 9010 段发号器
    expect(after?.keys?.at(-1)).toBe('FWQ')
    await saveDictValues('assetOrg', values, keys, ids) // 还原种子态 (带原 ids 全量覆写)
    expect(findDictRow('assetOrg')?.values).toEqual(values)
  })
  it('keyed 标识必填 / coded 拒 / 重名拒 (文案照后端)', async () => {
    await expect(appendDictValue('assetCat', '服务器', '')).rejects.toThrow('标识必填 —— 资产编号要用')
    await expect(appendDictValue('payWay', '季付', '')).rejects.toThrow('该字典不支持快捷新增条目')
    await expect(appendDictValue('industry', '金融', '')).rejects.toThrow('名称「金融」已经存在')
  })
})
