import React, { useState } from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import {
  LayoutDashboard, FolderKanban, ListOrdered, Cpu, LogOut,
  PanelLeftClose, PanelLeftOpen, Sun, Moon,
} from 'lucide-react';

const navItems = [
  { to: '/', label: 'Dashboard', icon: LayoutDashboard, end: true },
  { to: '/projects', label: 'Projects', icon: FolderKanban },
  { to: '/workers', label: 'Workers', icon: Cpu },
];

export default function Layout() {
  const { username, logout } = useAuth();
  const { dark, toggle } = useTheme();
  const [open, setOpen] = useState(true);

  return (
    <div className="flex min-h-screen bg-gray-50 dark:bg-gray-950 transition-colors duration-300">
      {/* ── Sidebar ── */}
      <aside
        className={`${open ? 'w-64' : 'w-[72px]'} bg-gradient-to-b from-slate-900 to-slate-800
                     dark:from-gray-900 dark:to-gray-900 dark:border-gray-800
                     text-slate-100 flex flex-col transition-all duration-300 ease-in-out
                     border-r border-slate-700/50 shrink-0 relative`}
      >
        {/* Toggle button */}
        <button
          onClick={() => setOpen(!open)}
          className="absolute -right-3 top-7 z-10 w-6 h-6 rounded-full bg-white dark:bg-gray-800
                     border border-gray-200 dark:border-gray-600
                     shadow-md flex items-center justify-center text-gray-500 dark:text-gray-400
                     hover:text-brand-600 dark:hover:text-brand-400
                     hover:border-brand-300 transition-colors"
        >
          {open
            ? <PanelLeftClose className="w-3.5 h-3.5" />
            : <PanelLeftOpen className="w-3.5 h-3.5" />}
        </button>

        {/* Logo */}
        <div className={`flex items-center gap-3 border-b border-slate-700/50 dark:border-gray-800 px-4 py-5
                          ${open ? '' : 'justify-center'}`}>
          <div className="w-8 h-8 rounded-lg bg-brand-600 flex items-center justify-center shrink-0">
            <ListOrdered className="w-4 h-4 text-white" />
          </div>
          {open && (
            <span className="text-base font-semibold tracking-tight whitespace-nowrap overflow-hidden">
              Job Scheduler
            </span>
          )}
        </div>

        {/* Navigation */}
        <nav className="flex-1 px-3 py-4 space-y-1">
          {navItems.map(({ to, label, icon: Icon, end }) => (
            <NavLink
              key={to}
              to={to}
              end={end}
              title={open ? undefined : label}
              className={({ isActive }) =>
                `flex items-center gap-3 rounded-xl text-sm font-medium
                 transition-all duration-150
                 ${open ? 'px-3 py-2.5' : 'px-0 py-2.5 justify-center'}
                 ${isActive
                    ? 'bg-brand-600/90 text-white shadow-lg shadow-brand-600/20'
                    : 'text-slate-400 hover:text-white hover:bg-slate-700/50'}`
              }
            >
              <Icon className="w-[18px] h-[18px] shrink-0" />
              {open && <span className="truncate">{label}</span>}
            </NavLink>
          ))}
        </nav>

        {/* Theme toggle + User section */}
        <div className={`border-t border-slate-700/50 dark:border-gray-800 p-4 ${open ? '' : 'flex flex-col items-center'}`}>
          {/* Theme toggle */}
          <button
            onClick={toggle}
            title={dark ? 'Switch to Light Mode' : 'Switch to Dark Mode'}
            className={`flex items-center gap-2 text-sm text-slate-400 hover:text-white
                        transition-colors rounded-lg hover:bg-slate-700/50 mb-3
                        ${open ? 'w-full px-2 py-2' : 'p-2'}`}
          >
            {dark
              ? <Sun className="w-4 h-4 shrink-0" />
              : <Moon className="w-4 h-4 shrink-0" />}
            {open && <span>{dark ? 'Light Mode' : 'Dark Mode'}</span>}
          </button>

          {open ? (
            <>
              <div className="flex items-center gap-3 mb-3">
                <div className="w-8 h-8 rounded-full bg-brand-600/80 flex items-center justify-center
                                text-xs font-bold uppercase shrink-0">
                  {username?.charAt(0) || '?'}
                </div>
                <div className="min-w-0">
                  <div className="text-sm font-medium truncate">{username}</div>
                  <div className="text-[11px] text-slate-400">Member</div>
                </div>
              </div>
              <button
                onClick={logout}
                className="flex items-center gap-2 text-sm text-slate-400 hover:text-white
                           transition-colors w-full px-1 py-1.5 rounded-lg hover:bg-slate-700/50"
              >
                <LogOut className="w-4 h-4" /> Log out
              </button>
            </>
          ) : (
            <>
              <div className="w-8 h-8 rounded-full bg-brand-600/80 flex items-center justify-center
                              text-xs font-bold uppercase mb-3" title={username}>
                {username?.charAt(0) || '?'}
              </div>
              <button onClick={logout} title="Log out"
                className="text-slate-400 hover:text-white transition-colors p-1.5 rounded-lg hover:bg-slate-700/50">
                <LogOut className="w-4 h-4" />
              </button>
            </>
          )}
        </div>
      </aside>

      {/* ── Main content ── */}
      <main className="flex-1 overflow-y-auto transition-colors duration-300">
        <div className="p-8 max-w-6xl mx-auto">
          <Outlet />
        </div>
      </main>
    </div>
  );
}
