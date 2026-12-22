# XinQiCtaTemplate 当前设计

> 更新日期：2026-11-10  
> 本文只描述当前可执行契约。升级前的状态机分析已归档到
> [`XinQiCtaTemplate_Legacy.md`](./XinQiCtaTemplate_Legacy.md)，不得作为新策略生成依据。

## 1. 定位

`XinQiCtaTemplate` 在 vn.py `CtaTemplate` 之上增加“策略意图层”。它把两类职责分开：

```text
策略子类：更新指标 → 产生意图
                         ↓
公共模板：校验意图 → 推进执行状态 → 报单 → 处理委托/成交回调
```

新策略只决定做多、做空、退出还是保持，不自行实现订单生命周期。

## 2. 新策略的最小契约

新策略必须：

```python
class ExampleStrategy(XinQiCtaTemplate):
    use_trade_intent_api = True

    def update_strategy_data(self) -> None:
        ...

    def generate_trade_intent(self) -> TradeIntent:
        ...
```

`use_trade_intent_api = True` 是严格模式：`generate_trade_intent()` 返回 `None`
会立即报错，避免误入旧流程。

默认只允许新策略覆盖这两个方法。仅在策略文档确有要求时，才实现
`on_init`、`on_start`、`on_stop`、`build_order_parameter`、
`build_trade_parameter` 或私有变量重置钩子；重置钩子必须先调用 `super()`。

完整的生成规则、策略文档模板和 DeepSeek 提示词见
[`XinQiStrategy_Generation_Guide.md`](./XinQiStrategy_Generation_Guide.md)。

## 3. TradeIntent

| 意图 | 含义 | `volume` |
| --- | --- | --- |
| `HOLD` | 不产生新操作 | 必须为 `0` |
| `ENTER_LONG` | 进入多头 | 正整数 |
| `ENTER_SHORT` | 进入空头 | 正整数 |
| `EXIT` | 退出当前持仓 | `0` 为全退，正整数为部分退出 |

模板提供 `hold_intent`、`enter_long_intent`、`enter_short_intent` 和
`exit_intent` 四个构造辅助方法。意图对象不可变，并附带信号时间、信号价和原因；
信号价只用于核验，不是实际委托价。

## 4. 意图与执行状态

意图描述“策略想做什么”，`CtaTradeState` 描述“公共执行走到哪里”。

```text
ENTER_LONG / ENTER_SHORT：INACTIVE → OPENING → HOLDING
EXIT：                    HOLDING  → EXITING → INACTIVE
部分EXIT：                HOLDING  → EXITING → HOLDING
```

止盈、止损、时间退出等在新路径中都是 `EXIT`，具体原因写入 `reason`。
`STOP_LOSSING`、`STOP_PROFITING` 只服务旧策略兼容路径。

## 5. 当前公共执行能力

- 校验持仓和执行状态，拒绝不合法或冲突意图；
- 相同类型、数量和原因的活动意图按幂等重复信号处理；
- 根据买卖盘一档价格转换为开多、开空、平多、平空委托；
- 只有实际获得委托号后才进入 `OPENING` 或 `EXITING`；
- 中金所超过 20 手的意图在进入 VTP 网关前拆成可追踪子单；
- 累计多手部分成交，并维护开仓成交均价；
- 部分退出后保留剩余持仓及原开仓均价；
- 在撤单或拒单后，根据实际持仓恢复到 `INACTIVE` 或 `HOLDING`；
- 在模板内保留最近成交ID，过滤意图完成后的重复成交回调；
- 收到不属于当前意图的成交时停止策略并要求人工核对，而不是静默污染状态；
- 将意图变化、意图处理结果和交易状态变化写入独立JSONL审计日志；
- 继续支持未声明严格意图模式的旧 `x_judge_*` / `x_insert_*` 策略。

审计日志按策略实例和交易日写入
`.vntrader/xinqi_strategy_audit/<安全策略名>--<短哈希>/<交易日>.jsonl`。详细语义和字段见
[`XinQiStrategy_Audit_Log.md`](./XinQiStrategy_Audit_Log.md)。

## 6. 当前边界

本轮没有扩展以下能力：

- 重启后的活动意图、委托和持仓状态重建；
- 委托超时后的统一撤单与恢复；
- 网关未按标准填充委托累计成交量时，迟到回调的自动对账；
- 加仓、直接反手、多合约和多腿策略；
- K线驱动的意图主循环；当前契约仅支持 Tick 驱动；
- 分品种的完整交易时段；
- 收盘强平阻塞循环的异步化。

因此，新策略必须先通过意图单元测试、回测和模拟盘，再进入实盘。

## 7. 代码位置

- 意图定义：`src/vnpy-ctastrategy/vnpy_ctastrategy/base.py`
- 公共模板：`src/vnpy-ctastrategy/vnpy_ctastrategy/template.py`
- 审计日志写入器：`src/vnpy-ctastrategy/vnpy_ctastrategy/audit.py`
- 生命周期测试策略：`src/vnpy-ctastrategy/vnpy_ctastrategy/strategies/test_xinqi_cta.py`
- 回归测试：`src/vnpy-ctastrategy/tests/test_xinqi_trade_intent.py`
- 审计日志测试：`src/vnpy-ctastrategy/tests/test_xinqi_strategy_audit.py`
- 执行状态枚举：`vnpy/trader/constant.py`

`TestXinQiCtaStrategy` 是公共流程测试夹具；生成新策略时应以
`XinQiStrategy_Generation_Guide.md` 的最小骨架为准。
