package name.abuchen.portfolio.tax;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.junit.Test;

import name.abuchen.portfolio.junit.AccountBuilder;
import name.abuchen.portfolio.junit.PortfolioBuilder;
import name.abuchen.portfolio.junit.SecurityBuilder;
import name.abuchen.portfolio.junit.TestCurrencyConverter;
import name.abuchen.portfolio.model.Classification;
import name.abuchen.portfolio.model.Client;
import name.abuchen.portfolio.model.Security;
import name.abuchen.portfolio.model.Taxonomy;
import name.abuchen.portfolio.money.Money;
import name.abuchen.portfolio.money.Values;
import name.abuchen.portfolio.snapshot.ClientPerformanceSnapshot;
import name.abuchen.portfolio.snapshot.ClientPerformanceSnapshot.CategoryType;
import name.abuchen.portfolio.snapshot.filter.PortfolioClientFilter;
import name.abuchen.portfolio.tax.XapaTaxableResult.Basis;
import name.abuchen.portfolio.util.Interval;

@SuppressWarnings("nls")
public class XapaTaxableResultTest
{
    private final Client client = new Client();
    private final Taxonomy types = new Taxonomy("Type d'actif");
    private final Interval period = Interval.of(LocalDate.parse("2015-01-02"), LocalDate.parse("2015-01-15"));

    public XapaTaxableResultTest()
    {
        types.setRootNode(new Classification("root", types.getName()));
        client.addTaxonomy(types);
    }

    private Classification type(String name)
    {
        var category = new Classification(types.getRoot(), name, name);
        types.getRoot().addChild(category);
        return category;
    }

    private Security holding(PortfolioBuilder portfolio, double endPrice)
    {
        var security = new SecurityBuilder().addPrice("2014-12-31", Values.Quote.factorize(100))
                        .addPrice("2015-01-15", Values.Quote.factorize(endPrice)).addTo(client);
        portfolio.buyPrice(security, "2014-12-31", 1, 100);
        return security;
    }

    @Test
    public void calculationSplitsAnOddCentWithoutDoubleCounting()
    {
        var portfolio = new PortfolioBuilder(new AccountBuilder().addTo(client));
        var security = holding(portfolio, 89.99);
        type("FCPI fiscal").addAssignment(new Classification.Assignment(security, 5000));
        type("OPCVM").addAssignment(new Classification.Assignment(security, 5000));
        portfolio.addTo(client);
        var snapshot = new ClientPerformanceSnapshot(client, new TestCurrencyConverter(), period);
        var category = snapshot.getCategoryByType(CategoryType.CAPITAL_GAINS);
        var result = new FundGainBreakdown(snapshot);
        var detail = category.getPositions().iterator().next();
        assertEquals(Money.of("EUR", -501), result.value(detail, FundGainBreakdown.Fund.FISCAL, true));
        assertEquals(Money.of("EUR", -500), result.value(category, FundGainBreakdown.Fund.OPCVM, true));
        org.junit.Assert.assertNull(result.value(detail, FundGainBreakdown.Fund.FISCAL, false));
        org.junit.Assert.assertNull(result.value(snapshot.getCategoryByType(CategoryType.REALIZED_CAPITAL_GAINS),
                        FundGainBreakdown.Fund.FISCAL, true));
    }

    @Test
    public void unrealizedGainsAreClassifiedPerPositionInTheSelectedPortfolio()
    {
        var account = new AccountBuilder().addTo(client);
        var selected = new PortfolioBuilder(account);
        var excluded = new PortfolioBuilder(account);
        for (String name : List.of("FCPI Juridiques", "OPCVM", "ETF", "Obligation", "Action", "Devise / Monétaire",
                        "Matière Négociée en Bourse (ETC/ETN)", "Cryptoactif", "Matières premières"))
        {
            var category = type(name);
            category.addAssignment(new Classification.Assignment(holding(selected, 110)));
            category.addAssignment(new Classification.Assignment(holding(selected, 96)));
        }

        var fiscal = type("FCPI Fiscaux");
        fiscal.addAssignment(new Classification.Assignment(holding(selected, 150)));
        fiscal.addAssignment(new Classification.Assignment(holding(selected, 80)));
        fiscal.addAssignment(new Classification.Assignment(holding(excluded, 60)));
        var portfolio = selected.addTo(client);
        excluded.addTo(client);
        var filtered = new PortfolioClientFilter(portfolio, account).filter(client);

        for (boolean fifo : List.of(true, false))
        {
            var snapshot = new ClientPerformanceSnapshot(filtered, new TestCurrencyConverter(), period, fifo);
            var result = new XapaTaxableResult(snapshot);
            var taxable = new XapaTaxableResult(snapshot, Basis.TAXABLE);
            var gains = snapshot.getCategoryByType(CategoryType.CAPITAL_GAINS);
            var breakdown = new FundGainBreakdown(snapshot);
            for (var fund : FundGainBreakdown.Fund.values())
            {
                boolean fiscalFund = fund == FundGainBreakdown.Fund.FISCAL;
                assertEquals(Money.of("EUR", fiscalFund ? 50_00 : 10_00), breakdown.value(gains, fund, false));
                assertEquals(Money.of("EUR", fiscalFund ? -20_00 : -4_00), breakdown.value(gains, fund, true));
            }
            assertEquals(Money.of("EUR", 84_00), gains.getValuation());
            assertEquals(Money.of("EUR", 34_00), result.getValue(gains).orElseThrow());
            assertEquals(Money.of("EUR", 54_00), taxable.getValue(gains).orElseThrow());
            for (var position : gains.getPositions())
            {
                var value = position.getValue();
                assertEquals(value.getAmount() == 50_00 ? Money.of("EUR", 0) : value, result.getValue(position).orElseThrow());
                var isFiscal = value.getAmount() == 50_00 || value.getAmount() == -20_00;
                assertEquals(isFiscal ? Money.of("EUR", 0) : value, taxable.getValue(position).orElseThrow());
            }
            assertEquals(Money.of("EUR", 54_00), taxable.getValue(snapshot.getCategoryByType(CategoryType.FINAL_VALUE)).orElseThrow());
            assertEquals(Money.of("EUR", 34_00), result.getValue(snapshot.getCategoryByType(CategoryType.FINAL_VALUE)).orElseThrow());
        }
    }

    @Test
    public void excludesOnlyTheFiscalFcpiShareOfAMixedPosition()
    {
        var account = new AccountBuilder().addTo(client);
        var portfolio = new PortfolioBuilder(account);
        var security = holding(portfolio, 89.99);
        type("FCPI fiscal").addAssignment(new Classification.Assignment(security, 5000));
        type("ETF").addAssignment(new Classification.Assignment(security, 5000));
        portfolio.addTo(client);

        var snapshot = new ClientPerformanceSnapshot(client, new TestCurrencyConverter(), period);
        var total = snapshot.getCategoryByType(CategoryType.FINAL_VALUE);
        assertEquals(Money.of("EUR", -10_01), new XapaTaxableResult(snapshot, Basis.ACCOUNTING).getValue(total).orElseThrow());
        assertEquals(Money.of("EUR", -5_01), new XapaTaxableResult(snapshot, Basis.TAXABLE).getValue(total).orElseThrow());
    }

    @Test
    public void asksForEachUnknownTypeAndTheUnassignedFractionBeforePublishingTheTotal()
    {
        var account = new AccountBuilder().interest("2015-01-08", 2_00).addTo(client);
        var portfolio = new PortfolioBuilder(account);
        var partlyClassified = holding(portfolio, 110.01);
        type("ETF").addAssignment(new Classification.Assignment(partlyClassified, 5000));
        var newType = type("New type");
        newType.addAssignment(new Classification.Assignment(holding(portfolio, 140)));
        newType.addAssignment(new Classification.Assignment(holding(portfolio, 93)));
        portfolio.addTo(client);
        var snapshot = new ClientPerformanceSnapshot(client, new TestCurrencyConverter(), period);
        var gains = snapshot.getCategoryByType(CategoryType.CAPITAL_GAINS);
        var last = snapshot.getCategoryByType(CategoryType.FINAL_VALUE);
        var pending = new XapaTaxableResult(snapshot);
        assertEquals(2, pending.getConfigurableTypes().size());
        assertTrue(pending.getValue(last).isEmpty());
        assertTrue(pending.getValue(gains).isEmpty());
        gains.getPositions().forEach(p -> assertTrue(pending.getValue(p).isEmpty()));
        assertEquals(Money.of("EUR", 2_00), pending.getValue(snapshot.getCategoryByType(CategoryType.EARNINGS)).orElseThrow());

        var pendingTaxable = new XapaTaxableResult(snapshot, Basis.TAXABLE);
        assertEquals(pending.getConfigurableTypes(), pendingTaxable.getConfigurableTypes());
        assertTrue(pendingTaxable.getValue(gains).isEmpty());
        assertTrue(pendingTaxable.getValue(last).isEmpty());

        var newAssetType = pending.getConfigurableTypes().stream().filter(t -> t.id().equals(newType.getId())).findFirst().orElseThrow();
        newAssetType.setRule(client, XapaTaxableResult.Rule.LOSSES_ONLY);
        newType.setName("Renamed type");
        var partlyResolved = new XapaTaxableResult(snapshot);
        assertTrue(partlyResolved.getValue(last).isEmpty());
        var unassigned = partlyResolved.getConfigurableTypes().stream().filter(t -> t.getRule(client).isEmpty()).findFirst().orElseThrow();
        unassigned.setRule(client, XapaTaxableResult.Rule.EXCLUDE);

        var resolved = new XapaTaxableResult(snapshot);
        assertEquals(Money.of("EUR", -1_99), resolved.getValue(gains).orElseThrow());
        assertEquals(Money.of("EUR", 0_01), resolved.getValue(last).orElseThrow());
        assertEquals(resolved.getValue(last), new XapaTaxableResult(snapshot, Basis.TAXABLE).getValue(last));
        newAssetType.setRule(client, XapaTaxableResult.Rule.INCLUDE);
        assertEquals(Money.of("EUR", 40_01), new XapaTaxableResult(snapshot).getValue(last).orElseThrow());
    }

    @Test
    public void reconcilesIncomeRealizedGainsFeesRefundsAndCashFxWithoutTransfersOrTaxes()
    {
        var account = new AccountBuilder().deposit_("2014-12-31", 1000_00).deposit_("2015-01-05", 200_00)
                        .withdraw("2015-01-06", 40_00).interest("2015-01-07", 10_00)
                        .fees____("2015-01-08", 6_00).fees_refund("2015-01-09", 2_00)
                        .tax_____("2015-01-12", 8_00).addTo(client);
        new AccountBuilder("USD").deposit_("2015-01-02", 100_00).addTo(client);
        var portfolio = new PortfolioBuilder(account);
        var sold = holding(portfolio, 115);
        type("FCPI Fiscaux").addAssignment(new Classification.Assignment(sold));
        portfolio.sellPrice(sold, "2015-01-08", 1, 115).addTo(client);

        var snapshot = new ClientPerformanceSnapshot(client, new TestCurrencyConverter(), period);
        for (var basis : Basis.values())
        {
            var result = new XapaTaxableResult(snapshot, basis);
            var zero = Money.of("EUR", 0);
            for (var type : List.of(CategoryType.INITIAL_VALUE, CategoryType.TAXES, CategoryType.TRANSFERS))
            {
                var category = snapshot.getCategoryByType(type);
                assertFalse(category.getValuation().isZero());
                assertEquals(zero, result.getValue(category).orElseThrow());
                category.getPositions().forEach(p -> assertEquals(zero, result.getValue(p).orElseThrow()));
            }
            var currency = snapshot.getValue(CategoryType.CURRENCY_GAINS);
            assertFalse(currency.isZero());
            assertEquals(currency, result.getValue(snapshot.getCategoryByType(CategoryType.CURRENCY_GAINS)).orElseThrow());
            assertEquals(Money.of("EUR", 15_00), result.getValue(snapshot.getCategoryByType(CategoryType.REALIZED_CAPITAL_GAINS)).orElseThrow());
            assertEquals(Money.of("EUR", 10_00), result.getValue(snapshot.getCategoryByType(CategoryType.EARNINGS)).orElseThrow());
            assertEquals(Money.of("EUR", -4_00), result.getValue(snapshot.getCategoryByType(CategoryType.FEES)).orElseThrow());
            assertEquals(Money.of("EUR", 21_00).add(currency), result.getValue(snapshot.getCategoryByType(CategoryType.FINAL_VALUE)).orElseThrow());
        }
    }
}
