# 好测试与坏测试

## 好测试

**集成风格**：通过真实公开接口测试，不 Mock 内部零件。

```typescript
// 好：测试外部可观察行为
test("持有效购物车的用户可以完成结账", async () => {
  const cart = createCart();
  cart.add(product);
  const result = await checkout(cart, paymentMethod);
  expect(result.status).toBe("confirmed");
});
```

特征：

- 验证用户或调用方真正关心的行为
- 只经由公开接口交互
- 能扛住内部重构
- 描述的是**做什么（WHAT）**，而不是**怎么做（HOW）**
- 每个测试聚焦一个逻辑断言

## 坏测试

**实现细节测试**：与内部结构紧耦合。

```typescript
// 差：测试内部调用细节
test("checkout 调用 paymentService.process", async () => {
  const mockPayment = jest.mock(paymentService);
  await checkout(cart, payment);
  expect(mockPayment.process).toHaveBeenCalledWith(cart.total);
});
```

危险信号：

- Mock 内部协作者
- 直接测私有方法
- 断言调用次数或调用顺序
- 行为未变，一重构测试就挂
- 测试名写的是实现过程（HOW）而非业务结果（WHAT）
- 绕过接口、靠外部旁路（如直查数据库表）做断言

```typescript
// 差：绕过接口直接查库验证
test("createUser 将记录写入数据库", async () => {
  await createUser({ name: "Alice" });
  const row = await db.query("SELECT * FROM users WHERE name = ?", ["Alice"]);
  expect(row).toBeDefined();
});

// 好：通过公开接口闭环验证
test("createUser 后可按 ID 查回该用户", async () => {
  const user = await createUser({ name: "Alice" });
  const retrieved = await getUser(user.id);
  expect(retrieved.name).toBe("Alice");
});
```

**同义反复测试（Tautological tests）**：期望值复写了实现逻辑本身，测试永远自洽通过。

```typescript
// 差：期望值按代码同样逻辑重算一遍
test("calculateTotal 汇总明细价格", () => {
  const items = [{ price: 10 }, { price: 5 }];
  const expected = items.reduce((sum, i) => sum + i.price, 0);
  expect(calculateTotal(items)).toBe(expected);
});

// 好：期望值是独立算好的字面量
test("calculateTotal 汇总明细价格", () => {
  expect(calculateTotal([{ price: 10 }, { price: 5 }])).toBe(15);
});
```
