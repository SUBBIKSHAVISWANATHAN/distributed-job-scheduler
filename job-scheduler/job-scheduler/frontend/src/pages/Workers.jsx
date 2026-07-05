import React, { useEffect, useState } from 'react';
import client from '../api/client';
import StatusBadge from '../components/StatusBadge';
import { Cpu } from 'lucide-react';

export default function Workers() {
  const [workers, setWorkers] = useState([]);
  const [error, setError] = useState('');

  useEffect(() => {
    const load = async () => {
      try {
        const { data } = await client.get('/workers');
        setWorkers(data);
      } catch (err) {
        setError('Failed to load workers');
      }
    };
    load();
    const interval = setInterval(load, 5000);
    return () => clearInterval(interval);
  }, []);

  return (
    <div>
      <h1 className="text-2xl font-semibold text-gray-900 dark:text-gray-100 mb-1">Workers</h1>
      <p className="text-sm text-gray-500 dark:text-gray-400 mb-6">Background workers polling and executing jobs, live heartbeat every 5s.</p>

      {error && <div className="text-sm text-red-600 bg-red-50 dark:bg-red-900/30 dark:text-red-400 rounded-lg p-3 mb-4">{error}</div>}

      {workers.length === 0 ? (
        <div className="text-center py-16 text-gray-400">
          <Cpu className="w-10 h-10 mx-auto mb-3" />
          <p>No workers have reported in yet.</p>
        </div>
      ) : (
        <div className="bg-white dark:bg-gray-900 rounded-xl shadow-sm border border-gray-100 dark:border-gray-800 overflow-hidden">
          <table className="w-full text-sm">
            <thead className="bg-gray-50 dark:bg-gray-800 text-gray-500 dark:text-gray-400 text-xs uppercase">
              <tr>
                <th className="text-left px-4 py-3">Name</th>
                <th className="text-left px-4 py-3">Status</th>
                <th className="text-left px-4 py-3">Last Seen</th>
              </tr>
            </thead>
            <tbody>
              {workers.map((worker) => (
                <tr key={worker.id} className="border-t border-gray-100 dark:border-gray-800">
                  <td className="px-4 py-3 font-medium text-gray-900 dark:text-gray-100">{worker.name}</td>
                  <td className="px-4 py-3"><StatusBadge status={worker.status} /></td>
                  <td className="px-4 py-3 text-gray-600 dark:text-gray-400">
                    {worker.lastSeen ? new Date(worker.lastSeen).toLocaleString() : 'Never'}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
