"""新期主框架兼容性检查，不连接真实网关或发送通知。"""
from unittest.mock import patch

from vnpy.trader.constant import CtaTradeState, Direction, Exchange, ExchangeXinQi, OrderType
from vnpy.trader.engine import EmailEngine, MainEngine, WechatEngine
from vnpy.trader.object import OrderRequest, TradeData


def test_legacy_email_and_unified_notifications() -> None:
    with patch.object(EmailEngine, "send_email") as email, patch.object(WechatEngine, "send_wechat") as wechat:
        engine = MainEngine()
        try:
            engine.send_email("subject", "message", None)
            email.assert_called_once_with("subject", "message", None)
            wechat.assert_not_called()

            engine.send_notification("message", "subject")
            email.assert_called_with("subject", "message")
            wechat.assert_called_once_with("subject\nmessage")
        finally:
            engine.close()


def test_xinqi_order_fields() -> None:
    assert CtaTradeState.EXITING.value == 20
    assert ExchangeXinQi.CFFEX.value[1] == Exchange.CFFEX
    request = OrderRequest(
        symbol="IC2307", exchange=Exchange.CFFEX, direction=Direction.LONG,
        type=OrderType.LIMIT, volume=1, price=3900, memo="open"
    )
    order = request.create_order_data("1", "VTP")
    trade = TradeData(
        symbol=order.symbol, exchange=order.exchange, orderid=order.orderid,
        tradeid="1", gateway_name=order.gateway_name, trade_memo=order.memo
    )
    assert trade.trade_memo == "open"
