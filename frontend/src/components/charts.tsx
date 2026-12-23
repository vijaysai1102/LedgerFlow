import type { ReactNode } from 'react';
import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import type { SpendingReport, SystemStatistics } from '../api/types';
import { formatCompactMoney, formatDay, formatMoney, formatMonth, humanize } from '../lib/format';
import { DataTable, type Column } from './ui';

const SERIES_1 = 'var(--color-series-1)';
const SERIES_2 = 'var(--color-series-2)';
const AXIS = { tickLine: false, axisLine: false, tick: { fontSize: 12, fill: 'var(--color-muted)' } } as const;
const MAXIMUM_BAR_SIZE = 24;
const ROUNDED_TOP: [number, number, number, number] = [4, 4, 0, 0];
const ROUNDED_RIGHT: [number, number, number, number] = [0, 4, 4, 0];
const TOOLTIP_STYLE = { borderRadius: 6, borderColor: 'var(--color-line)', fontSize: 13, color: 'var(--color-ink)' };
const TOOLTIP_ITEM_STYLE = { color: 'var(--color-ink)' };
const CURSOR = { fill: 'var(--color-canvas)' };

const legendText = (value: string) => <span className="text-sm text-muted">{value}</span>;

/** Every chart carries its numbers as a table too, for screen readers and for exact values. */
function ChartFrame<T>({ label, height, children, columns, rows, rowKey }: {
  label: string; height: number; children: ReactNode; columns: Column<T>[]; rows: T[]; rowKey: (row: T) => string;
}) {
  return (
    <figure>
      <div role="img" aria-label={`${label}. The same data is available as a table below.`} style={{ height }}>
        <ResponsiveContainer width="100%" height="100%">{children}</ResponsiveContainer>
      </div>
      <details className="mt-3 text-sm">
        <summary className="cursor-pointer text-muted">View as table</summary>
        <DataTable caption={label} columns={columns} rows={rows} rowKey={rowKey} emptyTitle="No data" />
      </details>
    </figure>
  );
}

export function CashFlowChart({ flows }: { flows: SpendingReport['monthlyFlows'] }) {
  const data = flows.map((flow) => ({
    month: formatMonth(flow.month), incoming: Number(flow.incoming), outgoing: Number(flow.outgoing),
  }));
  return (
    <ChartFrame label="Money in and out per month" height={280} rows={flows} rowKey={(flow) => flow.month}
      columns={[
        { header: 'Month', cell: (flow) => formatMonth(flow.month) },
        { header: 'Money in', cell: (flow) => formatMoney(flow.incoming), align: 'right' },
        { header: 'Money out', cell: (flow) => formatMoney(flow.outgoing), align: 'right' },
      ]}>
      <BarChart data={data} barGap={2} margin={{ top: 8, right: 0, bottom: 0, left: 0 }}>
        <CartesianGrid vertical={false} stroke="var(--color-line)" />
        <XAxis dataKey="month" {...AXIS} />
        <YAxis {...AXIS} width={56} tickFormatter={formatCompactMoney} />
        <Tooltip contentStyle={TOOLTIP_STYLE} itemStyle={TOOLTIP_ITEM_STYLE} cursor={CURSOR}
          formatter={(value) => formatMoney(String(value))} />
        <Legend formatter={legendText} iconType="circle" iconSize={9} />
        <Bar dataKey="incoming" name="Money in" fill={SERIES_1} radius={ROUNDED_TOP} maxBarSize={MAXIMUM_BAR_SIZE} />
        <Bar dataKey="outgoing" name="Money out" fill={SERIES_2} radius={ROUNDED_TOP} maxBarSize={MAXIMUM_BAR_SIZE} />
      </BarChart>
    </ChartFrame>
  );
}

const CATEGORY_ROW_HEIGHT = 38;
const CHART_PADDING = 40;

export function CategoryChart({ categories }: { categories: SpendingReport['categories'] }) {
  const data = categories.map((item) => ({ category: humanize(item.category), amount: Number(item.amount) }));
  return (
    <ChartFrame label="Spending by category" height={categories.length * CATEGORY_ROW_HEIGHT + CHART_PADDING}
      rows={categories} rowKey={(item) => item.category}
      columns={[
        { header: 'Category', cell: (item) => humanize(item.category) },
        { header: 'Payments', cell: (item) => item.transactions, align: 'right' },
        { header: 'Total', cell: (item) => formatMoney(item.amount), align: 'right' },
      ]}>
      <BarChart data={data} layout="vertical" margin={{ top: 0, right: 16, bottom: 0, left: 0 }}>
        <CartesianGrid horizontal={false} stroke="var(--color-line)" />
        <XAxis type="number" {...AXIS} tickFormatter={formatCompactMoney} />
        <YAxis type="category" dataKey="category" {...AXIS} width={104} />
        <Tooltip contentStyle={TOOLTIP_STYLE} itemStyle={TOOLTIP_ITEM_STYLE} cursor={CURSOR}
          formatter={(value) => formatMoney(String(value))} />
        <Bar dataKey="amount" name="Spent" fill={SERIES_1} radius={ROUNDED_RIGHT} maxBarSize={18} />
      </BarChart>
    </ChartFrame>
  );
}

export function DailyVolumeChart({ days }: { days: SystemStatistics['dailyVolumes'] }) {
  const data = days.map((day) => ({ ...day, label: formatDay(day.date) }));
  return (
    <ChartFrame label="Transactions per day" height={260} rows={days} rowKey={(day) => day.date}
      columns={[
        { header: 'Day (UTC)', cell: (day) => formatDay(day.date) },
        { header: 'Completed', cell: (day) => day.completed, align: 'right' },
        { header: 'Rejected', cell: (day) => day.rejected, align: 'right' },
        { header: 'Completed amount', cell: (day) => formatMoney(day.completedAmount), align: 'right' },
      ]}>
      <BarChart data={data} barGap={2} margin={{ top: 8, right: 0, bottom: 0, left: 0 }}>
        <CartesianGrid vertical={false} stroke="var(--color-line)" />
        <XAxis dataKey="label" {...AXIS} />
        <YAxis {...AXIS} width={40} allowDecimals={false} />
        <Tooltip contentStyle={TOOLTIP_STYLE} itemStyle={TOOLTIP_ITEM_STYLE} cursor={CURSOR} />
        <Legend formatter={legendText} iconType="circle" iconSize={9} />
        <Bar dataKey="completed" name="Completed" fill={SERIES_1} radius={ROUNDED_TOP} maxBarSize={MAXIMUM_BAR_SIZE} />
        <Bar dataKey="rejected" name="Rejected" fill={SERIES_2} radius={ROUNDED_TOP} maxBarSize={MAXIMUM_BAR_SIZE} />
      </BarChart>
    </ChartFrame>
  );
}
