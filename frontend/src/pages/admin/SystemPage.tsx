import { useStatistics } from '../../api/hooks';
import { DailyVolumeChart } from '../../components/charts';
import { Card, PageHeader, QueryView, StatTile } from '../../components/ui';
import { formatMoney } from '../../lib/format';

export function SystemPage() {
  const statistics = useStatistics();
  return (
    <>
      <PageHeader title="System" />
      <QueryView query={statistics}>
        {(data) => <>
          <div className="mb-6 grid grid-cols-2 gap-4 lg:grid-cols-3">
            <StatTile label="Customer funds" value={formatMoney(data.customerFunds)} />
            <StatTile label="Active accounts" value={data.activeAccounts} note={`${data.frozenAccounts} frozen`} />
            <StatTile label="Users" value={data.users} />
            <StatTile label="Flags waiting for review" value={data.openFlags} />
            <StatTile label="Events waiting for Kafka" value={data.pendingEvents} note="Normally zero" />
          </div>
          <Card title="Transactions in the last 14 days"><DailyVolumeChart days={data.dailyVolumes} /></Card>
        </>}
      </QueryView>
    </>
  );
}
