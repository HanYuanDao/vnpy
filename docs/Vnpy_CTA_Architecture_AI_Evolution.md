# vn.py CTA 架构与 AI 策略开发演进分析

> 文档日期：2026-10-22  
> 文档性质：架构方向讨论基线  
> 适用工程：当前 vn.py 二次开发项目、VTP Gateway、`XinQiCtaTemplate` 及其后续策略体系  
> 本文不代表已经完成的代码改造；“现状”与“建议”会明确区分。

## 1. 文档目的

本项目已经将稳定 Windows 客户端中的行情和期货交易能力逐步移植到 vn.py：

- `VtpMdApi` 对接自有行情服务器，支持 TCP/UDP 行情服务；
- `VtpTdApi` 对接傀儡机服务，由傀儡机负责请求转发、代理和必要数据保存，再通过 CTP 对接交易所；
- vn.py 负责统一的行情、合约、委托、成交、持仓、账户、CTA 策略和图形界面流程；
- `XinQiCtaTemplate` 在 vn.py 的 `CtaTemplate` 之上实现新旗自己的交易回合与状态机。

本文用于回答以下长期问题：

1. 继续以 vn.py 作为项目底座是否合理；
2. vn.py 与其他开源交易框架的期货交易流程有什么差异；
3. 当前 `XinQiCtaTemplate` 的大方向是否正确；
4. AI 能否把文字策略可靠地转换为策略代码；
5. 本项目应如何逐步形成适合 AI 生成、同时能安全实盘的策略开发体系。

## 2. 总体结论

### 2.1 当前结论

1. **继续以 vn.py 作为本项目的交易基础设施，大方向正确。**
   - 项目面向中国期货；
   - 已经完成 VTP 行情与交易接入；
   - 策略侧需要 Python；
   - vn.py 已提供 Gateway、事件引擎、OMS、CTA、回测、UI 和风控扩展基础。

2. **没有足够理由为了模板层问题而整体更换交易框架。**
   - 当前主要风险集中在 `XinQiCtaTemplate` 的业务状态机；
   - 这些问题不等于 vn.py 的 Gateway、OMS 和事件架构整体错误；
   - 更合理的方式是保留 vn.py，吸收其他框架的优秀设计。

3. **`XinQiCtaTemplate` 的“固定流程 + 子类扩展点”方向正确。**
   - 固定接口比每个策略从零实现交易流程更容易维护；
   - 也更适合 AI 生成策略代码；
   - 但当前模板还把策略意图、委托状态和持仓状态混在一起，尚未达到可靠生产模板的要求。

4. **AI 已经能够生成可运行的量化策略，但还不能默认保证业务语义正确。**
   - “能编译、能回测、有交易”不等于“准确执行了文字描述”；
   - 当前先进实践是 AI 生成代码后自动编译、测试、回测和修复；
   - 暂无充分公开证据证明“自然语言直接生成、无人审核并自动实盘”已成为可靠行业标准。

5. **本项目推荐路线：**

```text
自然语言策略
    ↓
结构化策略规格
    ↓
人工确认语义
    ↓
AI 生成策略逻辑和测试
    ↓
静态检查 + 场景测试 + 事件轨迹验证
    ↓
历史回测 + 样本外验证
    ↓
模拟盘
    ↓
人工批准
    ↓
受限实盘
```

不推荐：

```text
一句自然语言描述 → AI 生成 Python → 直接实盘
```

---

# 第一部分：现状与可考证的事实基础

## 3. 如何判断一个交易框架是否足够优秀

不能只根据“是否能收到行情”和“是否能发出报单”判断交易框架。一个可靠的期货交易系统至少应覆盖以下层次。

| 层次 | 核心职责 | 典型失败场景 |
| --- | --- | --- |
| 行情层 | 订阅、退订、断线重连、交易日、合约映射 | 夜盘交易日错误、漏订阅、断线后不恢复 |
| 信号层 | 指标、入场、退出、目标仓位 | 使用未来数据、边界条件错误、信号重复 |
| 委托层 | 提交、接受、部分成交、全成、撤单、拒单 | 把首笔成交误认为全部成交、撤单成交竞态 |
| 持仓层 | 多空、今昨仓、锁仓、净仓、策略归属 | 策略持仓与账户持仓不一致 |
| 风控层 | 规模、频率、资金、亏损、熔断、人工停机 | 重复报单、超仓、异常行情下持续下单 |
| 恢复层 | 重启、重连、活动委托查询、成交补录、持仓对账 | 重启后重复开仓、断线期间成交丢失 |
| 可观测层 | 日志、指标、事件记录、告警、回放 | 发生异常后无法还原真实过程 |

评价一个框架时，应重点考察：

- 回测和实盘是否共享核心交易语义；
- 委托状态是否完整；
- 持仓更新是否只依据真实成交；
- 策略信号是否与订单执行解耦；
- 是否支持断线、重启和对账；
- 风控是否位于所有报单的统一路径；
- 事件顺序是否确定、可记录、可回放；
- 是否适应目标市场的开平、今昨仓和交易时段规则。

## 4. vn.py 的交易流程与适用性

### 4.1 基础架构

vn.py 的核心流程是：

```text
交易接口/Gateway
    ↓ 推送 Tick、Order、Trade、Position、Account、Contract
EventEngine
    ↓
MainEngine + OmsEngine
    ↓
CTA Engine
    ↓
CtaTemplate 策略实例
```

标准 CTA 策略模板通常包含：

```python
class MyStrategy(CtaTemplate):
    parameters = []
    variables = []

    def on_init(self):
        pass

    def on_start(self):
        pass

    def on_stop(self):
        pass

    def on_tick(self, tick):
        pass

    def on_bar(self, bar):
        pass

    def on_order(self, order):
        pass

    def on_trade(self, trade):
        pass

    def on_stop_order(self, stop_order):
        pass
```

当前工程中的相关位置：

- [`CtaTemplate` 和 `XinQiCtaTemplate`](../src/vnpy-ctastrategy/vnpy_ctastrategy/template.py)
- [`CtaEngine`](../src/vnpy-ctastrategy/vnpy_ctastrategy/engine.py)
- [`CtaTradeState` 和期货品种定义](../vnpy/trader/constant.py)
- [`XinQiCtaTemplate` 现有设计文档](./XinQiCtaTemplate.md)

### 4.2 vn.py 的主要优势

1. **适合中国期货。**
   - 合约使用 `vt_symbol`；
   - 提供开仓、平仓、平今、平昨等基础语义；
   - 已有 CTP 等国内接口生态；
   - 适合接入当前 VTP 服务。

2. **Gateway 边界明确。**
   - Gateway 负责连接交易系统；
   - 通过统一对象推送行情、委托、成交、持仓、账户和合约；
   - 上层策略不需要了解 VTP 或 CTP 的底层协议。

3. **事件驱动结构简单清晰。**
   - 行情、委托和成交都转成事件；
   - CTA 引擎根据合约和订单映射调用对应策略；
   - 中低频策略容易理解和调试。

4. **回测和实盘策略接口接近。**
   - `CtaTemplate` 可以连接实盘 CTA 引擎或回测引擎；
   - 策略代码不需要为回测和实盘维护两套接口。

5. **扩展成本低。**
   - Python 策略开发效率较高；
   - UI、日志、数据库、回测和风控模块可以逐步组合。

### 4.3 vn.py 的边界

1. 默认事件引擎模型比较轻量，策略回调不应执行阻塞循环或长耗时任务。
2. `CtaTemplate` 提供的是基础接口，不会自动替策略处理所有部分成交、拒单、撤单竞态和重启恢复。
3. 策略变量的 JSON 持久化不等同于完整的订单事件存储或事件溯源。
4. 多账户、复杂组合、跨策略资金分配和生产级对账仍需业务层补充。
5. 高频和超低延迟不是 Python CTA 模块的主要目标。

### 4.4 对当前项目的判断

```text
vn.py 是否适合作为项目底座：适合
VTP Gateway 是否应继续保留：应继续保留
是否应因 XinQiCtaTemplate 的问题更换框架：不应
是否需要增强模板层、执行层和恢复层：需要
```

当前项目是 VTP 服务和 vn.py 之间的定制集成，已经完成连接和关键业务接口。整体迁移到其他框架会重新引入：

- 行情适配；
- 合约转换；
- 委托、成交、持仓和账户转换；
- UI 和运行入口；
- 回测接口；
- 日志、配置和部署；
- 已解决问题的重新验证。

除非未来业务变成微秒级交易、多市场撮合基础设施或大规模分布式组合系统，否则当前没有足够迁移动机。

## 5. 其他开源交易框架对比

### 5.1 Backtrader：简单的策略和回测模型

典型结构：

```python
class MyStrategy(bt.Strategy):
    params = (("period", 20),)

    def __init__(self):
        self.sma = bt.ind.SMA(period=self.p.period)

    def next(self):
        if self.data.close[0] > self.sma[0]:
            self.buy()

    def notify_order(self, order):
        pass

    def notify_trade(self, trade):
        pass
```

流程：

```text
数据推进 → next() → buy/sell → notify_order() → notify_trade()
```

优势：

- 代码模板简单；
- 指标系统和回测使用方便；
- AI 容易生成简单策略。

局限：

- 更偏研究和回测；
- 实盘连接依赖具体 Store/Broker 适配；
- 中国期货的今昨仓、交易日和交易接口不是核心优势；
- 不适合作为当前 VTP 工程的替代底座。

### 5.2 QuantConnect LEAN：模块化投资流程

LEAN 的 Algorithm Framework 将策略分成：

```text
Universe Selection
        ↓
Alpha → Insight
        ↓
Portfolio Construction → PortfolioTarget
        ↓
Risk Management
        ↓
Execution
```

典型结构：

```python
class MyAlgorithm(QCAlgorithm):
    def initialize(self):
        self.add_alpha(MyAlphaModel())
        self.set_portfolio_construction(MyPortfolioModel())
        self.add_risk_management(MyRiskModel())
        self.set_execution(MyExecutionModel())
```

最值得当前项目借鉴的是：

- 信号不直接等于订单；
- Alpha 产生交易观点；
- Portfolio Construction 决定目标仓位；
- Risk Management 修正目标；
- Execution 才负责实际委托。

优势：

- 关注点分离；
- 组件可以复用、替换和组合；
- 适合多品种、组合和资产配置策略；
- 结构化 API 对 AI 工具较友好。

局限：

- 对入场和退出强耦合的日内策略，模块化模型可能过重；
- 中国期货和 VTP 仍需自行适配；
- 当前工程整体迁移成本高。

### 5.3 NautilusTrader：严谨的事件、执行与恢复模型

典型执行过程：

```text
Strategy Command
      ↓
RiskEngine
      ↓
ExecutionEngine
      ↓
ExecutionClient / Venue
      ↓
OrderAccepted / OrderFilled / OrderCanceled / OrderRejected
      ↓
PositionOpened / PositionAdjusted / PositionClosed
```

重要特点：

- 订单、持仓、账户和时间变化都被建模为事件；
- 风控位于报单和改单路径；
- 区分订单成交事件和持仓变化事件；
- 强调实盘启动恢复、外部活动和执行对账；
- 回测和实盘尽量共享领域模型。

优势：

- 委托生命周期和持仓模型严谨；
- Rust 核心适合更高性能需求；
- 事件记录和确定性回放能力更强。

局限：

- 概念和接入复杂度更高；
- 中国期货和 VTP 仍需定制 Adapter；
- 当前项目更适合借鉴设计，而不是整体迁移。

### 5.4 WonderTrader：目标仓位和信号执行分离

CTA 模式的典型形式：

```python
class MyStrategy(BaseCtaStrategy):
    def on_init(self, context):
        pass

    def on_calculate(self, context):
        target = self.calculate_target_position()
        context.stra_set_position(self.code, target)
```

CTA 模式更偏向：

```text
策略计算目标仓位
    ↓
执行器比较当前仓位与目标仓位
    ↓
执行器完成买卖调整
```

HFT 模式则提供更细的 `on_order`、`on_trade`、`on_entrust` 等回调，由策略自行管理订单。

优势：

- 中国市场适应性较好；
- CTA 信号与执行分离；
- C++ 核心适合低延迟；
- 目标仓位接口适合中低频策略。

局限：

- 目标仓位模式可能隐藏部分委托细节；
- Python 与 C++ 混合系统的调试成本更高；
- 当前 VTP/vn.py 代码需要大规模迁移。

### 5.5 横向比较

下表是基于公开架构和当前项目需求的定性工程判断，不是统一硬件下的性能测试。

| 框架 | 中国期货适配 | 委托生命周期 | 信号/执行分离 | 低延迟 | 回测实盘一致性 | 对本项目的意义 |
| --- | --- | --- | --- | --- | --- | --- |
| vn.py | 很强 | 中等，策略需补强 | 中等 | 中等 | 较好 | 继续作为底座 |
| Backtrader | 弱 | 回测清晰，实盘依赖适配 | 弱 | 弱 | 中等 | 参考简单模板 |
| LEAN | 中等偏弱 | 强 | 很强 | 中等 | 强 | 借鉴模块分层 |
| NautilusTrader | 需要适配 | 很强 | 强 | 强 | 很强 | 借鉴订单、恢复和对账 |
| WonderTrader | 强 | CTA/HFT 模式不同 | 很强 | 很强 | 较好 | 借鉴目标仓位和执行器 |

## 6. `XinQiCtaTemplate` 当前方向判断

### 6.1 正确的方向

当前模板已经具备以下有价值的基础：

- 在 `CtaTemplate` 上增加新旗自己的业务语义；
- 使用状态枚举表达交易阶段；
- 统一开仓、止盈、止损和回合结束流程；
- 把行情参数、判断逻辑和实际报单拆成抽象方法；
- 具体策略子类只需要实现固定插槽；
- 比每个策略自行编写完整订单流程更适合 AI 生成。

这条路线应保留。

### 6.2 当前混合了三类状态

| 状态类别 | 示例 | 真相来源 |
| --- | --- | --- |
| 策略意图 | 想开多、想止损、想止盈 | 策略规则 |
| 委托状态 | 待提交、已接受、部分成交、全成、撤销、拒绝 | 交易接口回报 |
| 持仓状态 | 空仓、持多、持空、锁仓 | 成交和账户持仓 |

当前流程大致是：

```text
x_judge_4_open() 返回 True
    ↓
立即切换到 OPENING
    ↓
立即调用下单方法
```

但切换到 `OPENING` 后，订单可能：

- 没有真正发出；
- 被网关或服务器拒绝；
- 只成交一部分；
- 已撤单但又收到最后一笔成交；
- 在断线期间完成成交；
- 实际持仓已经变化，但策略没有收到完整回报。

因此，未来应采用：

```text
策略产生交易意图
    ↓
执行层创建订单计划
    ↓
交易接口确认委托
    ↓
按累计成交更新执行进度
    ↓
实际持仓达到目标
    ↓
交易阶段完成
```

核心原则：

> 信号状态不能代替委托状态；委托状态不能代替持仓事实。

### 6.3 当前已经识别的关键边界

详细代码分析见 [`XinQiCtaTemplate.md`](./XinQiCtaTemplate.md)。需要长期记住的关键点包括：

1. 当前模型主要按单手、一次成交完成设计；
2. 第一笔部分成交就可能推动状态完成；
3. 拒单或撤单没有完整的状态恢复流程；
4. 强平循环会阻塞事件处理路径；
5. 强平使用反向开仓，策略净持仓为零不等于账户真正清仓；
6. 策略状态、开仓成交记录和 `is_profit` 没有完整持久化；
7. 重启后可能出现持仓已经恢复、状态仍为 `INACTIVE`；
8. 交易日和交易时段仍是简化实现；
9. `vt_symbol` 与 `Produce.get_product()` 的解析边界需要修正；
10. 平仓成交时，回合变量可能在子类处理成交前被重置。

这些是模板层演进问题，不意味着需要更换 vn.py。

## 7. AI 生成交易策略的可行性

### 7.1 当前已经可以做到的事情

AI 已经可以在明确框架和工具支持下完成：

- 根据文字描述生成策略骨架；
- 调用指定交易框架 API；
- 修复语法、类型和导入错误；
- 运行回测；
- 阅读编译错误、运行异常和日志；
- 迭代修改代码；
- 生成指标、参数和基础测试；
- 对回测结果做解释；
- 在受控平台上部署模拟盘。

QuantConnect 的 Mia 是目前较完整的公开产品案例之一：

- 能读取项目上下文；
- 能编辑策略；
- 能调用 QuantConnect API；
- 能运行回测并依据错误继续修复；
- 能部署到模拟交易；
- 通过 MCP Server 把项目、回测和部署工具提供给 AI。

QuantConnect 官方称其内部测试中 Mia 在约 75% 的测试用例里能生成可工作代码。该数字属于平台官方陈述，不应视为独立第三方审计结论。

微软 RD-Agent/Qlib 代表另一条路线：

- 自动提出和实现因子；
- 自动进行模型训练；
- 根据实验反馈继续修改；
- 进行因子与模型的联合优化。

它更接近“AI 量化研究员”，主要面向因子、模型和研究流程，而不是任意期货策略的实盘委托生命周期。

### 7.2 当前仍不可靠的部分

AI 生成交易策略的主要问题已经不是简单的 Python 语法，而是业务语义：

- 把“突破后下一根 K 线开仓”写成当前 K 线收盘成交；
- 把大于写成大于等于；
- 多空方向相反；
- 止盈止损以错误基准价格计算；
- 重复开仓或无意加仓；
- 忽略部分成交；
- 使用未来数据；
- 忽略手续费、滑点、涨跌停和夜盘；
- 代码可以运行，但行为与文字规则不一致。

公开研究已经反复指出：

- 简单策略的代码可运行率已经较高；
- 随着持仓、库存、执行和风险逻辑变复杂，数值误差和行为偏差显著增加；
- 仅通过代码阅读或另一个 LLM 进行评审，可能发现不了“静默语义错误”；
- 必须比较策略在相同事件序列下产生的动作轨迹，而不能只比较最终收益。

### 7.3 “被大范围使用”需要区分三种含义

| 使用层级 | 当前成熟度 | 说明 |
| --- | --- | --- |
| AI 辅助写策略代码 | 较成熟 | 已广泛出现在 IDE、量化平台和通用编码助手中 |
| AI 自动生成并回测策略 | 正在快速落地 | QuantConnect Agents、Mia、RD-Agent 等已有完整案例 |
| AI 无人审核直接管理实盘资金 | 缺乏可靠公开证据 | 高风险，不能根据产品演示推断已成为行业标准 |

结论：

> AI 适合成为策略工程师、测试工程师和研究助手，暂时不应成为绕过规则、风控和审批的实盘控制器。

---

# 第二部分：展望、方案推演与推荐路径

## 8. 推荐的项目分层

```text
VTP 行情/交易服务
        │
        ▼
VtpGateway
连接、协议转换、查询、订阅、报单、回报
        │
        ▼
vn.py OMS + CTA Engine
事件分发、合约、账户、委托、成交、持仓
        │
        ├────────────────┐
        ▼                ▼
策略信号层            独立风控层
入场、退出、目标仓位   资金、规模、频率、亏损、熔断
        │                │
        └───────┬────────┘
                ▼
执行状态机
订单计划、报单、撤单、拒单、部分成交、超时和重试
                │
                ▼
恢复与对账
重启、断线、活动委托、成交补录、策略持仓与账户持仓核对
```

### 8.1 各层职责

#### VTP Gateway

只负责：

- 与行情服务器和傀儡机通信；
- 将外部协议转换成 vn.py 标准对象；
- 提供订阅、查询、报单和撤单；
- 推送真实的委托、成交、持仓、资金和合约事实。

不负责：

- 判断策略是否应开仓；
- 策略止盈止损；
- 选择策略参数。

#### 策略信号层

只负责：

- 读取行情和必要状态；
- 计算指标；
- 输出交易意图或目标仓位；
- 给出信号原因和必要参数。

不直接管理复杂订单生命周期。

#### 执行状态机

负责：

- 把交易意图转成订单计划；
- 保存订单 ID、目标量、已报量、已成交量和剩余量；
- 处理拒单、撤单、部分成交、超时和重复回报；
- 只有实际持仓达到目标，才报告阶段完成。

#### 风控层

负责所有策略共享的不可绕过规则：

- 单笔数量和名义金额；
- 每分钟报撤单次数；
- 每日成交和撤单上限；
- 最大持仓；
- 最大日亏损；
- 行情异常；
- 连接状态；
- 全局暂停和人工熔断。

#### 恢复与对账层

负责：

- 启动时查询活动委托、成交和持仓；
- 将本地执行状态与账户事实核对；
- 对断线期间发生的事件进行补录；
- 在不确定状态下停止新开仓，并等待人工处理或确定性恢复。

## 9. AI 友好的结构化策略规格

AI 不应直接从自由文字跳到实盘代码。中间应增加一个受约束的策略规格。例如：

```yaml
instrument: rb2610.SHFE
timeframe: 5m

entry:
  long:
    all:
      - close > sma(20)
      - rsi(14) < 70
  short:
    all:
      - close < sma(20)
      - rsi(14) > 30

position:
  fixed_size: 1
  allow_pyramiding: false

exit:
  stop_loss_ticks: 20
  take_profit_ticks: 40
  close_before_session_end_seconds: 300

execution:
  order_type: limit
  price_offset_ticks: 1
  partial_fill_policy: wait
  reject_policy: cancel_round

risk:
  max_daily_loss: 3000
  max_orders_per_minute: 5
```

以上只是用于说明结构，不代表已经确定具体字段。

### 9.1 生成流程

1. 用户描述策略；
2. AI 提取成结构化规格；
3. AI 用中文逐条复述规格；
4. 用户确认歧义项；
5. AI 生成策略子类；
6. AI 同时生成场景测试；
7. 自动运行静态检查、测试和回测；
8. 对比期望动作轨迹和实际动作轨迹；
9. 输出差异和无法确认的业务语义；
10. 通过后进入模拟盘，而不是直接实盘。

### 9.2 规格中必须显式表达的内容

- 合约或品种选择；
- Tick、K 线周期和指标数据范围；
- 入场条件；
- 出场条件；
- 条件边界是否包含等号；
- 多空是否对称；
- 下单时点和使用的价格；
- 是否允许加仓；
- 目标仓位或固定数量；
- 部分成交处理；
- 拒单、撤单和超时处理；
- 交易时段和交易日；
- 止盈止损基准；
- 收盘处理；
- 风控限制；
- 重启恢复策略。

## 10. AI 生成后的验证标准

### 10.1 语法正确不是充分条件

AI 生成策略至少要依次通过：

1. 导入和编译；
2. 类型和接口检查；
3. 指标预热检查；
4. 无未来数据检查；
5. 单元测试；
6. 委托状态场景测试；
7. 行为轨迹一致性测试；
8. 历史回测；
9. 样本外和滚动验证；
10. 模拟盘；
11. 人工批准；
12. 小规模受限实盘。

### 10.2 必备订单场景

任何生产策略模板至少应验证：

- 报单成功但未成交；
- 一次全部成交；
- 多次部分成交；
- 部分成交后撤单；
- 报单被拒绝；
- 撤单请求失败；
- 撤单与最后成交同时到达；
- 重复委托回报；
- 重复成交回报；
- 行情断线；
- 交易断线；
- 断线期间成交；
- 重启时有持仓无本地状态；
- 重启时有活动委托；
- 跨交易日；
- 夜盘跨自然日；
- 涨跌停无法成交；
- 收盘前未能完成退出。

### 10.3 应验证动作，不只验证收益

建议对同一组输入事件记录以下轨迹：

```text
时间
行情输入
策略意图
目标持仓
订单命令
订单状态
成交增量
策略持仓
账户持仓
风控结果
```

然后与人工确认的参考轨迹逐项比较。

原因是：

- 错误策略可能在某段历史数据上仍然盈利；
- 相同最终收益可能来自完全不同的交易过程；
- 只有动作轨迹才能发现边界条件、重复开仓和错误止损等问题。

## 11. 三种演进路线

### 11.1 路线 A：保守增强，当前推荐

适用前提：

- 近期仍以单品种、单手或小手数 CTA 为主；
- 首要目标是稳定和可验证；
- 不希望大规模改动现有工程。

内容：

1. 保留 vn.py、VTP Gateway 和当前模板接口；
2. 修复合约解析、强平阻塞、拒单恢复和部分成交问题；
3. 明确订单 ID、目标量和累计成交量；
4. 增加启动恢复和账户对账；
5. AI 只生成指标、信号和策略参数；
6. 订单状态机、风控和恢复逻辑由公共代码统一提供。

优势：

- 改动最小；
- 最符合当前工程边界；
- 容易逐项验证；
- 不会把尚未稳定的层次同时推倒重来。

局限：

- 复杂组合和多品种能力仍有限；
- 模板仍保留较强的“交易回合”业务特征。

### 11.2 路线 B：目标仓位化

适用前提：

- 后续需要多手、多品种或更多策略；
- 希望简化 AI 策略代码；
- 愿意增加统一执行组件。

策略只输出：

```python
target_position = 1    # 目标多一手
target_position = 0    # 目标空仓
target_position = -1   # 目标空一手
```

执行层负责：

- 当前仓位与目标仓位的差值；
- 平仓和反向开仓顺序；
- 今昨仓；
- 报价；
- 撤单重报；
- 部分成交；
- 达成目标后的确认。

优势：

- 信号和执行边界清晰；
- AI 生成代码更简单；
- 多策略可共享同一个执行器；
- 更接近 LEAN 和 WonderTrader 的成熟思想。

代价：

- 需要重新定义当前“回合结束”和“锁仓”的业务语义；
- 需要新增可靠目标仓位执行器；
- 对特殊订单策略可能需要保留直接订单模式。

### 11.3 路线 C：完整智能量化平台

适用前提：

- 希望 AI 自动完成研究、编码、实验和模拟盘；
- 有足够的历史数据、算力和工程资源；
- 基础交易和状态机已经稳定。

可能增加：

- 策略规格语言；
- 策略和测试生成器；
- 实验管理；
- 回测任务调度；
- 样本外和滚动验证；
- 自动参数搜索；
- 策略版本和数据版本记录；
- 模拟盘准入；
- 实盘监控和自动降级；
- 人工审批流程。

优势：

- 提高研究和开发效率；
- 策略实验可以标准化和规模化；
- 便于复现和回溯。

风险：

- 很容易在底层不稳定时过度建设上层；
- 自动生成大量回测会放大数据挖掘偏差；
- AI 可能生成大量“看似有效、实际过拟合”的策略；
- 需要严格的数据隔离、实验记录和准入标准。

当前不建议直接从路线 A 跳到路线 C。

## 12. 推荐的实施顺序

### 阶段 1：稳定事实层

目标：确保行情、委托、成交、持仓和账户信息真实可靠。

重点：

- VTP Gateway 回报完整性；
- 委托、成交去重；
- 查询与推送一致性；
- 交易日；
- 断线重连；
- 启动对账。

### 阶段 2：稳定执行状态机

目标：任何订单状态下都有确定行为。

重点：

- 订单计划；
- 部分成交；
- 拒单和撤单；
- 超时；
- 不阻塞事件线程；
- 持仓达到目标后才完成阶段。

### 阶段 3：收敛策略模板

目标：让子类只写真正的策略差异。

重点：

- 指标；
- 入场判断；
- 出场判断；
- 仓位目标；
- 策略参数；
- 策略级变量。

### 阶段 4：增加 AI 规格和生成

目标：文字描述先转成可确认规格，再生成代码和测试。

重点：

- 结构化规格；
- 歧义检查；
- 模板生成；
- 场景测试生成；
- 行为轨迹比较。

### 阶段 5：自动回测和模拟盘准入

目标：AI 可以完成研究闭环，但不能绕过安全边界。

重点：

- 自动回测；
- 样本外验证；
- 参数稳定性；
- 模拟盘观察；
- 人工审批；
- 受限实盘。

## 13. 当前推荐决策

1. 保留 vn.py 作为交易系统底座；
2. 保留已经完成的 VTP 行情和交易连接；
3. 不因 `XinQiCtaTemplate` 的问题整体更换框架；
4. 保留“固定模板 + 子类扩展”的设计思想；
5. 将策略意图、订单执行、持仓事实和风控逐步分层；
6. 先解决事件阻塞、部分成交、拒单、重启恢复和交易日问题；
7. 中期考虑目标仓位执行器；
8. AI 首先用于需求结构化、策略代码生成、测试生成和回测分析；
9. 公共执行状态机、账户恢复和硬风控不交给每个 AI 策略重复生成；
10. 以行为轨迹一致性作为策略正确性的核心标准，而不是只看是否运行或是否盈利。

## 14. 后续讨论时需要优先确认的业务语义

在继续改造 `XinQiCtaTemplate` 前，需要逐项确认：

1. “一个回合结束”是策略净持仓为零，还是多空毛持仓相等；
2. 正常止盈止损使用真实平仓，还是允许反向开仓锁仓；
3. 强平的目标是策略净仓为零，还是账户多空仓全部为零；
4. 部分成交后继续等待、撤余单、重新报价还是立即对冲；
5. 拒单后自动重试、回到空闲还是进入错误状态；
6. 撤单和成交竞态时，以什么规则确定下一步；
7. 交易日由行情服务器、交易服务器还是本地日历提供；
8. 策略重启后是否允许根据账户持仓自动恢复回合；
9. 多策略是否允许共享同一合约和账户持仓；
10. 是否采用目标仓位作为长期统一接口。

这些定义一旦确定，后续模板代码、测试用例和 AI 规格才能保持一致。

---

# 第三部分：参考资料

## 15. 本工程资料

- [`XinQiCtaTemplate` 源码](../src/vnpy-ctastrategy/vnpy_ctastrategy/template.py)
- [`TestXinQiCtaStrategy` 示例](../src/vnpy-ctastrategy/vnpy_ctastrategy/strategies/test_xinqi_cta.py)
- [`CtaEngine` 源码](../src/vnpy-ctastrategy/vnpy_ctastrategy/engine.py)
- [`CtaTradeState`、`Produce` 等定义](../vnpy/trader/constant.py)
- [`XinQiCtaTemplate` 现有设计文档](./XinQiCtaTemplate.md)

## 16. 官方框架资料

- [vn.py CTA 自动交易模块](https://www.vnpy.com/docs/cn/community/app/cta_strategy.html)
- [vn.py RiskManager 事前风控模块](https://www.vnpy.com/docs/cn/community/app/risk_manager.html)
- [vn.py BaseGateway 官方源码](https://github.com/vnpy/vnpy/blob/master/vnpy/trader/gateway.py)
- [vn.py EventEngine 官方源码](https://github.com/vnpy/vnpy/blob/master/vnpy/event/engine.py)
- [Backtrader Strategy](https://backtrader.com/docu/strategy/)
- [Backtrader Order](https://backtrader.com/docu/order/)
- [QuantConnect LEAN Algorithm Framework](https://www.quantconnect.com/docs/v2/writing-algorithms/algorithm-framework/overview)
- [QuantConnect Algorithm Engine](https://www.quantconnect.com/docs/v2/writing-algorithms/key-concepts/algorithm-engine)
- [NautilusTrader Documentation](https://nautilustrader.io/docs/latest/)
- [NautilusTrader Execution](https://nautilustrader.io/docs/latest/concepts/execution/)
- [NautilusTrader Events](https://nautilustrader.io/docs/latest/concepts/events/)
- [WonderTrader StrategyDefs](https://github.com/wondertrader/wtpy/blob/master/wtpy/StrategyDefs.py)
- [WonderTrader HFT/CTA 多引擎说明](https://github.com/wondertrader/docs/blob/main/source/docs/usage/hftstra.md)

## 17. AI 量化平台与研究资料

- [QuantConnect AI Assistance](https://www.quantconnect.com/docs/v2/ai-assistance/getting-started)
- [QuantConnect Agents](https://www.quantconnect.com/docs/v2/ai-assistance/agents)
- [QuantConnect MCP Server](https://www.quantconnect.com/docs/v2/ai-assistance/mcp-server/key-concepts)
- [Microsoft RD-Agent](https://github.com/microsoft/RD-Agent)
- [Microsoft Qlib](https://github.com/microsoft/qlib)
- [Market-Bench: Evaluating LLMs on Quantitative Trading](https://arxiv.org/abs/2512.12264)
- [QuantCode-Bench: Executable Algorithmic Trading Strategy Generation](https://arxiv.org/abs/2604.15151)
- [BacktestBench: Automated Quantitative Strategy Backtesting](https://arxiv.org/abs/2605.17937)
- [MintEval: Natural-Language-to-Strategy Behavioural Equivalence](https://arxiv.org/abs/2610.03080)

## 18. 资料使用注意事项

1. 官方产品页面中的使用量、成功率和性能指标属于官方陈述；
2. 不同框架的延迟指标通常来自不同硬件、语言和测试条件，不能直接横向比较；
3. 学术论文的回测结果不等同于真实资金实盘表现；
4. 预印本可能尚未经过完整同行评审；
5. AI 生成策略的正确性应以可执行测试和动作轨迹验证为准；
6. 本文记录的是 2026-10-22 时点的判断，框架和 AI 工具演进后应重新核验。

---

## 19. 一句话结论

> 当前正确方向不是替换 vn.py，也不是让 AI 直接控制实盘，而是保留 vn.py 和 VTP 的成熟基础，将 `XinQiCtaTemplate` 逐步改造成“策略意图清晰、执行状态可靠、风险不可绕过、行为可以验证”的模板，再在其上建立自然语言到结构化规格、代码、测试、回测和模拟盘的 AI 辅助开发链路。
