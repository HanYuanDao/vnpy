import sys

print("exe:", sys.executable)
print("sys.path[0:6]:", sys.path[:6])

from vnpy.event import EventEngine
from vnpy.trader.engine import MainEngine
from vnpy.trader.ui import MainWindow, create_qapp
from vnpy_vtp import VtpGateway
from vnpy_vtp.ui import VtpConnectDialog

from vnpy_algotrading import AlgoTradingApp
from vnpy_chartwizard import ChartWizardApp
from vnpy_ctabacktester import CtaBacktesterApp
from vnpy_ctastrategy import CtaStrategyApp
from vnpy_datamanager import DataManagerApp
# from vnpy_datarecorder import DataRecorderApp
# from vnpy_excelrtd import ExcelRtdApp
from vnpy_optionmaster import OptionMasterApp
from vnpy_paperaccount import PaperAccountApp
from vnpy_portfoliomanager import PortfolioManagerApp
from vnpy_portfoliostrategy import PortfolioStrategyApp
from vnpy_riskmanager import RiskManagerApp
from vnpy_rpcservice import RpcServiceApp
from vnpy_scripttrader import ScriptTraderApp
from vnpy_spreadtrading import SpreadTradingApp
from vnpy_webtrader import WebTraderApp
# from vnpy_mongodb import Database as MongodbDatabase


class XinQiMainWindow(MainWindow):
    """仅为 VTP 使用两步登录窗口。"""

    def connect_gateway(self, gateway_name: str) -> None:
        if gateway_name == VtpGateway.default_name:
            VtpConnectDialog(self.main_engine, gateway_name).exec()
        else:
            super().connect_gateway(gateway_name)


def main():
    """Start VN Trader"""
    qapp = create_qapp()

    event_engine = EventEngine()
    main_engine = MainEngine(event_engine)

    main_engine.add_gateway(VtpGateway)

    main_engine.add_app(AlgoTradingApp)
    main_engine.add_app(ChartWizardApp)
    main_engine.add_app(CtaBacktesterApp)
    main_engine.add_app(CtaStrategyApp)
    main_engine.add_app(DataManagerApp)
    # main_engine.add_app(DataRecorderApp)
    # main_engine.add_app(ExcelRtdApp)
    main_engine.add_app(OptionMasterApp)
    # 本地单
    # main_engine.add_app(PaperAccountApp)
    main_engine.add_app(PortfolioManagerApp)
    main_engine.add_app(PortfolioStrategyApp)
    main_engine.add_app(RiskManagerApp)
    # main_engine.add_app(RpcServiceApp)
    main_engine.add_app(ScriptTraderApp)
    main_engine.add_app(SpreadTradingApp)
    main_engine.add_app(WebTraderApp)
    # main_engine.add_app(MongodbDatabase)

    main_window = XinQiMainWindow(main_engine, event_engine)
    main_window.showMaximized()

    qapp.exec()


if __name__ == "__main__":
    main()
