package name.abuchen.portfolio.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import name.abuchen.portfolio.model.Classification;
import name.abuchen.portfolio.model.Security;
import name.abuchen.portfolio.money.Money;
import name.abuchen.portfolio.snapshot.ClientPerformanceSnapshot;
import name.abuchen.portfolio.snapshot.ClientPerformanceSnapshot.CategoryType;
import name.abuchen.portfolio.snapshot.filter.ReadOnlyClient;

/** Allocation of the calculation tab's period capital gains, in snapshot currency. */
public final class FundGainBreakdown
{
    public enum Fund
    {
        FISCAL, LEGAL, OPCVM
    }

    private final Map<Object, long[]> values = new HashMap<>();
    private final String currency;

    public FundGainBreakdown(ClientPerformanceSnapshot snapshot)
    {
        var category = snapshot.getCategoryByType(CategoryType.CAPITAL_GAINS);
        currency = category.getValuation().getCurrencyCode();
        var totals = new long[Fund.values().length * 2];
        values.put(category, totals);
        var weights = new HashMap<Security, EnumMap<Fund, Integer>>();
        var types = ReadOnlyClient.unwrap(snapshot.getClient()).getTaxonomies().stream()
                        .filter(t -> "Type d'actif".equalsIgnoreCase(t.getName().strip().replace('’', '\''))) //$NON-NLS-1$
                        .findFirst();
        if (types.isEmpty())
            return;
        for (var c : types.get().getAllClassifications())
        {
            var fund = fundOf(c);
            if (fund == null)
                continue;
            for (var a : c.getAssignments())
                if (a.getInvestmentVehicle() instanceof Security security && a.getWeight() > 0)
                    weights.computeIfAbsent(security, k -> new EnumMap<>(Fund.class)).merge(fund, a.getWeight(), Integer::sum);
        }
        for (var position : category.getPositions())
        {
            var split = weights.get(position.getSecurity());
            if (split == null)
                continue;
            var gain = position.getValue();
            long previous = 0;
            int cumulativeWeight = 0;
            var amounts = new long[totals.length];
            for (var entry : split.entrySet())
            {
                cumulativeWeight += entry.getValue();
                // Round cumulative shares so splitting a cent cannot create an extra cent.
                long cumulative = BigDecimal.valueOf(gain.getAmount()).multiply(BigDecimal.valueOf(cumulativeWeight))
                                .divide(Classification.ONE_HUNDRED_PERCENT_BD, 0, RoundingMode.HALF_UP).longValueExact();
                int index = index(entry.getKey(), gain.isNegative());
                amounts[index] = cumulative - previous;
                totals[index] += amounts[index];
                previous = cumulative;
            }
            values.put(position, amounts);
        }
    }

    @SuppressWarnings("nls")
    private static Fund fundOf(Classification classification)
    {
        for (var c = classification; c != null; c = c.getParent())
        {
            switch (c.getName().strip().toLowerCase(Locale.ROOT))
            {
                case "fcpi fiscal", "fcpi fiscaux", "fonds fiscal", "fonds fiscaux": return Fund.FISCAL;
                case "fcpi juridique", "fcpi juridiques", "fonds juridique", "fonds juridiques": return Fund.LEGAL;
                case "opcvm": return Fund.OPCVM;
                default: break;
            }
        }
        return null;
    }

    private static int index(Fund fund, boolean loss)
    {
        return fund.ordinal() * 2 + (loss ? 1 : 0);
    }

    public Money value(Object row, Fund fund, boolean loss)
    {
        var amounts = values.get(row);
        if (amounts == null)
            return null;
        long amount = amounts[index(fund, loss)];
        return amount == 0 && row instanceof ClientPerformanceSnapshot.Position ? null : Money.of(currency, amount);
    }
}
