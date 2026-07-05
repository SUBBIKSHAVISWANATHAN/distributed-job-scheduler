import React from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import { AuthProvider, useAuth } from './context/AuthContext';
import ProtectedRoute from './components/ProtectedRoute';
import Layout from './components/Layout';
import Login from './pages/Login';
import Register from './pages/Register';
import Dashboard from './pages/Dashboard';
import Projects from './pages/Projects';
import Queues from './pages/Queues';
import Jobs from './pages/Jobs';
import Workers from './pages/Workers';

function ProtectedLayout() {
  const { token } = useAuth();
  return (
    <ProtectedRoute>
      {/* key={token} forces full remount when user changes — clears all stale state */}
      <Layout key={token} />
    </ProtectedRoute>
  );
}

export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/login" element={<Login />} />
          <Route path="/register" element={<Register />} />
          <Route element={<ProtectedLayout />}>
            <Route path="/" element={<Dashboard />} />
            <Route path="/projects" element={<Projects />} />
            <Route path="/projects/:projectId/queues" element={<Queues />} />
            <Route path="/projects/:projectId/queues/:queueId/jobs" element={<Jobs />} />
            <Route path="/workers" element={<Workers />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}
