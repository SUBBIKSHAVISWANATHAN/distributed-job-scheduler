import React, { useEffect, useState, useRef } from 'react';
import { useParams } from 'react-router-dom';
import client from '../api/client';
import StatusBadge from '../components/StatusBadge';
import { Plus, Trash2, RotateCcw, Layers } from 'lucide-react';

const JOB_TYPES = ['IMMEDIATE', 'DELAYED', 'SCHEDULED', 'CRON', 'BATCH'];
const STATUS_FILTERS = ['', 'QUEUED', 'SCHEDULED', 'CLAIMED', 'RUNNING', 'RETRY_SCHEDULED', 'COMPLETED', 'DEAD_LETTER'];

const emptyForm = { name: '', type: 'IMMEDIATE', payload: '', runAt: '', cronExpression: '' };
const emptyBatchForm = { batchName: '', jobs: [{ name: '', payload: '' }, { name: '', payload: '' }] };

export default function Jobs() {
  const { projectId, queueId } = useParams();
  const [jobs, setJobs] = useState([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [statusFilter, setStatusFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [showForm, setShowForm] = useState(false);
  const [showBatchForm, setShowBatchForm] = useState(false);
  const [form, setForm] = useState(emptyForm);
  const [batchForm, setBatchForm] = useState(emptyBatchForm);
  const [error, setError] = useState('');
  const jobsRef = useRef([]);

  const load = async (showLoader = false) => {
    if (showLoader) setLoading(true);
    try {
      const { data } = await client.get(`/projects/${projectId}/queues/${queueId}/jobs`, {
        params: { page, size: 10, ...(statusFilter ? { status: statusFilter } : {}) },
      });
      const newJobs = data.content || [];
      // Only update state if data actually changed (prevents blinking)
      if (JSON.stringify(newJobs) !== JSON.stringify(jobsRef.current)) {
        jobsRef.current = newJobs;
        setJobs(newJobs);
      }
      setTotalPages(data.totalPages || 0);
    } catch (err) {
      if (showLoader) setError('Failed to load jobs');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { load(true); }, [projectId, queueId, page, statusFilter]);

  // Auto-refresh every 3s (no loading flicker due to ref comparison)
  useEffect(() => {
    const interval = setInterval(() => load(false), 3000);
    return () => clearInterval(interval);
  }, [projectId, queueId, page, statusFilter]);

  const resetForm = () => {
    setShowForm(false);
    setShowBatchForm(false);
    setForm(emptyForm);
    setBatchForm(emptyBatchForm);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    try {
      const payload = {
        name: form.name,
        type: form.type,
        payload: form.payload || null,
        runAt: form.type === 'DELAYED' || form.type === 'SCHEDULED'
            ? new Date(form.runAt).toISOString() : null,
        cronExpression: form.type === 'CRON' ? form.cronExpression : null,
      };
      await client.post(`/projects/${projectId}/queues/${queueId}/jobs`, payload);
      resetForm();
      setPage(0);
      load(true);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to create job');
    }
  };

  const handleBatchSubmit = async (e) => {
    e.preventDefault();
    try {
      const payload = {
        batchName: batchForm.batchName,
        jobs: batchForm.jobs.filter(j => j.name.trim()).map(j => ({
          name: j.name,
          type: 'IMMEDIATE',
          payload: j.payload || null,
        })),
      };
      await client.post(`/projects/${projectId}/queues/${queueId}/jobs/batch`, payload);
      resetForm();
      setPage(0);
      load(true);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to create batch');
    }
  };

  const addBatchJob = () => {
    setBatchForm({ ...batchForm, jobs: [...batchForm.jobs, { name: '', payload: '' }] });
  };

  const updateBatchJob = (index, field, value) => {
    const updated = [...batchForm.jobs];
    updated[index] = { ...updated[index], [field]: value };
    setBatchForm({ ...batchForm, jobs: updated });
  };

  const handleDelete = async (id) => {
    if (!window.confirm('Delete this job?')) return;
    try {
      await client.delete(`/projects/${projectId}/queues/${queueId}/jobs/${id}`);
      load(true);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to delete job. It may be currently running.');
    }
  };

  const handleRetry = async (id) => {
    try {
      await client.post(`/projects/${projectId}/queues/${queueId}/jobs/${id}/retry`);
      load(true);
    } catch (err) {
      setError(err.response?.data?.message || 'Failed to retry job');
    }
  };

  return (
    <div>
      <div className="flex items-center justify-between mb-6">
        <div>
          <h1 className="text-2xl font-semibold text-gray-900 dark:text-gray-100">Jobs</h1>
          <p className="text-sm text-gray-500 dark:text-gray-400">Immediate, delayed, scheduled, cron, and batch jobs.</p>
        </div>
        <div className="flex gap-2">
          <button
            onClick={() => { resetForm(); setShowBatchForm(true); }}
            className="flex items-center gap-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-4 py-2 text-sm font-medium"
          >
            <Layers className="w-4 h-4" /> Batch
          </button>
          <button
            onClick={() => { resetForm(); setShowForm(true); }}
            className="flex items-center gap-2 bg-brand-600 hover:bg-brand-700 text-white rounded-lg px-4 py-2 text-sm font-medium"
          >
            <Plus className="w-4 h-4" /> New Job
          </button>
        </div>
      </div>

      {error && (
        <div className="text-sm text-red-600 bg-red-50 dark:bg-red-900/30 dark:text-red-400 rounded-lg p-3 mb-4 flex items-center justify-between">
          <span>{error}</span>
          <button onClick={() => setError('')} className="text-red-400 hover:text-red-600 ml-2">✕</button>
        </div>
      )}

      {/* ── Single Job Form ── */}
      {showForm && (
        <form onSubmit={handleSubmit} className="bg-white dark:bg-gray-900 rounded-xl shadow-sm border border-gray-100 dark:border-gray-800 p-5 mb-6 grid grid-cols-2 gap-3">
          <div className="col-span-2">
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Name</label>
            <input className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500"
              value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required />
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Type</label>
            <select className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm"
              value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>
              {JOB_TYPES.filter(t => t !== 'BATCH').map((t) => <option key={t} value={t}>{t}</option>)}
            </select>
          </div>
          {(form.type === 'DELAYED' || form.type === 'SCHEDULED') && (
            <div>
              <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Run At</label>
              <input type="datetime-local" className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm"
                value={form.runAt} onChange={(e) => setForm({ ...form, runAt: e.target.value })} required />
            </div>
          )}
          {form.type === 'CRON' && (
            <div>
              <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Cron Expression</label>
              <input className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm font-mono"
                placeholder="*/30 * * * * *"
                value={form.cronExpression} onChange={(e) => setForm({ ...form, cronExpression: e.target.value })} required />
              <p className="text-xs text-gray-400 dark:text-gray-500 mt-1">Spring 6-field cron: sec min hr day month weekday</p>
            </div>
          )}
          <div className="col-span-2">
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Payload (JSON, optional)</label>
            <textarea className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm font-mono"
              placeholder='{"to": "user@example.com"}'
              value={form.payload} onChange={(e) => setForm({ ...form, payload: e.target.value })} />
          </div>
          <div className="col-span-2 flex gap-2 pt-2">
            <button type="submit" className="bg-brand-600 hover:bg-brand-700 text-white rounded-lg px-4 py-2 text-sm font-medium">
              Create Job
            </button>
            <button type="button" onClick={resetForm} className="text-sm text-gray-600 dark:text-gray-400 px-4 py-2">Cancel</button>
          </div>
        </form>
      )}

      {/* ── Batch Job Form ── */}
      {showBatchForm && (
        <form onSubmit={handleBatchSubmit} className="bg-white dark:bg-gray-900 rounded-xl shadow-sm border border-indigo-100 dark:border-gray-800 p-5 mb-6">
          <h3 className="text-sm font-semibold text-indigo-700 dark:text-indigo-400 mb-3">Create Batch Jobs</h3>
          <div className="mb-3">
            <label className="block text-sm font-medium text-gray-700 dark:text-gray-300 mb-1">Batch Name</label>
            <input className="w-full border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm"
              value={batchForm.batchName} onChange={(e) => setBatchForm({ ...batchForm, batchName: e.target.value })} required />
          </div>
          {batchForm.jobs.map((j, i) => (
            <div key={i} className="grid grid-cols-2 gap-2 mb-2">
              <input className="border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm" placeholder={`Job ${i + 1} name`}
                value={j.name} onChange={(e) => updateBatchJob(i, 'name', e.target.value)} required />
              <input className="border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-3 py-2 text-sm font-mono" placeholder="payload (optional)"
                value={j.payload} onChange={(e) => updateBatchJob(i, 'payload', e.target.value)} />
            </div>
          ))}
          <button type="button" onClick={addBatchJob} className="text-xs text-indigo-600 dark:text-indigo-400 hover:text-indigo-800 mb-3">+ Add another job</button>
          <div className="flex gap-2 pt-2">
            <button type="submit" className="bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-4 py-2 text-sm font-medium">
              Create Batch ({batchForm.jobs.filter(j => j.name.trim()).length} jobs)
            </button>
            <button type="button" onClick={resetForm} className="text-sm text-gray-600 dark:text-gray-400 px-4 py-2">Cancel</button>
          </div>
        </form>
      )}

      <div className="flex items-center gap-2 mb-4">
        <label className="text-sm text-gray-600 dark:text-gray-400">Filter by status:</label>
        <select
          className="border border-gray-300 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-100 rounded-lg px-2 py-1 text-sm"
          value={statusFilter}
          onChange={(e) => { setStatusFilter(e.target.value); setPage(0); }}
        >
          {STATUS_FILTERS.map((s) => <option key={s} value={s}>{s || 'All'}</option>)}
        </select>
      </div>

      {loading ? (
        <p className="text-sm text-gray-500">Loading...</p>
      ) : (
        <div className="bg-white dark:bg-gray-900 rounded-xl shadow-sm border border-gray-100 dark:border-gray-800 overflow-hidden">
          <table className="w-full text-sm">
            <thead className="bg-gray-50 dark:bg-gray-800 text-gray-500 dark:text-gray-400 text-xs uppercase">
              <tr>
                <th className="text-left px-4 py-3">Name</th>
                <th className="text-left px-4 py-3">Type</th>
                <th className="text-left px-4 py-3">Status</th>
                <th className="text-left px-4 py-3">Attempts</th>
                <th className="text-left px-4 py-3">Run At</th>
                <th className="text-left px-4 py-3">Extra</th>
                <th className="text-right px-4 py-3">Actions</th>
              </tr>
            </thead>
            <tbody>
              {jobs.map((job) => (
                <tr key={job.id} className="border-t border-gray-100 dark:border-gray-800">
                  <td className="px-4 py-3 font-medium text-gray-900 dark:text-gray-100">{job.name}</td>
                  <td className="px-4 py-3 text-gray-600 dark:text-gray-400">{job.type}</td>
                  <td className="px-4 py-3"><StatusBadge status={job.status} /></td>
                  <td className="px-4 py-3 text-gray-600 dark:text-gray-400">{job.attemptCount} / {job.maxAttempts}</td>
                  <td className="px-4 py-3 text-gray-600 dark:text-gray-400">{new Date(job.runAt).toLocaleString()}</td>
                  <td className="px-4 py-3 text-xs text-gray-400 dark:text-gray-500 font-mono">
                    {job.cronExpression && <span title="Cron">🔁 {job.cronExpression}</span>}
                    {job.batchId && <span title="Batch ID">📦 {job.batchId}</span>}
                  </td>
                  <td className="px-4 py-3 text-right">
                    <div className="flex items-center justify-end gap-2">
                      {job.status === 'DEAD_LETTER' && (
                        <button onClick={() => handleRetry(job.id)} className="p-1.5 text-gray-500 hover:text-brand-600" title="Retry">
                          <RotateCcw className="w-4 h-4" />
                        </button>
                      )}
                      <button onClick={() => handleDelete(job.id)} className="p-1.5 text-gray-500 hover:text-red-600" title="Delete">
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
              {jobs.length === 0 && (
                <tr><td colSpan={7} className="px-4 py-8 text-center text-gray-400 dark:text-gray-600">No jobs found.</td></tr>
              )}
            </tbody>
          </table>
        </div>
      )}

      {totalPages > 1 && (
        <div className="flex items-center justify-center gap-2 mt-4">
          <button disabled={page === 0} onClick={() => setPage((p) => p - 1)}
            className="px-3 py-1 text-sm border border-gray-300 dark:border-gray-700 dark:text-gray-300 rounded-lg disabled:opacity-40">Prev</button>
          <span className="text-sm text-gray-600 dark:text-gray-400">Page {page + 1} of {totalPages}</span>
          <button disabled={page >= totalPages - 1} onClick={() => setPage((p) => p + 1)}
            className="px-3 py-1 text-sm border border-gray-300 dark:border-gray-700 dark:text-gray-300 rounded-lg disabled:opacity-40">Next</button>
        </div>
      )}
    </div>
  );
}
