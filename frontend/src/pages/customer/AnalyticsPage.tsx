import { useState } from 'react';
import { useSpending } from '../../api/hooks';
import { CashFlowChart, CategoryChart } from '../../components/charts';
import { Card, EmptyState, PageHeader, QueryView, SelectField, StatTile } from '../../components/ui';
import { formatMoney, humanize, sumMoney } from '../../lib/format';

const PERIODS = [3, 6, 12];

export function AnalyticsPage() {
  const [months, setMonths] = useState(6);
  const report = useSpending(months);
  return (
    <>
      <PageHeader title="Spending" description="Transfers between your own accounts and reversed payments are left out." actions={
        <SelectField label="Period" value={months} onChange={(event) => setMonths(Number(event.target.value))}>
          {PERIODS.map((period) => <option key={period} value={period}>Last {period} months</option>)}
        </SelectField>} />
      <QueryView query={report}>
        {({ monthlyFlows, categories }) => {
          const topCategory = categories[0];
          return (
            <>
              <div className="mb-6 grid gap-4 sm:grid-cols-3">
                <StatTile label="Money in" value={formatMoney(sumMoney(monthlyFlows.map((flow) => flow.incoming)))} />
                <StatTile label="Money out" value={formatMoney(sumMoney(monthlyFlows.map((flow) => flow.outgoing)))} />
                <StatTile label="Largest category" value={topCategory ? humanize(topCategory.category) : 'None'} note={topCategory && formatMoney(topCategory.amount)} />
              </div>
              <div className="grid gap-6 xl:grid-cols-2">
                <Card title="Money in and out"><CashFlowChart flows={monthlyFlows} /></Card>
                <Card title="By category">
                  {categories.length === 0 ? <EmptyState title="No spending in this period" /> : <CategoryChart categories={categories} />}
                </Card>
              </div>
            </>
          );
        }}
      </QueryView>
    </>
  );
}
