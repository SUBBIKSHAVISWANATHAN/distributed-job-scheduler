import React from 'react';

const BG_MAP = {
  'text-brand-600':   'bg-indigo-50',
  'text-purple-600':  'bg-purple-50',
  'text-blue-600':    'bg-blue-50',
  'text-emerald-600': 'bg-emerald-50',
  'text-red-600':     'bg-red-50',
  'text-rose-600':    'bg-rose-50',
  'text-indigo-600':  'bg-indigo-50',
  'text-amber-600':   'bg-amber-50',
};

const RING_MAP = {
  'text-brand-600':   'hover:ring-indigo-200',
  'text-purple-600':  'hover:ring-purple-200',
  'text-blue-600':    'hover:ring-blue-200',
  'text-emerald-600': 'hover:ring-emerald-200',
  'text-red-600':     'hover:ring-red-200',
  'text-rose-600':    'hover:ring-rose-200',
  'text-indigo-600':  'hover:ring-indigo-200',
  'text-amber-600':   'hover:ring-amber-200',
};

export default function Card({ title, value, icon: Icon, accent = 'text-brand-600' }) {
  const iconBg = BG_MAP[accent] || 'bg-gray-50';
  const ring = RING_MAP[accent] || 'hover:ring-gray-200';
  const isActive = typeof value === 'number' && value > 0;

  return (
    <div className={`bg-white dark:bg-gray-900 rounded-xl shadow-sm border border-gray-100 dark:border-gray-800
                      p-5 min-w-0 transition-all duration-200 hover:shadow-md hover:scale-[1.02]
                      ring-2 ring-transparent ${ring} cursor-default group`}>
      <div className="flex items-start gap-4">
        {Icon && (
          <div className={`w-12 h-12 rounded-xl ${iconBg} dark:bg-gray-800 flex items-center justify-center shrink-0
                           transition-transform duration-300 group-hover:rotate-6`}>
            <Icon className={`w-5.5 h-5.5 ${accent} ${isActive ? 'animate-pulse' : ''}`}
                  strokeWidth={2.2} />
          </div>
        )}
        <div className="min-w-0 flex-1">
          <p className="text-[11px] font-semibold text-gray-400 dark:text-gray-500 uppercase tracking-wider truncate">
            {title}
          </p>
          <p className={`text-2xl font-semibold mt-1 tabular-nums tracking-tight ${accent}`}>
            {typeof value === 'number' ? value.toLocaleString() : value}
          </p>
        </div>
      </div>
    </div>
  );
}
