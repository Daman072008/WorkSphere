/* ==========================================================================
   WorkSphere — Environment-Aware API Configuration & Shared Fetch Helper
   For production deployment, set <meta name="worksphere-api-url" content="https://your-backend.onrender.com/api" />
   in your HTML files (or set window.WORKSPHERE_API_URL before this script loads).
   ========================================================================== */

(function () {
  const TOKEN_KEY = 'worksphere_token';
  const SESSION_KEY = 'worksphere_session_v2';

  function resolveApiBase() {
    if (window.WORKSPHERE_API_URL && String(window.WORKSPHERE_API_URL).trim()) {
      return String(window.WORKSPHERE_API_URL).replace(/\/+$/, '');
    }

    const meta = document.querySelector('meta[name="worksphere-api-url"]');
    if (meta && meta.content && meta.content.trim()) {
      return meta.content.trim().replace(/\/+$/, '');
    }

    const host = window.location.hostname;
    if (host === 'localhost' || host === '127.0.0.1' || host === '') {
      return 'http://localhost:8080/api';
    }

    // Same-origin fallback for reverse-proxied production setups
    return `${window.location.origin}/api`;
  }

  const API_BASE = resolveApiBase();

  function getToken() {
    return localStorage.getItem(TOKEN_KEY) || '';
  }

  function setToken(token) {
    if (token) {
      localStorage.setItem(TOKEN_KEY, token);
    } else {
      localStorage.removeItem(TOKEN_KEY);
    }
  }

  function clearAuth() {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(SESSION_KEY);
  }

  function initialsFromName(name) {
    return (
      String(name || '')
        .trim()
        .split(/\s+/)
        .filter(Boolean)
        .slice(0, 2)
        .map((p) => p[0].toUpperCase())
        .join('') || 'WS'
    );
  }

  function formatRole(role) {
    const r = String(role || 'EMPLOYEE').toUpperCase();
    if (r === 'ADMIN') return 'Admin';
    if (r === 'MANAGER') return 'Manager';
    return 'Employee';
  }

  function roleToApi(role) {
    return String(role || 'Employee').toUpperCase();
  }

  function formatProjectStatus(status) {
    const s = String(status || 'ACTIVE').toUpperCase();
    if (s === 'IN_REVIEW') return 'In Review';
    if (s === 'ON_HOLD') return 'On Hold';
    if (s === 'COMPLETED') return 'Completed';
    return 'Active';
  }

  function projectStatusToApi(status) {
    const s = String(status || 'Active').toUpperCase().replace(/\s+/g, '_');
    if (['ACTIVE', 'IN_REVIEW', 'ON_HOLD', 'COMPLETED'].includes(s)) return s;
    return 'ACTIVE';
  }

  function formatTaskPriority(priority) {
    const p = String(priority || 'MEDIUM').toUpperCase();
    if (p === 'HIGH') return 'High';
    if (p === 'LOW') return 'Low';
    return 'Medium';
  }

  function taskPriorityToApi(priority) {
    const p = String(priority || 'Medium').toUpperCase();
    if (['HIGH', 'MEDIUM', 'LOW'].includes(p)) return p;
    return 'MEDIUM';
  }

  function formatTaskStatus(status) {
    const s = String(status || 'TO_DO').toUpperCase();
    if (s === 'DONE') return 'done';
    if (s === 'IN_PROGRESS') return 'progress';
    return 'todo';
  }

  function taskStatusToApi(status) {
    if (status === 'done' || status === 'DONE') return 'DONE';
    if (status === 'progress' || status === 'IN_PROGRESS') return 'IN_PROGRESS';
    return 'TO_DO';
  }

  function normalizeUser(u) {
    if (!u) return null;
    return {
      id: u.id,
      name: u.name,
      email: u.email,
      role: formatRole(u.role),
      rawRole: u.role,
      title: u.jobTitle || formatRole(u.role),
      phone: u.phone || '',
      bio: u.bio || '',
      initials: initialsFromName(u.name),
      color: u.avatarColor || '#0d9488',
      photo: u.photo || '',
      active: u.active !== false,
      projects: []
    };
  }

  async function request(path, options = {}) {
    const token = getToken();
    const headers = {
      'Content-Type': 'application/json',
      ...(options.headers || {})
    };
    if (token && !options.skipAuth) {
      headers.Authorization = `Bearer ${token}`;
    }

    const controller = new AbortController();
    const timeoutMs = options.timeoutMs || 25000;
    const timer = setTimeout(() => controller.abort(), timeoutMs);

    let response;
    try {
      response = await fetch(`${API_BASE}${path}`, {
        ...options,
        headers,
        signal: options.signal || controller.signal
      });
    } catch (fetchErr) {
      if (fetchErr && fetchErr.name === 'AbortError') {
        const err = new Error('Server took too long to respond. Please try again.');
        err.status = 408;
        throw err;
      }
      const err = new Error('Cannot reach WorkSphere server. Please make sure the backend is running.');
      err.status = 0;
      throw err;
    } finally {
      clearTimeout(timer);
    }

    if (response.status === 204) {
      return null;
    }

    let payload = null;
    const text = await response.text();
    if (text) {
      try {
        payload = JSON.parse(text);
      } catch {
        payload = { message: text };
      }
    }

    if (!response.ok) {
      const msg = (payload && (payload.message || payload.error)) || `Request failed (${response.status})`;
      const err = new Error(msg);
      err.status = response.status;
      err.payload = payload;
      throw err;
    }

    return payload;
  }

  window.WorkSphereAPI = {
    API_BASE,
    TOKEN_KEY,
    SESSION_KEY,
    getToken,
    setToken,
    clearAuth,
    initialsFromName,
    formatRole,
    roleToApi,
    formatProjectStatus,
    projectStatusToApi,
    formatTaskPriority,
    taskPriorityToApi,
    formatTaskStatus,
    taskStatusToApi,
    normalizeUser,
    request
  };
})();
