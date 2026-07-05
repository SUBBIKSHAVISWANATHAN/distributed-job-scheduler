import React, { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import client from '../api/client';
import StatusBadge from '../components/StatusBadge';
import { Plus, Trash2, Pencil, Pause, Play, ListOrdered } from 'lucide-react';

const RETRY_STRATEGIES = ['FIXED_DELAY', 'LINEAR_BACKOFF', 'EXPONENTIAL_BACKOFF'];

const emptyForm = {
  name: '', priority: 0, concurrencyLimit: 1, retryCount: 3,
  retryStrategy: 'FIXED_DELAY', retryDelayMs: 5000,
};

export default function Queues() {
  const { projectId } = useParams();
  const [queues, setQueues] = useState([]);
  const [loading, setLoading] = useState(true);
  const [showForm, setShowForm] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [form, setForm] = useState(emptyForm);
  const [error, setError] = useState('');

  const load = async () => {
    setLoading(true);
    try {
      const { data } = await client.get(`/projects/${projectId}/queues`);
      setQueues(data.content || []);
    } catch (err) {
      setError('Failed to load queues');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { load(); }, [projectId]);

  const resetForm = () => {
    setShowForm(false);
    setEditingId(null);
    setForm(emptyForm);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    const payload = {
      ...form,
      priority: Number(form.priority),
      concurrencyLimit: Number(form.concurrencyLimit),
      retryCount: Number(form.retryCount),
      retryDelayMs: Number(form.retryDelayMs),
    };
    try {
      if (editingId) {
        await client.put(`/projects/${projectId}/queues/${editingId}`, payload);
      } else {
        await client.post(`/projects/${projectId}/queues`, payload);
      }
      resetForm();
      load();
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to save queue');
    }
  };

  const handleEdit = (queue) => {
    setEditingId(queue.id);
    setForm({
      name: queue.name,
      priority: queue.priority,
      concurrencyLimit: queue.concurrencyLimit,
      retryCount: queue.retryCount,
      retryStrategy: queue.retryStrategy,
      retryDelayMs: queue.retryDelayMs,
    });
    setShowForm(true);
  };

  const handleDelete = async (id) => {
    if (!window.confirm('Delete this queue and all its jobs?')) return;
    await client.delete(`/projects/${projectId}/queues/${id}`);
    load();
  };

  const togglePause = async (queue) => {
    const action = queue.paused ? 'resume' : 'pause';
    await client.post(`/projects/${projectId}/queues/${queue.id}/${action}`);
    load();
  };

  return (
    <div>
      <div className="flex items-center justify-between mb-6">
        <div>
          <h1 className="text-2xl font-semibold text-gray-900 dark:text-gray-100">Queues</h1>
          <p className="text-sm text-gray-500 dark:text-gray-400">Configure concurrency and retry behavior per queue.</p>
        </div>
        <button
          onClick={() => { resetForm(); setShowForm(true); }}
          className="flex items-center gap-2 bg-brand-600 hover:bg-brand-700 text-white rounded-lg px-4 py-2 text-sm font-medium"
        >
          <Plus className="w-4 h-4" /> New Queue
        </button>
      </div>

      {error && <div className="text-sm text-red-600 bg-red-50 dark:bg-red-900/30 dark:text-red-400 rounded-lg p-3 mb-4">{error}</div>}

      {showForm && (
        <form onSubmit={handleSubmit} className="bg-white dark:bg-gray-900 rounded-xl shadow-sm border border-gray-100 dark:border-gray-800 p-5 mb-6 grid grid-cols-2 gap-3">
          <div className="col-span-2">
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Name</label>
            <input className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm"
              value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required />
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Priority</label>
            <input type="number" className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm"
              value={form.priority} onChange={(e) => setForm({ ...form, priority: e.target.value })} />
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Concurrency Limit</label>
            <input type="number" min="1" className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm"
              value={form.concurrencyLimit} onChange={(e) => setForm({ ...form, concurrencyLimit: e.target.value })} />
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Retry Count</label>
            <input type="number" min="0" className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm"
              value={form.retryCount} onChange={(e) => setForm({ ...form, retryCount: e.target.value })} />
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Retry Strategy</label>
            <select className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm"
              value={form.retryStrategy} onChange={(e) => setForm({ ...form, retryStrategy: e.target.value })}>
              {RETRY_STRATEGIES.map((s) => <option key={s} value={s}>{s}</option>)}
            </select>
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Retry Base Delay (ms)</label>
            <input type="number" min="0" className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm"
              value={form.retryDelayMs} onChange={(e) => setForm({ ...form, retryDelayMs: e.target.value })} />
          </div>
          <div className="col-span-2 flex gap-2 pt-2">
            <button type="submit" className="bg-brand-600 hover:bg-brand-700 text-white rounded-lg px-4 py-2 text-sm font-medium">
              {editingId ? 'Save Changes' : 'Create Queue'}
            </button>
            <button type="button" onClick={resetForm} className="text-sm text-gray-600 px-4 py-2">Cancel</button>
          </div>
        </form>
      )}

      {loading ? (
        <p className="text-sm text-gray-500">Loading...</p>
      ) : queues.length === 0 ? (
        <div className="text-center py-16 text-gray-400">
          <ListOrdered className="w-10 h-10 mx-auto mb-3" />
          <p>No queues yet for this project.</p>
        </div>
      ) : (
        <div className="grid gap-4">
          {queues.map((queue) => (
            <div key={queue.id} className="bg-white dark:bg-gray-900 rounded-xl shadow-sm border border-gray-100 dark:border-gray-800 p-5">
              <div className="flex items-center justify-between">
                <div>
                  <div className="flex items-center gap-2">
                    <Link to={`/projects/${projectId}/queues/${queue.id}/jobs`} className="font-medium text-gray-900 dark:text-gray-100 hover:text-brand-600">
                      {queue.name}
                    </Link>
                    <StatusBadge status={queue.paused ? 'OFFLINE' : 'ACTIVE'} />
                  </div>
                  <p className="text-xs text-gray-500 dark:text-gray-400 mt-1">
                    Priority {queue.priority} · Concurrency {queue.concurrencyLimit} · Retries {queue.retryCount} ({queue.retryStrategy}) · {queue.jobCount} job(s)
                  </p>
                </div>
                <div className="flex items-center gap-2">
                  <button onClick={() => togglePause(queue)} className="p-2 text-gray-500 hover:text-brand-600" title={queue.paused ? 'Resume' : 'Pause'}>
                    {queue.paused ? <Play className="w-4 h-4" /> : <Pause className="w-4 h-4" />}
                  </button>
                  <button onClick={() => handleEdit(queue)} className="p-2 text-gray-500 hover:text-brand-600">
                    <Pencil className="w-4 h-4" />
                  </button>
                  <button onClick={() => handleDelete(queue.id)} className="p-2 text-gray-500 hover:text-red-600">
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
