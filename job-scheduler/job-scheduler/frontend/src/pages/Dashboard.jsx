import React, { useEffect, useState } from 'react';
import client from '../api/client';
import Card from '../components/Card';
import { useTheme } from '../context/ThemeContext';
import { ListChecks, Loader, CheckCircle2, XCircle, Cpu, Clock, AlertTriangle, Inbox } from 'lucide-react';
import { BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer, CartesianGrid, Cell, PieChart, Pie, Legend } from 'recharts';

const STATUS_COLORS = {
  QUEUED: '#64748b',
  SCHEDULED: '#9333ea',
  CLAIMED: '#f59e0b',
  RUNNING: '#3b82f6',
  RETRY_SCHEDULED: '#f97316',
  COMPLETED: '#10b981',
  FAILED: '#ef4444',
  DEAD_LETTER: '#e11d48',
};

export default function Dashboard() {
  const [metrics, setMetrics] = useState(null);
  const [error, setError] = useState('');
  const [lastUpdated, setLastUpdated] = useState(null);
  const { dark } = useTheme();

  // Dark-aware chart colors
  const gridColor = dark ? '#1e293b' : '#f1f5f9';
  const tickColor = dark ? '#64748b' : '#94a3b8';
  const tooltipBg = dark ? '#111827' : '#ffffff';
  const tooltipBorder = dark ? '#374151' : '#e2e8f0';
  const tooltipText = dark ? '#e5e7eb' : '#1f2937';
  const cursorFill = dark ? 'rgba(255,255,255,0.05)' : '#f8fafc';
  const legendColor = dark ? '#94a3b8' : '#64748b';

  useEffect(() => {
    let interval;
    const fetchMetrics = async () => {
      try {
        const { data } = await client.get('/metrics');
        setMetrics(data);
        setLastUpdated(new Date());
        setError('');
      } catch (err) {
        setError('Failed to load metrics');
      }
    };
    fetchMetrics();
    interval = setInterval(fetchMetrics, 5000);
    return () => clearInterval(interval);
  }, []);

  const SHORT_LABELS = {
    QUEUED: 'Queued',
    SCHEDULED: 'Scheduled',
    CLAIMED: 'Claimed',
    RUNNING: 'Running',
    RETRY_SCHEDULED: 'Retrying',
    COMPLETED: 'Completed',
    DEAD_LETTER: 'Dead Letter',
  };

  const chartData = metrics
    ? Object.entries(metrics.jobsByStatus).map(([status, count]) => ({
        status,
        label: SHORT_LABELS[status] || status,
        count,
      }))
    : [];

  const pieData = metrics
    ? Object.entries(metrics.jobsByStatus)
        .filter(([, count]) => count > 0)
        .map(([status, count]) => ({ name: status, value: count }))
    : [];

  return (
    <div>
      <div className="flex items-center justify-between mb-6">
        <div>
          <h1 className="text-2xl font-semibold text-gray-900 dark:text-gray-100">Dashboard</h1>
          <p className="text-sm text-gray-500 dark:text-gray-400">Live overview of your job scheduler platform.</p>
        </div>
        {lastUpdated && (
          <div className="flex items-center gap-2 text-xs text-gray-400 dark:text-gray-500">
            <span className="relative flex h-2.5 w-2.5">
              <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75"></span>
              <span className="relative inline-flex rounded-full h-2.5 w-2.5 bg-emerald-500"></span>
            </span>
            Live · updated {lastUpdated.toLocaleTimeString()}
          </div>
        )}
      </div>

      {error && <div className="text-sm text-red-600 bg-red-50 dark:bg-red-900/30 dark:text-red-400 rounded-lg p-3 mb-4">{error}</div>}

      {metrics && (
        <>
          {/* Row 1: Volume metrics */}
          <div className="grid grid-cols-2 md:grid-cols-4 gap-4 mb-4">
            <Card title="Total Jobs" value={metrics.totalJobs} icon={ListChecks} accent="text-indigo-600" />
            <Card title="Queued" value={metrics.queuedJobs || 0} icon={Inbox} accent="text-blue-600" />
            <Card title="Scheduled" value={metrics.scheduledJobs || 0} icon={Clock} accent="text-purple-600" />
            <Card title="Running" value={metrics.runningJobs} icon={Loader} accent="text-blue-600" />
          </div>

          {/* Row 2: Outcome metrics */}
          <div className="grid grid-cols-2 md:grid-cols-4 gap-4 mb-8">
            <Card title="Completed" value={metrics.completedJobs} icon={CheckCircle2} accent="text-emerald-600" />
            <Card title="Retrying" value={metrics.retryScheduledJobs || 0} icon={XCircle} accent="text-red-600" />
            <Card title="Dead Letter" value={metrics.deadLetterJobs} icon={AlertTriangle} accent="text-rose-600" />
            <Card title="Active Workers" value={metrics.activeWorkers} icon={Cpu} accent="text-amber-600" />
          </div>

          {/* Charts row */}
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            {/* Bar chart – takes 2/3 */}
            <div className="lg:col-span-2 bg-white dark:bg-gray-900 rounded-xl shadow-sm border border-gray-100 dark:border-gray-800 p-6">
              <h2 className="text-sm font-semibold text-gray-700 dark:text-gray-300 mb-4">Jobs by Status</h2>
              <ResponsiveContainer width="100%" height={300}>
                <BarChart data={chartData} barCategoryGap="15%">
                  <CartesianGrid strokeDasharray="3 3" vertical={false} stroke={gridColor} />
                  <XAxis
                    dataKey="label"
                    tick={{ fontSize: 11, fill: tickColor }}
                    axisLine={false}
                    tickLine={false}
                    interval={0}
                  />
                  <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: tickColor }} axisLine={false} tickLine={false} />
                  <Tooltip
                    contentStyle={{ borderRadius: 10, border: `1px solid ${tooltipBorder}`, fontSize: 13, backgroundColor: tooltipBg }}
                    labelStyle={{ color: tooltipText, fontWeight: 600, marginBottom: 4 }}
                    itemStyle={{ color: tooltipText }}
                    cursor={{ fill: cursorFill }}
                    labelFormatter={(label) => label}
                  />
                  <Bar dataKey="count" radius={[6, 6, 0, 0]} animationDuration={800}>
                    {chartData.map((entry) => (
                      <Cell key={entry.status} fill={STATUS_COLORS[entry.status] || '#4f46e5'} />
                    ))}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>

            {/* Pie chart – takes 1/3 */}
            <div className="bg-white dark:bg-gray-900 rounded-xl shadow-sm border border-gray-100 dark:border-gray-800 p-6">
              <h2 className="text-sm font-semibold text-gray-700 dark:text-gray-300 mb-4">Distribution</h2>
              {pieData.length > 0 ? (
                <ResponsiveContainer width="100%" height={300}>
                  <PieChart>
                    <Pie
                      data={pieData}
                      cx="50%"
                      cy="45%"
                      innerRadius={55}
                      outerRadius={90}
                      paddingAngle={3}
                      dataKey="value"
                      animationDuration={800}
                      stroke="none"
                    >
                      {pieData.map((entry) => (
                        <Cell key={entry.name} fill={STATUS_COLORS[entry.name] || '#94a3b8'} />
                      ))}
                    </Pie>
                    <Tooltip
                      contentStyle={{ borderRadius: 10, border: `1px solid ${tooltipBorder}`, fontSize: 13, backgroundColor: tooltipBg }}
                      labelStyle={{ color: tooltipText, fontWeight: 600 }}
                      itemStyle={{ color: tooltipText }}
                    />
                    <Legend
                      iconType="circle"
                      iconSize={8}
                      wrapperStyle={{ fontSize: 11, color: legendColor }}
                    />
                  </PieChart>
                </ResponsiveContainer>
              ) : (
                <div className="flex items-center justify-center h-[300px] text-sm text-gray-300">
                  No jobs yet
                </div>
              )}
            </div>
          </div>
        </>
      )}
    </div>
  );
}
