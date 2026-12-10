package name.abuchen.portfolio.ui.views.dashboard;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Predicate;

import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import name.abuchen.portfolio.model.Dashboard.Widget;
import name.abuchen.portfolio.money.CurrencyConverter;
import name.abuchen.portfolio.money.Money;
import name.abuchen.portfolio.money.Values;
import name.abuchen.portfolio.snapshot.trades.Trade;
import name.abuchen.portfolio.snapshot.trades.TradeGrouping;
import name.abuchen.portfolio.ui.Messages;
import name.abuchen.portfolio.ui.views.trades.TradeDetailsView;
import name.abuchen.portfolio.util.Interval;
import name.abuchen.portfolio.util.TextUtil;

public final class TradePeriodTotalsWidget extends AbstractTradesWidget
{
    private Label realizedGains;
    private Label realizedLosses;
    private Label realizedNet;
    private Label openGains;
    private Label openLosses;

    public TradePeriodTotalsWidget(Widget widget, DashboardData data)
    {
        super(widget, data);
    }

    @Override
    protected Predicate<Trade> getFilter(Interval interval)
    {
        return trade -> trade.isOpenOrClosedDuring(interval);
    }

    @Override
    protected TradeGrouping tradeGrouping()
    {
        return TradeDetailsView.determineGrouping(null, part.getPreferenceStore());
    }

    @Override
    protected boolean useSecurityCurrency()
    {
        return TradeDetailsView.usesSecurityCurrency(part.getPreferenceStore());
    }

    @Override
    protected void createIndicator(Composite container)
    {
        var grid = new Composite(container, SWT.NONE);
        grid.setBackgroundMode(SWT.INHERIT_FORCE);
        grid.setBackground(container.getBackground());
        GridLayoutFactory.fillDefaults().numColumns(4).spacing(10, 4).applyTo(grid);
        GridDataFactory.fillDefaults().grab(true, false).applyTo(grid);

        cell(grid, "", SWT.LEFT); //$NON-NLS-1$
        cell(grid, Messages.LabelTradeProfits, SWT.RIGHT);
        cell(grid, Messages.LabelTradeLosses, SWT.RIGHT);
        cell(grid, Messages.ColumnTotal, SWT.RIGHT);
        cell(grid, Messages.ColumnRealizedCapitalGains, SWT.LEFT);
        realizedGains = cell(grid, "", SWT.RIGHT); //$NON-NLS-1$
        realizedLosses = cell(grid, "", SWT.RIGHT); //$NON-NLS-1$
        realizedNet = cell(grid, "", SWT.RIGHT); //$NON-NLS-1$
        cell(grid, Messages.ColumnUnrealizedCapitalGains, SWT.LEFT);
        openGains = cell(grid, "", SWT.RIGHT); //$NON-NLS-1$
        openLosses = cell(grid, "", SWT.RIGHT); //$NON-NLS-1$
    }

    private static Label cell(Composite grid, String text, int alignment)
    {
        var label = new Label(grid, alignment);
        label.setText(text);
        GridDataFactory.fillDefaults().applyTo(label);
        return label;
    }

    record Totals(long realizedGains, long realizedLosses, long openGains, long openLosses)
    {
        static Totals from(List<Trade> trades, CurrencyConverter converter)
        {
            long gains = 0, losses = 0, openGains = 0, openLosses = 0;
            var today = LocalDate.now();
            for (var trade : trades)
            {
                var closingDate = trade.getEnd();
                var rate = converter.at(closingDate.map(d -> d.toLocalDate()).orElse(today));
                long amount = trade.getProfitLoss().with(rate).getAmount();
                if (closingDate.isPresent())
                {
                    gains += Math.max(amount, 0);
                    losses += Math.min(amount, 0);
                }
                else
                {
                    openGains += Math.max(amount, 0);
                    openLosses += Math.min(amount, 0);
                }
            }
            return new Totals(gains, losses, openGains, openLosses);
        }
    }

    @Override
    public void update(TradeDetailsView.Input input)
    {
        title.setText(TextUtil.tooltip(getWidget().getLabel()));
        var totals = Totals.from(input.getTrades(), getDashboardData().getCurrencyConverter());
        realizedGains.setText(format(totals.realizedGains()));
        realizedLosses.setText(format(totals.realizedLosses()));
        realizedNet.setText(format(totals.realizedGains() + totals.realizedLosses()));
        openGains.setText(format(totals.openGains()));
        openLosses.setText(format(totals.openLosses()));
        realizedNet.getParent().requestLayout();
    }

    private String format(long amount)
    {
        return Values.Money.format(Money.of(getClient().getBaseCurrency(), amount));
    }
}
