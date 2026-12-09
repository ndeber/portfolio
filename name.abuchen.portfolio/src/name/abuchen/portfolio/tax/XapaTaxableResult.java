package name.abuchen.portfolio.tax;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import name.abuchen.portfolio.Messages;
import name.abuchen.portfolio.model.Classification;
import name.abuchen.portfolio.model.Client;
import name.abuchen.portfolio.model.Security;
import name.abuchen.portfolio.money.Money;
import name.abuchen.portfolio.snapshot.ClientPerformanceSnapshot;
import name.abuchen.portfolio.snapshot.ClientPerformanceSnapshot.Category;
import name.abuchen.portfolio.snapshot.ClientPerformanceSnapshot.CategoryType;
import name.abuchen.portfolio.snapshot.ClientPerformanceSnapshot.Position;
import name.abuchen.portfolio.snapshot.filter.ReadOnlyClient;

/** XAPA's reporting rules applied to the signed contributions of one performance snapshot. */
@SuppressWarnings("nls")
public final class XapaTaxableResult
{
    public enum Basis
    {
        ACCOUNTING, TAXABLE
    }

    public enum Rule
    {
        INCLUDE, LOSSES_ONLY, EXCLUDE
    }

    /** Rules for new types belong to the client file and survive a category rename. */
    public record AssetType(String id, String label)
    {
        private String property()
        {
            return "fork.xapa.taxable-result.rule." + id;
        }

        public Optional<Rule> getRule(Client client)
        {
            var stored = client.getProperty(property());
            for (var rule : Rule.values())
                if (rule.name().equals(stored))
                    return Optional.of(rule);
            return Optional.empty();
        }

        public void setRule(Client client, Rule rule)
        {
            client.setProperty(property(), rule.name());
        }
    }

    private record Allocation(AssetType type, int weight)
    {
    }

    private static final AssetType UNCLASSIFIED = new AssetType("unclassified", Messages.LabelWithoutClassification);

    private final Basis basis;
    private final Map<Category, Money> categories = new HashMap<>();
    private final Map<Position, Money> positions = new HashMap<>();
    private final Set<AssetType> configurableTypes = new HashSet<>();

    public XapaTaxableResult(ClientPerformanceSnapshot snapshot)
    {
        this(snapshot, Basis.ACCOUNTING);
    }

    public XapaTaxableResult(ClientPerformanceSnapshot snapshot, Basis basis)
    {
        this.basis = basis;
        var client = ReadOnlyClient.unwrap(snapshot.getClient());
        var allocations = allocations(client);
        var zero = Money.of(snapshot.getValue(CategoryType.FINAL_VALUE).getCurrencyCode(), 0);
        var total = zero;
        boolean complete = true;

        for (var type : CategoryType.values())
        {
            if (type == CategoryType.FINAL_VALUE)
                continue;

            var category = snapshot.getCategoryByType(type);
            var subtotal = zero;
            boolean resolved = true;
            for (var position : category.getPositions())
            {
                var value = position.getValue();
                var contribution = switch (type)
                {
                    case CAPITAL_GAINS -> unrealizedGain(client, value, allocations.getOrDefault(position.getSecurity(), List.of()));
                    case REALIZED_CAPITAL_GAINS, EARNINGS, CURRENCY_GAINS -> value;
                    case FEES -> zero.subtract(value);
                    case TAXES, TRANSFERS, INITIAL_VALUE, FINAL_VALUE -> zero;
                };
                if (contribution == null)
                {
                    resolved = false;
                    continue;
                }
                positions.put(position, contribution);
                subtotal = subtotal.add(contribution);
            }
            if (resolved)
            {
                categories.put(category, subtotal);
                total = total.add(subtotal);
            }
            else
                complete = false;
        }
        if (complete)
            categories.put(snapshot.getCategoryByType(CategoryType.FINAL_VALUE), total);
    }

    public Optional<Money> getValue(Category category)
    {
        return Optional.ofNullable(categories.get(category));
    }

    public Optional<Money> getValue(Position position)
    {
        return Optional.ofNullable(positions.get(position));
    }

    public List<AssetType> getConfigurableTypes()
    {
        return configurableTypes.stream().sorted(Comparator.comparing(AssetType::label).thenComparing(AssetType::id)).toList();
    }

    private static Map<Security, List<Allocation>> allocations(Client client)
    {
        var bySecurity = new HashMap<Security, List<Allocation>>();
        var taxonomy = client.getTaxonomies().stream()
                        .filter(t -> "Type d'actif".equalsIgnoreCase(t.getName().replace('’', '\''))).findFirst();
        if (taxonomy.isEmpty())
            return bySecurity;

        for (var category : taxonomy.get().getAllClassifications())
        {
            var type = new AssetType(category.getId(), category.getName());
            for (var assignment : category.getAssignments())
                if (assignment.getWeight() > 0 && assignment.getInvestmentVehicle() instanceof Security security)
                    bySecurity.computeIfAbsent(security, key -> new ArrayList<>()).add(new Allocation(type, assignment.getWeight()));
        }
        return bySecurity;
    }

    private Money unrealizedGain(Client client, Money value, List<Allocation> allocations)
    {
        if (value.isZero())
            return value;
        int remaining = Classification.ONE_HUNDRED_PERCENT;
        int included = 0;
        boolean resolved = true;
        for (var allocation : allocations)
        {
            remaining -= allocation.weight();
            var rule = ruleFor(client, allocation.type());
            if (rule.isEmpty())
                resolved = false;
            else if (applies(rule.get(), value))
                included += allocation.weight();
        }
        if (remaining > 0)
        {
            var rule = ruleFor(client, UNCLASSIFIED);
            if (rule.isEmpty())
                resolved = false;
            else if (applies(rule.get(), value))
                included += remaining;
        }
        if (!resolved || remaining < 0)
            return null;
        if (included == Classification.ONE_HUNDRED_PERCENT)
            return value;
        long cents = BigDecimal.valueOf(value.getAmount()).multiply(BigDecimal.valueOf(included))
                        .divide(Classification.ONE_HUNDRED_PERCENT_BD, 0, RoundingMode.HALF_UP).longValueExact();
        return Money.of(value.getCurrencyCode(), cents);
    }

    private static boolean applies(Rule rule, Money value)
    {
        return rule == Rule.INCLUDE || (rule == Rule.LOSSES_ONLY && value.isNegative());
    }

    private Optional<Rule> ruleFor(Client client, AssetType type)
    {
        return switch (type.label().strip().toLowerCase(Locale.ROOT))
        {
            case "fcpi juridique", "fcpi juridiques", "opcvm", "etf", "obligation", "obligations", "action", "actions",
                            "devise / monétaire", "matière négociée en bourse (etc/etn)", "cryptoactif", "matières premières"
                            -> Optional.of(Rule.INCLUDE);
            case "fcpi fiscal", "fcpi fiscaux" -> Optional.of(basis == Basis.TAXABLE ? Rule.EXCLUDE : Rule.LOSSES_ONLY);
            default -> {
                configurableTypes.add(type);
                yield type.getRule(client);
            }
        };
    }
}
