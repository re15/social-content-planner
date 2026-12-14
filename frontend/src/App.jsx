import { Link, Navigate, NavLink, Route, Routes, useLocation } from 'react-router-dom';
import { useAuth } from './auth.jsx';
import AuthPage from './pages/AuthPage.jsx';
import CalendarPage from './pages/CalendarPage.jsx';
import DashboardPage from './pages/DashboardPage.jsx';
import MediaPage from './pages/MediaPage.jsx';
import PostEditorPage from './pages/PostEditorPage.jsx';
import PostsPage from './pages/PostsPage.jsx';
import ReportsPage from './pages/ReportsPage.jsx';
import SettingsPage from './pages/SettingsPage.jsx';

function RequireAuth({ children }) {
  const { user, loading } = useAuth();
  const location = useLocation();
  if (loading) return <div className="page-loading">Loading…</div>;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  return children;
}

function NavBar() {
  const { user, logout } = useAuth();
  return (
    <header className="navbar">
      <Link to="/" className="brand"><span className="brand-mark">▦</span> Social Content Planner</Link>
      {user && (
        <>
          <nav className="nav-links">
            <NavLink to="/" end>Dashboard</NavLink>
            <NavLink to="/calendar">Calendar</NavLink>
            <NavLink to="/posts" end>Posts</NavLink>
            <NavLink to="/media">Media</NavLink>
            <NavLink to="/reports">Reports</NavLink>
          </nav>
          <nav className="nav-right">
            <Link to="/posts/new" className="btn btn-primary btn-small">+ New post</Link>
            <NavLink to="/settings" className="small">{user.displayName}</NavLink>
            <button className="btn btn-ghost btn-small" onClick={logout}>Log out</button>
          </nav>
        </>
      )}
    </header>
  );
}

export default function App() {
  const page = (el) => <RequireAuth>{el}</RequireAuth>;
  const { pathname } = useLocation();
  return (
    <>
      <NavBar />
      <main className={`container${pathname === '/calendar' ? ' container-wide' : ''}`}>
        <Routes>
          <Route path="/login" element={<AuthPage mode="login" />} />
          <Route path="/register" element={<AuthPage mode="register" />} />
          <Route path="/" element={page(<DashboardPage />)} />
          <Route path="/calendar" element={page(<CalendarPage />)} />
          <Route path="/posts" element={page(<PostsPage />)} />
          <Route path="/posts/new" element={page(<PostEditorPage />)} />
          <Route path="/posts/:id" element={page(<PostEditorPage />)} />
          <Route path="/media" element={page(<MediaPage />)} />
          <Route path="/reports" element={page(<ReportsPage />)} />
          <Route path="/settings" element={page(<SettingsPage />)} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
      <footer className="footer">Social Content Planner · Spring Boot + React portfolio project</footer>
    </>
  );
}
