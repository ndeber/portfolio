package name.abuchen.portfolio.ui.views.trades;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import name.abuchen.portfolio.model.Classification;
import name.abuchen.portfolio.model.Client;
import name.abuchen.portfolio.model.Security;
import name.abuchen.portfolio.model.Taxonomy;
import name.abuchen.portfolio.money.CurrencyConverter;
import name.abuchen.portfolio.money.Money;
import name.abuchen.portfolio.snapshot.trades.Trade;

/** Signed, open-position gains in reporting currency for the current filtered rows. */
public final class FundGainColumns
{
    public enum Fund
    {
        FISCAL, LEGAL, OPCVM;

        @SuppressWarnings("nls")
        static Fund of(Classification classification)
        {
            for (var c = classification; c != null; c = c.getParent())
            {
                var fund = switch (c.getName().strip().toLowerCase(Locale.ROOT))
                {
                    case "fcpi fiscal", "fcpi fiscaux", "fonds fiscal", "fonds fiscaux" -> FISCAL;
                    case "fcpi juridique", "fcpi juridiques", "fonds juridique", "fonds juridiques" -> LEGAL;
                    case "opcvm" -> OPCVM;
                    default -> (Fund) null;
                };
                if (fund != null)
                    return fund;
            }
            return null;
        }
    }

    private final Map<Object, long[]> amounts = new HashMap<>();
    private final String currency;

    public FundGainColumns(Client client, Taxonomy grouping, List<Trade> trades, List<?> rows, CurrencyConverter converter)
    {
        currency = converter.getTermCurrency();
        var types = client.getTaxonomies().stream()
                        .filter(t -> "Type d'actif".equalsIgnoreCase(t.getName().strip().replace('’', '\''))) //$NON-NLS-1$
                        .findFirst().orElse(null);
        var weights = new HashMap<Security, EnumMap<Fund, Integer>>();
        if (types != null)
            for (var c : types.getAllClassifications())
            {
                var fund = Fund.of(c);
                if (fund != null)
                    for (var a : c.getAssignments())
                        if (a.getInvestmentVehicle() instanceof Security security && a.getWeight() > 0)
                            weights.computeIfAbsent(security, k -> new EnumMap<>(Fund.class))
                                            .merge(fund, a.getWeight(), Integer::sum);
            }

        var total = new long[6];
        var today = converter.at(LocalDate.now());
        var openGain = new HashMap<Trade, Money>();
        for (var trade : trades)
        {
            if (trade.isClosed() || !weights.containsKey(trade.getSecurity()))
                continue;
            var gain = trade.getProfitLoss().with(today);
            openGain.put(trade, gain);
            var values = new long[6];
            weights.get(trade.getSecurity()).forEach((fund, weight) -> {
                int i = index(fund, gain.isNegative());
                values[i] = gain.multiplyAndRound(weight / (double) Classification.ONE_HUNDRED_PERCENT).getAmount();
                total[i] += values[i];
            });
            amounts.put(trade, values);
        }

        // Category headers precede their detail rows in the unsorted table model.
        TradeElement header = null;
        for (var row : rows)
        {
            if (!(row instanceof TradeElement element))
                continue;
            if (element.isTotal())
                amounts.put(row, total);
            else if (element.isCategory())
            {
                header = element;
                amounts.put(row, new long[6]);
            }
            else if (header != null && openGain.containsKey(element.getTrade()))
            {
                var gain = openGain.get(element.getTrade());
                var values = new long[6];
                if (grouping == types)
                {
                    // This row is already split by asset type.
                    var fund = Fund.of(header.getCategory().getTaxonomyClassification());
                    if (fund != null)
                        values[index(fund, gain.isNegative())] = gain.multiplyAndRound(element.getWeight()).getAmount();
                }
                else
                {
                    var full = amounts.get(element.getTrade());
                    for (int i = 0; i < full.length; i++)
                        values[i] = Money.of(currency, full[i]).multiplyAndRound(element.getWeight()).getAmount();
                }
                amounts.put(row, values);
                var subtotal = amounts.get(header);
                for (int i = 0; i < values.length; i++)
                    subtotal[i] += values[i];
            }
        }
    }

    private static int index(Fund fund, boolean loss)
    {
        return fund.ordinal() * 2 + (loss ? 1 : 0);
    }

    public Money value(Object row, Fund fund, boolean loss)
    {
        var values = amounts.get(row);
        if (values == null)
            return null;
        long amount = values[index(fund, loss)];
        return amount == 0 && !(row instanceof TradeElement e && !e.isTrade()) ? null : Money.of(currency, amount);
    }
}
