// R5 翻案 (2026-11-07 从严刀, 总板 280) · 客户简称显示回退单点钉:
// 后端简称已保真下发 (装配期空回退全称退役), 「简称空 → 显示本账号可见的名称格」收在
// utils/format custShortText 一处; 掩码档喂进来的 name 是服务端换好的代号 —— 本函数零权限判定,
// 调用方喂什么显什么。消费面: customers 列表/详情、应收行、custMap、finboard、项目编辑抽屉。
import { describe, expect, it } from 'vitest'
import { custShortText } from '@/utils/format'

describe('custShortText · 简称优先, 空回落本账号可见的名称格', () => {
  it('简称在 = 直出 (掩码档的简称格是代号, 原样显)', () => {
    expect(custShortText('望春', '北京望春科技有限公司')).toBe('望春')
    expect(custShortText('C990', 'C990')).toBe('C990')
  })

  it('简称空 = 回落名称格: 全称档显全称, 掩码档显服务端换好的代号', () => {
    expect(custShortText('', '北京望春科技有限公司')).toBe('北京望春科技有限公司')
    expect(custShortText('', 'C990')).toBe('C990')
  })

  it('两边都空 = 空串 (空态由调用方渲染), null/undefined 同空', () => {
    expect(custShortText('', '')).toBe('')
    expect(custShortText(null, undefined)).toBe('')
  })

  it('两格各自 trim (历史脏数据两侧空格不吃成非空)', () => {
    expect(custShortText('  ', ' 北京望春科技有限公司 ')).toBe('北京望春科技有限公司')
  })
})
