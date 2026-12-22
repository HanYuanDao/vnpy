# XinQi CTA 策略生成规范

> 更新日期：2026-11-10  
> 适用基类：`XinQiCtaTemplate`  
> 目标：让交易员提供策略文档后，DeepSeek 只生成策略差异，不重新实现公共交易流程。

## 1. 核心原则

`XinQiCtaTemplate` 将交易系统分成两层：

```text
策略子类
    计算指标和策略私有数据
    产生 TradeIntent
            ↓
XinQiCtaTemplate
    校验意图
    推进 CtaTradeState
    发送订单
    处理委托和成交回调
```

策略子类只回答：

> 当前时刻希望进入多头、进入空头、退出持仓，还是保持不动？

策略子类不负责重新实现订单生命周期。

每个新策略类必须声明：

```python
use_trade_intent_api = True
```

这会启用严格校验：如果 `generate_trade_intent()` 遗漏返回值或错误地返回
`None`，模板会立即报错，不会静默切回旧状态机。未声明该标志的旧策略仍保持
`x_judge_*` 兼容行为。

## 2. 策略意图

新策略使用以下四种意图：

| 意图 | 含义 | 数量要求 |
| --- | --- | --- |
| `HOLD` | 不产生新操作 | 必须为0 |
| `ENTER_LONG` | 进入多头持仓 | 必须大于0 |
| `ENTER_SHORT` | 进入空头持仓 | 必须大于0 |
| `EXIT` | 退出全部或部分当前持仓 | 0表示全部退出 |

模板提供以下辅助方法：

```python
self.hold_intent(reason="")
self.enter_long_intent(volume, reason="")
self.enter_short_intent(volume, reason="")
self.exit_intent(reason="", volume=0)
```

`TradeIntent` 是不可变对象，包含：

- `intent_type`：意图类型；
- `volume`：期货手数；
- `reason`：产生意图的业务原因；
- `signal_time`：意图产生时的行情时间；
- `reference_price`：意图产生时的最新价，仅用于记录和核验。

`reference_price` 不是委托价；当前活动意图结束后模板不会长期保存该字段，
如需审计，应由上层日志或持久化模块另行记录。

`volume` 必须是 Python `int`，不能是 `float` 或 `bool`。资金管理计算出的数量
必须先按策略文档明确的规则取整，再构造意图。

## 3. 意图与状态的区别

`TradeIntent` 表示策略希望做什么。

`CtaTradeState` 表示公共执行流程进行到哪里。

新意图路径的主要映射：

```text
ENTER_LONG / ENTER_SHORT
    INACTIVE → OPENING → HOLDING

EXIT
    HOLDING → EXITING → INACTIVE
```

止损、止盈、时间退出等都属于 `EXIT`，差异记录在 `reason`：

```python
self.exit_intent("stop-loss")
self.exit_intent("take-profit")
self.exit_intent("time-exit")
```

旧的 `STOP_LOSSING`、`STOP_PROFITING` 和 `x_judge_*`、`x_insert_*` 暂时保留，用于兼容已有策略；新策略不应继续使用。

## 4. DeepSeek 可以实现的方法

### 4.1 默认允许实现

```python
def update_strategy_data(self) -> None:
    """根据当前行情更新指标和策略私有变量。"""

def generate_trade_intent(self) -> TradeIntent:
    """只返回策略意图，不直接下单。"""
```

除这两个方法外，不应默认生成任何覆盖方法。

`generate_trade_intent()` 每个有效 Tick 都可能被调用，在 `OPENING` 和
`EXITING` 期间也不例外。因此它必须是确定性的，不得下单、不得修改执行层状态，
也不应在意图被接受前消费一次性信号。活动委托期间，应返回 `HOLD`，或者返回
类型、数量和原因完全相同的意图。`reason` 应使用稳定的机器可读常量，不得拼入
时间、价格或随机数。

### 4.2 按需允许实现

```python
def on_init(self) -> None:
    """加载初始化数据或记录初始化日志。"""
    super().on_init()

def on_start(self) -> None:
    """记录策略启动。不得在这里直接下单。"""

def on_stop(self) -> None:
    """记录策略停止。"""

def build_order_parameter(self, order: OrderData) -> None:
    """只同步策略需要观察的订单字段。"""

def build_trade_parameter(self, trade: TradeData) -> None:
    """只同步策略需要观察的成交字段。"""

def reset_round_variable(self) -> None:
    super().reset_round_variable()
    # 重置子类自己的单回合变量

def reset_tmp_variable(self) -> None:
    super().reset_tmp_variable()
    # 重置子类自己的跨交易日变量
```

重写重置方法时，必须先调用 `super()`。

这些方法只有在策略文档明确需要时才生成。`build_order_parameter` 和
`build_trade_parameter` 只能同步策略自己的观察字段，不能改执行状态或发单。

## 5. DeepSeek 禁止实现或调用的内容

采用正向白名单：默认只能覆盖第 4.1 节的两个方法；第 4.2 节方法按需开放。
其余基类方法一律不得覆盖。特别包括但不限于：

- `on_tick`
- `on_order`
- `on_trade`
- `handle_trade_process`
- `process_trade_intent`
- `handle_state`
- `insert_order_4_trade_intent`
- `insert_order_4_intent_execution`
- `recover_from_unfinished_intent`
- `clear_active_trade_intent`
- `update_open_trade`
- `reduce_open_trade_volume`
- `force_close_4_normal`
- 策略审计日志的所有 `_record_*`、`_write_*`、`_report_*audit*` 和
  `_get_*audit*` 方法

生成的策略子类不得直接调用：

- `buy`
- `sell`
- `short`
- `cover`
- `send_order`
- `insert_order`
- `cancel_all`

生成的策略子类不得：

- 直接修改 `pos`；
- 直接写入 `strategy_trade_state_deque`；
- 修改 `active_trade_intent`、`active_intent_target_volume`、
  `active_intent_traded_volume`、`active_intent_orderids`、
  `active_intent_all_orderids`、终态对账字典或成交ID集合；
- 修改 `trade_date_open` 或 `trade_direction`；
- 关闭审计日志或修改审计日志内部状态；
- 在回调中使用 `sleep` 或阻塞循环；
- 访问 VTP、CTP、傀儡机或账户凭证；
- 自行实现网络连接；
- 根据回测收益擅自修改交易规则。

策略可读取 `tick_now`、`tick_pre`、`pos`、`trade_date_open`。`parameters`
是配置，运行期间只读；`variables` 是可观测运行状态，可以读写。两个名单中
各字段的类级默认值只使用标量或不可变对象。

指标窗口等可变缓冲区应在 `on_init()` 中先调用 `super().on_init()`，再赋值给
实例私有字段（例如 `self._prices = deque(maxlen=20)`）；不得把 `[]`、`{}` 或
`deque()` 作为类级共享默认值。这些实例私有缓冲区允许读写，但不能包含或修改
框架执行状态。

当前公共模板不支持加仓、直接反手、多合约或多腿。如果策略文档要求这些能力，
DeepSeek必须停止生成并说明需要先扩展公共模板，不能在子类中绕过限制。

当前意图主循环只支持 Tick 驱动。若策略要求 K线/Bar 驱动，DeepSeek必须停止
生成并提出公共模板扩展需求，不能通过重写 `on_tick` 或 `on_bar` 私自接管流程。

## 6. 标准策略代码骨架

```python
from vnpy_ctastrategy import (
    XinQiCtaTemplate,
    TradeIntent,
)


class ExampleStrategy(XinQiCtaTemplate):
    author = "Trader Name"
    use_trade_intent_api = True

    fixed_size: int = 1
    fast_window: int = 5
    slow_window: int = 20

    fast_value: float = 0
    slow_value: float = 0

    parameters = [
        "fixed_size",
        "fast_window",
        "slow_window",
    ]
    variables = [
        "fast_value",
        "slow_value",
    ]

    def update_strategy_data(self) -> None:
        # 只更新指标和策略数据
        pass

    def generate_trade_intent(self) -> TradeIntent:
        if self.pos != 0:
            if self.should_exit():
                return self.exit_intent("strategy-exit")
            return self.hold_intent()

        should_enter_long: bool = self.should_enter_long()
        should_enter_short: bool = self.should_enter_short()

        if should_enter_long and should_enter_short:
            return self.hold_intent("entry-signal-conflict")

        if should_enter_long:
            return self.enter_long_intent(
                self.fixed_size,
                "fast-ma-crosses-above-slow-ma",
            )

        if should_enter_short:
            return self.enter_short_intent(
                self.fixed_size,
                "fast-ma-crosses-below-slow-ma",
            )

        return self.hold_intent()

    def should_enter_long(self) -> bool:
        return False

    def should_enter_short(self) -> bool:
        return False

    def should_exit(self) -> bool:
        return False
```

## 7. 交易员策略文档模板

DeepSeek生成代码前，策略文档至少应回答以下内容。

### 7.1 基本信息

- 策略名称：
- 策略目的：
- 作者：
- 交易品种或合约：
- 行情驱动：当前必须为Tick；若要求K线则停止生成并提出模板扩展需求：
- 是否只做日内：

### 7.2 参数

| 参数名 | 类型 | 默认值 | 最小值/最大值 | 说明 |
| --- | --- | --- | --- | --- |
|  |  |  |  |  |

### 7.3 数据与指标

- 需要多少历史数据预热：
- 使用哪些价格字段：
- 指标定义和计算周期：
- 缺失行情或无效价格如何处理：
- 资金管理算出的手数如何转换为正整数：

### 7.4 做多条件

- 所有必要条件：
- 条件之间是“且”还是“或”：
- 边界是否包含等号：
- 信号在什么时候确认：
- 开多手数：

### 7.5 做空条件

- 所有必要条件：
- 条件之间是“且”还是“或”：
- 边界是否包含等号：
- 信号在什么时候确认：
- 开空手数：

### 7.6 退出条件

- 多头正常退出条件：
- 空头正常退出条件：
- 止盈条件：
- 止损条件：
- 时间退出条件：
- 收盘处理：
- 止盈止损以成交价、均价还是信号价为基准：

### 7.7 信号冲突和重复

- 多空条件同一时刻成立时如何处理：
- 持仓期间是否允许加仓：
- 是否允许反手：
- 退出后能否立即重新开仓：
- 冷却时间或冷却Tick数量（或明确的行情事件数量）：

当前模板不支持加仓和直接反手。若以上任一答案为“允许”，应停止生成并提出
公共模板扩展需求。

### 7.8 示例

至少给出以下七类“输入状态 → 期望意图”，分别覆盖空仓、多头持仓和空头持仓：

| 行情/指标/持仓 | 期望意图 | 原因 |
| --- | --- | --- |
| 空仓且做多条件成立 | `ENTER_LONG` |  |
| 空仓且做空条件成立 | `ENTER_SHORT` |  |
| 多头持仓且退出条件成立 | `EXIT` |  |
| 空头持仓且退出条件成立 | `EXIT` |  |
| 无信号 | `HOLD` |  |
| 多空信号同时成立 | 文档明确结果 |  |
| 条件恰好等于临界值 | 文档明确结果 |  |

### 7.9 未定义项

策略文档没有明确说明的业务规则，DeepSeek必须列为问题，不得自行猜测后直接生成实盘逻辑。

## 8. DeepSeek生成任务模板

可以把下面这段要求与交易员策略文档一起提供给DeepSeek：

```text
请基于本项目的 XinQiCtaTemplate 生成一个新的策略子类。

要求：
0. 只以 XinQiStrategy_Generation_Guide.md 和 XinQiCtaTemplate.md 为依据，
   禁止使用 XinQiCtaTemplate_Legacy.md 生成新策略。
1. 先逐条提取并复述策略规则，不要立即写代码。
2. 列出文档中的歧义、缺失边界和冲突规则；未确认前不得自行猜测。
3. 策略只通过 update_strategy_data() 更新策略数据，通过
   generate_trade_intent() 返回 HOLD、ENTER_LONG、ENTER_SHORT 或 EXIT。
   新策略类必须声明 use_trade_intent_api = True。
4. 当前只允许Tick驱动；若文档要求K线、加仓、直接反手、多合约或多腿，
   停止生成并说明需要扩展公共模板。
5. 默认只允许覆盖 update_strategy_data() 和 generate_trade_intent()；
   只有策略文档明确需要时，才允许实现本规范4.2节钩子；其余基类方法一律
   不得覆盖或直接调用。
6. 不得直接调用 buy、sell、short、cover、send_order、insert_order
   或 cancel_all。
7. 不得直接修改任何框架执行状态；意图函数必须确定、无副作用，reason稳定。
8. 重写 reset_round_variable/reset_tmp_variable 时必须先调用 super()。
9. 同时生成 unittest 场景测试，逐项覆盖做多、做空、退出、保持、
   临界值和信号冲突。
10. 输出“策略文档条款 → 代码方法 → 测试用例”对应表。
11. 不修改 VTP Gateway、CTA Engine 和公共模板。
```

## 9. 每次生成的交付物

建议每个策略至少包含：

```text
strategies/<strategy_name>.py
strategy_specs/<strategy_name>.yaml
tests/test_<strategy_name>.py
```

其中：

- Python文件是策略实现；
- YAML文件是经过交易员确认的结构化规则；
- 测试文件证明关键行情场景会产生预期意图。

## 10. 当前兼容边界

本次意图层已经解决：

- 策略意图与`CtaTradeState`分离；
- 新策略不需要实现旧的`x_judge_*`和`x_insert_*`；
- 多头、空头、退出和保持意图有统一入口；
- 止盈止损成为退出原因，而不是新路径的不同执行状态；
- 旧策略仍可继续走原有钩子；
- 多手部分成交按累计成交量推进状态；
- 撤单、拒单后可根据实际持仓恢复为空闲或持仓状态；
- 记录活动委托ID和累计成交量；
- 对中金所超过20手的意图在进入VTP网关前拆单并汇总全部委托ID；
- 过滤重复成交，非当前意图成交会停止策略并要求人工核对；
- 新策略遗漏意图或返回错误类型时，可通过`use_trade_intent_api = True`
  立即暴露错误；
- 单元测试使用AST检查策略覆盖白名单、禁止调用和执行字段写入。
- 意图变化、意图接受结果和交易状态变化由公共模板自动写入JSONL审计日志，
  生成策略不得自行重复实现。

本次尚未解决：

- 委托超时后的自动撤单与恢复；
- 网关未按标准填充累计成交量时，迟到成交的自动对账；
- 重启后的意图和执行状态恢复；
- 收盘强平中的阻塞循环；
- 不同品种的完整交易时段。

在这些公共能力完善前，生成策略必须先经过回测和模拟盘验证，不应直接进入实盘。

## 11. 本地契约验证

在项目根目录执行：

```bash
PYTHONPATH=.:src/vnpy-ctastrategy \
python -m unittest discover \
  -s src/vnpy-ctastrategy/tests \
  -p 'test_*.py' -v
```

测试不仅核验意图和执行状态，还会使用AST扫描 `strategies` 目录中的
`XinQiCtaTemplate` 子类。违反覆盖白名单、直接调用报单方法或修改执行层字段时，
测试会失败。
