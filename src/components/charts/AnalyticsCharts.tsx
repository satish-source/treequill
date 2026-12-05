import { useEffect, useRef } from 'react';
import Chart from 'chart.js/auto';

export interface UserAnalyticsData {
  totalTrees: number;
  totalRecords: number;
  uniqueSpecies: number;
  estimatedAnnualCo2KgLow: number;
  estimatedAnnualCo2KgHigh: number;
  checkedSurvivalRate: number | null;
  bySpecies: Array<{ name: string; trees: number }>;
  byPurpose: Array<{ name: string; trees: number }>;
  byCondition: Array<{ name: string; trees: number }>;
  monthlyTimeline: Array<{ month: string; trees: number }>;
}

const CHART_PALETTE = ['#163020', '#2E6F40', '#52B788', '#9C5A3C', '#74C69D', '#B8A69F', '#40916C'];

function formatEnumLabel(raw: string): string {
  return raw
    .split('_')
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ');
}

export function AnalyticsCharts({ data }: { data: UserAnalyticsData | null }) {
  const speciesCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const purposeCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const timelineCanvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    if (!data) return;
    const instances: Chart[] = [];

    if (speciesCanvasRef.current && data.bySpecies.length > 0) {
      instances.push(
        new Chart(speciesCanvasRef.current, {
          type: 'bar',
          data: {
            labels: data.bySpecies.slice(0, 8).map((s) => s.name),
            datasets: [
              {
                label: 'Trees planted',
                data: data.bySpecies.slice(0, 8).map((s) => s.trees),
                backgroundColor: '#2E6F40',
                borderRadius: 6
              }
            ]
          },
          options: {
            indexAxis: 'y',
            responsive: true,
            maintainAspectRatio: false,
            plugins: { legend: { display: false } }
          }
        })
      );
    }

    if (purposeCanvasRef.current && data.byPurpose.length > 0) {
      instances.push(
        new Chart(purposeCanvasRef.current, {
          type: 'doughnut',
          data: {
            labels: data.byPurpose.map((p) => formatEnumLabel(p.name)),
            datasets: [
              {
                data: data.byPurpose.map((p) => p.trees),
                backgroundColor: CHART_PALETTE
              }
            ]
          },
          options: {
            responsive: true,
            maintainAspectRatio: false,
            plugins: { legend: { position: 'bottom' } }
          }
        })
      );
    }

    if (timelineCanvasRef.current && data.monthlyTimeline.length > 0) {
      instances.push(
        new Chart(timelineCanvasRef.current, {
          type: 'line',
          data: {
            labels: data.monthlyTimeline.map((m) => m.month),
            datasets: [
              {
                label: 'Trees per month',
                data: data.monthlyTimeline.map((m) => m.trees),
                borderColor: '#163020',
                backgroundColor: 'rgba(46, 111, 64, 0.15)',
                fill: true,
                tension: 0.25
              }
            ]
          },
          options: {
            responsive: true,
            maintainAspectRatio: false
          }
        })
      );
    }

    return () => {
      instances.forEach((c) => c.destroy());
    };
  }, [data]);

  if (!data || data.totalRecords === 0) {
    return (
      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-8 text-center">
        <p className="font-serif-display text-lg font-semibold">No analytics data yet</p>
        <p className="mt-1 text-sm text-[var(--text-secondary)]">
          Log your first tree planting record to see species distribution, survival rates, and monthly progress.
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-subtle)] p-4 text-sm">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <span className="font-semibold text-[var(--text-primary)]">
              Estimated annual CO2 uptake range: {data.estimatedAnnualCo2KgLow.toLocaleString()} –{' '}
              {data.estimatedAnnualCo2KgHigh.toLocaleString()} kg/year
            </span>
            <span className="ml-2 inline-block rounded bg-[#9C5A3C]/15 px-2 py-0.5 text-xs font-medium text-[#9C5A3C] dark:text-[#d48c6a]">
              Estimate only — not a verified carbon offset
            </span>
          </div>
          <a href="/methodology" className="text-xs font-semibold text-[var(--accent-secondary)] underline">
            Read estimation method
          </a>
        </div>
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-5">
          <h3 className="font-serif-display text-lg font-bold mb-4">Top species planted</h3>
          <div className="h-64">
            <canvas ref={speciesCanvasRef} aria-label="Bar chart of top planted species" />
          </div>
        </div>

        <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-5">
          <h3 className="font-serif-display text-lg font-bold mb-4">Planting purpose</h3>
          <div className="h-64">
            <canvas ref={purposeCanvasRef} aria-label="Doughnut chart of planting purposes" />
          </div>
        </div>
      </div>

      <div className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-5">
        <h3 className="font-serif-display text-lg font-bold mb-4">Monthly planting timeline</h3>
        <div className="h-64">
          <canvas ref={timelineCanvasRef} aria-label="Line chart of monthly planting count" />
        </div>
      </div>

      <details className="rounded-xl border border-[var(--border-color)] bg-[var(--bg-surface)] p-4 text-sm">
        <summary className="cursor-pointer font-semibold text-[var(--text-primary)]">
          Accessible data table view
        </summary>
        <div className="mt-3 overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead>
              <tr className="border-b border-[var(--border-color)] text-[var(--text-secondary)]">
                <th className="py-2 pr-4">Species</th>
                <th className="py-2">Trees recorded</th>
              </tr>
            </thead>
            <tbody>
              {data.bySpecies.map((row) => (
                <tr key={row.name} className="border-b border-[var(--border-color)]/50">
                  <td className="py-2 pr-4 font-medium">{row.name}</td>
                  <td className="py-2">{row.trees.toLocaleString()}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </div>
  );
}
