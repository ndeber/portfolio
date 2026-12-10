package name.abuchen.portfolio.ui.views.dashboard;

import static org.junit.Assert.assertEquals;

import java.time.LocalDate;
import java.util.ArrayList;

import org.junit.Test;

import name.abuchen.portfolio.junit.PortfolioBuilder;
import name.abuchen.portfolio.junit.SecurityBuilder;
import name.abuchen.portfolio.junit.TestCurrencyConverter;
import name.abuchen.portfolio.model.Client;
import name.abuchen.portfolio.money.Values;
import name.abuchen.portfolio.snapshot.filter.PortfolioClientFilter;
import name.abuchen.portfolio.snapshot.trades.Trade;
import name.abuchen.portfolio.snapshot.trades.TradeCollector;
import name.abuchen.portfolio.util.Interval;

@SuppressWarnings("nls")
public class TradePeriodTotalsWidgetTest
{
    @Test
    public void totalsUseClosingDatesAndKeepAllOpenTradesInScope() throws Exception
    {
        var client = new Client();
        var first = new SecurityBuilder().addPrice("2025-01-01", Values.Quote.factorize(10)).addTo(client);
        var second = new SecurityBuilder().addPrice("2025-01-01", Values.Quote.factorize(5)).addTo(client);
        var selected = new PortfolioBuilder().buyPrice(first, "2023-01-01", 4, 8)
                        .sellPrice(first, "2023-12-31", 1, 100)
                        .sellPrice(first, "2024-01-01", 1, 11)
                        .sellPrice(first, "2024-12-31", 1, 5)
                        .buyPrice(second, "2025-01-01", 2, 7).addTo(client);
        new PortfolioBuilder().buyPrice(first, "2023-01-01", 10, 1)
                        .sellPrice(first, "2024-01-01", 10, 100).addTo(client);
        var scoped = new PortfolioClientFilter(selected, selected.getReferenceAccount()).filter(client);
        var converter = new TestCurrencyConverter();
        var collector = new TradeCollector(scoped, converter);
        var interval = Interval.of(LocalDate.parse("2023-12-31"), LocalDate.parse("2024-12-31"));
        var trades = new ArrayList<Trade>();
        trades.addAll(collector.collect(first));
        trades.addAll(collector.collect(second));
        var visible = trades.stream().filter(t -> t.isOpenOrClosedDuring(interval)).toList();
        assertEquals(4, visible.size());
        assertEquals(new TradePeriodTotalsWidget.Totals(300, -300, 200, -400),
                        TradePeriodTotalsWidget.Totals.from(visible, converter));
    }
}
