package name.abuchen.portfolio.ui.views.trades;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import name.abuchen.portfolio.junit.PortfolioBuilder;
import name.abuchen.portfolio.junit.SecurityBuilder;
import name.abuchen.portfolio.junit.TaxonomyBuilder;
import name.abuchen.portfolio.junit.TestCurrencyConverter;
import name.abuchen.portfolio.model.Classification;
import name.abuchen.portfolio.model.Client;
import name.abuchen.portfolio.money.Values;
import name.abuchen.portfolio.ui.views.trades.FundGainColumns.Fund;
import name.abuchen.portfolio.snapshot.filter.PortfolioClientFilter;
import name.abuchen.portfolio.snapshot.trades.TradeCollector;

@SuppressWarnings("nls")
public class TradeDetailsViewTotalsTest
{
    @Test
    public void openGainsRespectSignWeightsAndAssetTypeGrouping() throws Exception
    {
        var client = new Client();
        var security = new SecurityBuilder().addPrice("2025-01-01", Values.Quote.factorize(10)).addTo(client);
        new PortfolioBuilder().buyPrice(security, "2024-01-01", 100, 8).addTo(client);
        new PortfolioBuilder().buyPrice(security, "2024-01-01", 20, 12).addTo(client);
        new PortfolioBuilder().buyPrice(security, "2024-01-01", 10, 4)
                        .sellPrice(security, "2024-12-31", 10, 20).addTo(client);
        var taxonomy = new TaxonomyBuilder().addClassification("FCPI fiscaux").addClassification("OPCVM").addTo(client);
        taxonomy.setName("Type d’actif");
        for (var c : taxonomy.getRoot().getChildren())
            c.addAssignment(new Classification.Assignment(security, Classification.ONE_HUNDRED_PERCENT / 2));
        var converter = new TestCurrencyConverter();
        var trades = new TradeCollector(client, converter).collect(security);
        for (var grouping : java.util.Arrays.asList(null, taxonomy))
        {
            var rows = TradeDetailsView.buildTableRows(trades, grouping, converter, true, false);
            var gains = new FundGainColumns(client, grouping, trades, rows, converter);
            var sum = rows.getLast();
            for (var fund : List.of(Fund.FISCAL, Fund.OPCVM))
            {
                assertEquals(10000L, gains.value(sum, fund, false).getAmount());
                assertEquals(-2000L, gains.value(sum, fund, true).getAmount());
            }
            assertEquals(0L, gains.value(sum, Fund.LEGAL, false).getAmount());
            for (var row : rows)
                if (row instanceof TradeElement e && e.isCategory())
                {
                    boolean fiscal = e.getClassification().getName().startsWith("FCPI");
                    assertEquals(fiscal ? 10000L : 0L, gains.value(row, Fund.FISCAL, false).getAmount());
                    assertEquals(fiscal ? 0L : -2000L, gains.value(row, Fund.OPCVM, true).getAmount());
                }
        }
    }

    @Test
    public void ungroupedTotalUsesOnlyTradesInTheSelection() throws Exception
    {
        var client = new Client();
        var security = new SecurityBuilder().addTo(client);
        var personal = new PortfolioBuilder().buyPrice(security, "2024-01-01", 100, 10)
                        .sellPrice(security, "2024-12-31", 10, 20)
                        .sellPrice(security, "2025-01-01", 20, 12)
                        .sellPrice(security, "2025-12-31", 30, 7).addTo(client);
        new PortfolioBuilder().buyPrice(security, "2024-01-01", 100, 10)
                        .sellPrice(security, "2025-01-01", 100, 30).addTo(client);

        var converter = new TestCurrencyConverter();
        var filtered = new PortfolioClientFilter(personal, personal.getReferenceAccount()).filter(client);
        var visible = new TradeCollector(filtered, converter).collect(security).stream()
                        .filter(t -> t.getEnd().filter(d -> d.getYear() == 2025).isPresent()).toList();

        var rows = TradeDetailsView.buildTableRows(visible, null, converter, true, false);
        assertEquals(2, visible.size());
        assertEquals(visible, rows.subList(0, 2));
        var bottom = (TradeElement) rows.getLast();
        assertTrue(bottom.getSortOrder() > 0);
        assertEquals(-5000L, bottom.getTotals().getTotalProfitLoss().getAmount());
        assertEquals(-5000L, bottom.getTotals().getTotalProfitLossMovingAverage().getAmount());
    }

    @Test
    public void totalCountsASplitClassificationOnceAndSupportsShortTrades() throws Exception
    {
        var client = new Client();
        var security = new SecurityBuilder().addTo(client);
        new PortfolioBuilder().sellPrice(security, "2024-01-01", 10, 10)
                        .buyPrice(security, "2025-01-01", 10, 12).addTo(client);
        var converter = new TestCurrencyConverter();
        var trades = new TradeCollector(client, converter).collect(security);
        var taxonomy = new TaxonomyBuilder().addClassification("one").addTo(client);
        taxonomy.getClassificationById("one")
                        .addAssignment(new Classification.Assignment(security, Classification.ONE_HUNDRED_PERCENT / 2));

        var rows = TradeDetailsView.buildTableRows(trades, taxonomy, converter, false, false);
        var total = ((TradeElement) rows.getFirst()).getTotals();
        assertSame(total, ((TradeElement) rows.getLast()).getTotals());
        assertEquals(6, rows.size());
        assertEquals(1L, total.getTradeCount());
        assertEquals(-2000L, total.getTotalProfitLoss().getAmount());
    }

    @Test
    public void emptySelectionHonoursTotalPlacement()
    {
        var converter = new TestCurrencyConverter();
        var rows = TradeDetailsView.buildTableRows(List.of(), null, converter, false, false);
        var top = (TradeElement) rows.getFirst();
        var bottom = (TradeElement) rows.getLast();
        assertEquals(2, rows.size());
        assertTrue(top.getSortOrder() < 0);
        assertSame(top.getTotals(), bottom.getTotals());
        assertEquals(0L, top.getTotals().getTotalProfitLoss().getAmount());
        assertTrue(TradeDetailsView.buildTableRows(List.of(), null, converter, true, true).isEmpty());
    }
}
