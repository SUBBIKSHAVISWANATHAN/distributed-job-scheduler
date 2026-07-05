import React, { createContext, useContext, useState, useCallback, useEffect } from 'react';
import client from '../api/client';

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [username, setUsername] = useState(localStorage.getItem('username'));
  const [token, setToken] = useState(localStorage.getItem('token'));
  const [ready, setReady] = useState(false); // true once we've validated the stored token

  // On mount, verify the stored token is still valid against the backend.
  // If the backend was restarted (H2 in-memory) or the JWT expired, clear it.
  useEffect(() => {
    const storedToken = localStorage.getItem('token');
    if (!storedToken) {
      setReady(true);
      return;
    }
    client
      .get('/metrics', { headers: { Authorization: `Bearer ${storedToken}` } })
      .then(() => setReady(true)) // token is valid
      .catch(() => {
        // token is invalid — clear everything and force login
        localStorage.removeItem('token');
        localStorage.removeItem('username');
        setToken(null);
        setUsername(null);
        setReady(true);
      });
  }, []);

  const login = useCallback(async (creds_username, password) => {
    const { data } = await client.post('/auth/login', { username: creds_username, password });
    localStorage.setItem('token', data.token);
    localStorage.setItem('username', data.username);
    setToken(data.token);
    setUsername(data.username);
    return data;
  }, []);

  const register = useCallback(async (reg_username, email, password) => {
    const { data } = await client.post('/auth/register', { username: reg_username, email, password });
    localStorage.setItem('token', data.token);
    localStorage.setItem('username', data.username);
    setToken(data.token);
    setUsername(data.username);
    return data;
  }, []);

  const logout = useCallback(() => {
    localStorage.removeItem('token');
    localStorage.removeItem('username');
    // Full page reload clears ALL React state — guarantees no stale data from previous user
    window.location.href = '/login';
  }, []);

  // Show nothing until we know whether the stored token is valid
  if (!ready) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-gray-50 dark:bg-gray-950">
        <p className="text-sm text-gray-400 dark:text-gray-500">Checking session...</p>
      </div>
    );
  }

  return (
    <AuthContext.Provider value={{ username, token, login, register, logout, isAuthenticated: !!token }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}
