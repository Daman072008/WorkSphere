/* ==========================================================================
   WorkSphere — Real Backend-Integrated Dashboard Logic
   Connects directly to Spring Boot + Supabase PostgreSQL REST APIs via JWT.
   Zero dummy data, zero plain-text password storage in the browser.
   ========================================================================== */

(function () {
  const api = window.WorkSphereAPI;
  const PREFS_KEY = 'worksphere_prefs_v1';
  const DEFAULT_PREFS = { accent: 'teal', compact: false, notifications: true, startView: 'dashboard' };

  // Legacy cleanup
  localStorage.removeItem('worksphere_users_v1');
  localStorage.removeItem('worksphere_data_v1');
  localStorage.removeItem('worksphere_data_v2');

  if (!api || typeof api.request !== 'function') {
    const view = document.getElementById('view-dashboard');
    if (view) {
      view.innerHTML = '<div class="empty-state card"><h4>Page files are out of date</h4><p>Please press <strong>Ctrl + F5</strong> to hard-refresh this page.</p></div>';
    }
    return;
  }

  if (!api.getToken()) {
    window.location.replace('login.html?v=4');
    return;
  }

  // ---------- State ----------
  let prefs = loadPrefs();
  let currentUser = null;
  let data = { team: [], teams: [], assignableMembers: [], projects: [], tasks: [], ratings: [], dashboard: null, activities: [] };
  let currentView = 'dashboard';
  let pendingConfirmAction = null;
  let draggedTaskId = null;
  let projectStatusFilter = 'All';
  let teamRoleFilter = 'All';
  let cameraStream = null;
  let capturedPhotoDataUrl = '';
  let isSyncing = false;
  const movingTaskIds = new Set();

  // ---------- Preferences ----------
  function loadPrefs() {
    try {
      const raw = localStorage.getItem(PREFS_KEY);
      if (raw) return { ...DEFAULT_PREFS, ...JSON.parse(raw) };
    } catch { /* defaults */ }
    return { ...DEFAULT_PREFS };
  }

  function savePrefs() {
    localStorage.setItem(PREFS_KEY, JSON.stringify(prefs));
  }

  function applyPrefs() {
    if (prefs.accent && prefs.accent !== 'teal') {
      document.body.dataset.accent = prefs.accent;
    } else {
      delete document.body.dataset.accent;
    }
    document.body.classList.toggle('density-compact', Boolean(prefs.compact));
    if (!prefs.notifications) {
      document.getElementById('notifDot').style.display = 'none';
    }
  }

  // ---------- Utilities ----------
  function escapeHtml(v) {
    return String(v ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function formatDate(d) {
    if (!d) return '—';
    const dt = new Date(d + 'T00:00:00');
    return Number.isNaN(dt.getTime()) ? d : dt.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
  }

  function formatShortDate(d) {
    if (!d) return '—';
    const dt = new Date(d + 'T00:00:00');
    return Number.isNaN(dt.getTime()) ? d : dt.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
  }

  function formatTimeAgo(iso) {
    if (!iso) return '';
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return iso;
    const mins = Math.floor((Date.now() - d.getTime()) / 60000);
    if (mins < 1) return 'Just now';
    if (mins < 60) return `${mins}m ago`;
    const hrs = Math.floor(mins / 60);
    if (hrs < 24) return `${hrs}h ago`;
    return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
  }

  function getDaysUntil(dateStr) {
    if (!dateStr) return 9999;
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    const target = new Date(dateStr + 'T00:00:00');
    if (Number.isNaN(target.getTime())) return 9999;
    return Math.ceil((target - today) / 86400000);
  }

  function isOverdueTask(task) {
    return Boolean(task && task.status !== 'done' && task.dueDate && getDaysUntil(task.dueDate) < 0);
  }

  async function withButtonBusy(btn, busyLabel, fn) {
    if (!btn || btn.disabled) return;
    const origHtml = btn.innerHTML;
    btn.disabled = true;
    btn.innerHTML = `<i class="fa-solid fa-spinner fa-spin"></i> ${escapeHtml(busyLabel)}`;
    try {
      return await fn();
    } finally {
      btn.disabled = false;
      btn.innerHTML = origHtml;
    }
  }

  function getMember(id) {
    return data.team.find((m) => String(m.id) === String(id)) || null;
  }

  function getProject(id) {
    return data.projects.find((p) => String(p.id) === String(id)) || null;
  }

  function getTeamGroup(id) {
    return data.teams.find((t) => String(t.id) === String(id)) || null;
  }

  function normalizeTeam(t) {
    const members = (t.members || []).map(api.normalizeUser);
    return {
      id: t.id,
      name: t.name,
      description: t.description || '',
      managerId: t.manager ? t.manager.id : null,
      manager: t.manager ? api.normalizeUser(t.manager) : null,
      managerName: t.manager ? t.manager.name : 'Unassigned',
      members,
      memberIds: members.map((m) => m.id),
      projectIds: t.projectIds || [],
      createdAt: t.createdAt
    };
  }

  function formatIsoDate(iso) {
    if (!iso) return '—';
    const d = new Date(iso);
    return Number.isNaN(d.getTime()) ? String(iso) : d.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
  }

  function priorityBadgeClass(p) {
    return p === 'High' ? 'badge-danger' : p === 'Medium' ? 'badge-warning' : 'badge-teal';
  }

  function statusBadgeClass(s) {
    if (s === 'Completed' || s === 'done') return 'badge-success';
    if (s === 'Active' || s === 'progress') return 'badge-info';
    if (s === 'In Review') return 'badge-teal';
    return 'badge-slate';
  }

  function roleBadgeClass(r) {
    return r === 'Admin' ? 'badge-navy' : r === 'Manager' ? 'badge-teal' : 'badge-info';
  }

  function progressColorClass(pct) {
    return pct >= 90 ? 'is-emerald' : pct >= 55 ? '' : 'is-amber';
  }

  function taskStatusLabel(s) {
    return s === 'done' ? 'Done' : s === 'progress' ? 'In Progress' : 'To Do';
  }

  function showToast(message, type) {
    if (!prefs.notifications && type !== 'error') return;
    const container = document.getElementById('toastContainer');
    const toast = document.createElement('div');
    toast.className = 'toast' + (type === 'error' ? ' toast-error' : type === 'info' ? ' toast-info' : '');
    const icon = document.createElement('i');
    icon.className = `fa-solid ${type === 'error' ? 'fa-circle-xmark' : type === 'info' ? 'fa-circle-info' : 'fa-circle-check'}`;
    const span = document.createElement('span');
    span.textContent = message;
    toast.append(icon, span);
    container.appendChild(toast);
    setTimeout(() => {
      toast.style.opacity = '0';
      toast.style.transition = 'opacity 0.25s ease';
      setTimeout(() => toast.remove(), 250);
    }, 3200);
  }

  function addLocalActivity(actor, action, target, icon, tone) {
    data.activities.unshift({
      actor,
      action,
      target: target || '',
      createdAt: new Date().toISOString(),
      icon: icon || 'fa-bolt',
      tone: tone || 'teal'
    });
    data.activities = data.activities.slice(0, 15);
    if (prefs.notifications) document.getElementById('notifDot').style.display = 'block';
    renderNotifications();
  }

  function openModal(id) { document.getElementById(id).classList.add('open'); }
  function closeModal(id) { document.getElementById(id).classList.remove('open'); }

  function openConfirm(title, message, btnLabel, onConfirm) {
    document.getElementById('confirmTitle').textContent = title;
    document.getElementById('confirmMessage').textContent = message;
    document.getElementById('confirmDeleteBtn').innerHTML = `<i class="fa-regular fa-trash-can"></i> ${escapeHtml(btnLabel || 'Delete')}`;
    pendingConfirmAction = onConfirm;
    openModal('confirmModal');
  }

  function handleApiError(err) {
    if (err && err.status === 401) {
      api.clearAuth();
      window.location.replace('login.html?v=4');
      return;
    }
    showToast((err && err.message) || 'Something went wrong', 'error');
  }

  // ---------- Normalize API Payloads ----------
  function normalizeProject(p) {
    const members = (p.members || []).map(api.normalizeUser);
    return {
      id: p.id,
      name: p.name || p.projectName,
      description: p.description || '',
      status: api.formatProjectStatus(p.status),
      progress: Number(p.progress || 0),
      startDate: p.startDate,
      deadline: p.deadline || p.endDate,
      managerId: p.manager ? p.manager.id : null,
      managerName: p.manager ? p.manager.name : 'Unassigned',
      teamId: p.teamId || null,
      teamIds: members.map((m) => m.id),
      members,
      taskCount: Number(p.taskCount || 0)
    };
  }

  function normalizeTask(t) {
    return {
      id: t.id,
      title: t.title,
      description: t.description || '',
      priority: api.formatTaskPriority(t.priority),
      status: api.formatTaskStatus(t.status),
      dueDate: t.dueDate,
      assigneeId: t.assignee ? t.assignee.id : null,
      assignee: t.assignee ? api.normalizeUser(t.assignee) : null,
      projectId: t.projectId || '',
      projectName: t.projectName || 'General',
      createdById: t.createdById || null
    };
  }

  function normalizeRating(r) {
    return {
      id: r.id,
      targetId: r.employee ? r.employee.id : null,
      target: r.employee ? api.normalizeUser(r.employee) : null,
      reviewerId: r.reviewer ? r.reviewer.id : null,
      reviewerName: r.reviewer ? r.reviewer.name : 'Reviewer',
      reviewerRole: r.reviewer ? api.formatRole(r.reviewer.role) : '',
      reviewType: r.reviewType,
      rating: Number(r.overallRating || 0),
      category: r.category || 'Overall',
      feedback: r.feedback || '',
      createdAt: r.createdAt || r.reviewDate
    };
  }

  function syncMemberProjectNames() {
    data.team.forEach((m) => {
      m.projects = data.projects
        .filter((p) => p.teamIds.includes(m.id) || String(p.managerId) === String(m.id))
        .map((p) => p.name);
    });
  }

  function syncProjectTaskCounts() {
    const counts = new Map();
    data.tasks.forEach((t) => {
      if (t.projectId) {
        const key = String(t.projectId);
        counts.set(key, (counts.get(key) || 0) + 1);
      }
    });
    data.projects.forEach((p) => {
      p.taskCount = counts.get(String(p.id)) || 0;
    });
  }

  function recomputeLocalDashboard() {
    if (!currentUser) return;
    if (currentUser.role === 'Admin') {
      const totalTasks = data.tasks.length;
      const completedTasks = data.tasks.filter((t) => t.status === 'done').length;
      data.dashboard = {
        totalUsers: data.team.length,
        totalManagers: data.team.filter((u) => u.role === 'Manager').length,
        totalEmployees: data.team.filter((u) => u.role === 'Employee').length,
        totalTeams: data.teams.length,
        totalProjects: data.projects.length,
        totalTasks,
        completedTasks,
        pendingTasks: totalTasks - completedTasks
      };
    } else if (currentUser.role === 'Manager') {
      const myProjects = data.projects.filter((p) => String(p.managerId) === String(currentUser.id));
      const myTeamsList = data.teams.filter((t) => String(t.managerId) === String(currentUser.id));
      const myProjIds = new Set(myProjects.map((p) => String(p.id)));
      const myTasks = data.tasks.filter((t) => t.projectId && myProjIds.has(String(t.projectId)));
      const completedTasks = myTasks.filter((t) => t.status === 'done').length;
      const overdueTasks = myTasks.filter(isOverdueTask).length;
      const memberIds = new Set();
      myTeamsList.forEach((t) => (t.memberIds || []).forEach((id) => {
        if (String(id) !== String(currentUser.id)) memberIds.add(String(id));
      }));
      myProjects.forEach((p) => (p.teamIds || []).forEach((id) => {
        if (String(id) !== String(currentUser.id)) memberIds.add(String(id));
      }));
      data.dashboard = {
        ...(data.dashboard || {}),
        totalTeamMembers: memberIds.size,
        myTeams: myTeamsList.length,
        assignedProjects: myProjects.length,
        totalTasks: myTasks.length,
        completedTasks,
        pendingTasks: myTasks.length - completedTasks,
        overdueTasks
      };
    } else {
      const mine = data.tasks.filter((t) => String(t.assigneeId) === String(currentUser.id));
      const pendingTasks = mine.filter((t) => t.status === 'todo').length;
      const inProgressTasks = mine.filter((t) => t.status === 'progress').length;
      const completedTasks = mine.filter((t) => t.status === 'done').length;
      const mgrReviews = data.ratings.filter(
        (r) => String(r.targetId) === String(currentUser.id) && r.reviewType === 'MANAGER_REVIEW'
      );
      const avgRating = mgrReviews.length
        ? mgrReviews.reduce((s, r) => s + r.rating, 0) / mgrReviews.length
        : 0;
      data.dashboard = {
        myAssignedTasks: mine.length,
        pendingTasks,
        inProgressTasks,
        completedTasks,
        myProjects: data.projects.length,
        myTeams: data.teams.length,
        myPerformanceRating: Number(avgRating.toFixed(2))
      };
    }
  }

  function refreshDashboardStatsInBackground() {
    if (!currentUser) return;
    const rolePath = currentUser.role.toLowerCase();
    api.request(`/dashboard/${rolePath}`).then((dashRaw) => {
      data.dashboard = dashRaw;
      if (currentView === 'dashboard') renderDashboard();
    }).catch(() => { /* keep instant local calculation */ });
  }

  function patchUserAcrossState(updatedUser) {
    const uid = String(updatedUser.id);
    currentUser = updatedUser;
    localStorage.setItem(api.SESSION_KEY, JSON.stringify(currentUser));
    data.team = data.team.map((m) => (String(m.id) === uid ? { ...updatedUser, projects: m.projects || [] } : m));
    data.assignableMembers = (data.assignableMembers || []).map((m) => (String(m.id) === uid ? { ...updatedUser, projects: m.projects || [] } : m));
    data.tasks.forEach((t) => {
      if (t.assignee && String(t.assignee.id) === uid) t.assignee = updatedUser;
    });
    data.projects.forEach((p) => {
      if (String(p.managerId) === uid) p.managerName = updatedUser.name;
      p.members = (p.members || []).map((m) => (String(m.id) === uid ? updatedUser : m));
    });
    data.teams.forEach((tm) => {
      if (tm.manager && String(tm.manager.id) === uid) { tm.manager = updatedUser; tm.managerName = updatedUser.name; }
      tm.members = (tm.members || []).map((m) => (String(m.id) === uid ? updatedUser : m));
    });
    data.ratings.forEach((r) => {
      if (r.target && String(r.target.id) === uid) r.target = updatedUser;
      if (String(r.reviewerId) === uid) r.reviewerName = updatedUser.name;
    });
    syncMemberProjectNames();
    syncUserUI();
    renderActiveView();
  }

  function readCachedRolePath() {
    try {
      const raw = localStorage.getItem(api.SESSION_KEY);
      if (raw) {
        const role = JSON.parse(raw).role;
        if (role === 'Admin' || role === 'Manager' || role === 'Employee') return role.toLowerCase();
      }
    } catch { /* ignore */ }
    return '';
  }

  // ---------- Load All Real Data from Spring Boot API (parallelized) ----------
  async function loadAllData() {
    if (isSyncing) return;
    isSyncing = true;
    try {
      const cachedRolePath = readCachedRolePath();
      const canAssign = cachedRolePath === 'admin' || cachedRolePath === 'manager';
      const mePromise = api.request('/auth/me');
      const usersPromise = api.request('/users');
      const teamsPromise = api.request('/teams');
      const assignablePromise = canAssign ? api.request('/users/assignable').catch(() => null) : Promise.resolve(null);
      const projectsPromise = api.request('/projects');
      const tasksPromise = api.request('/tasks');
      const ratingsPromise = api.request('/performance');
      const dashPromise = cachedRolePath ? api.request(`/dashboard/${cachedRolePath}`).catch(() => null) : null;

      const [meRaw, usersRaw, teamsRaw, assignableRaw, projectsRaw, tasksRaw, ratingsRaw, cachedDash] = await Promise.all([
        mePromise,
        usersPromise,
        teamsPromise,
        assignablePromise,
        projectsPromise,
        tasksPromise,
        ratingsPromise,
        dashPromise || Promise.resolve(null)
      ]);

      currentUser = api.normalizeUser(meRaw);
      localStorage.setItem(api.SESSION_KEY, JSON.stringify(currentUser));

      const actualRolePath = currentUser.role.toLowerCase();
      const actualCanAssign = actualRolePath === 'admin' || actualRolePath === 'manager';
      const dashRaw = (cachedDash && actualRolePath === cachedRolePath)
        ? cachedDash
        : await api.request(`/dashboard/${actualRolePath}`);

      data.team = (usersRaw || []).map(api.normalizeUser);
      data.teams = (teamsRaw || []).map(normalizeTeam);
      if (actualCanAssign) {
        const fetchedAssignable = assignableRaw || await api.request('/users/assignable').catch(() => null);
        data.assignableMembers = fetchedAssignable ? fetchedAssignable.map(api.normalizeUser) : data.team;
      } else {
        data.assignableMembers = data.team;
      }
      data.projects = (projectsRaw || []).map(normalizeProject);
      data.tasks = (tasksRaw || []).map(normalizeTask).sort((a, b) => a.id - b.id);
      data.ratings = (ratingsRaw || []).map(normalizeRating);
      data.dashboard = dashRaw;
      syncMemberProjectNames();
      syncProjectTaskCounts();

      syncUserUI();
      renderNotifications();
      renderActiveView();
    } finally {
      isSyncing = false;
    }
  }

  // ---------- Avatar Helpers ----------
  function renderAvatar(member, sizeClass) {
    if (!member) return `<div class="avatar ${sizeClass || ''}" style="background:#64748b;">--</div>`;
    if (member.photo) {
      return `<div class="avatar ${sizeClass || ''}" title="${escapeHtml(member.name)}"><img src="${escapeHtml(member.photo)}" alt="${escapeHtml(member.name)}" style="width:100%;height:100%;object-fit:cover;display:block;" /></div>`;
    }
    return `<div class="avatar ${sizeClass || ''}" style="background:${escapeHtml(member.color || '#0d9488')}" title="${escapeHtml(member.name)}">${escapeHtml(member.initials || api.initialsFromName(member.name))}</div>`;
  }

  function applyAvatarToElement(el, user) {
    if (!el || !user) return;
    if (user.photo) {
      el.style.background = 'transparent';
      el.innerHTML = `<img src="${escapeHtml(user.photo)}" alt="${escapeHtml(user.name)}" style="width:100%;height:100%;object-fit:cover;display:block;" />`;
    } else {
      el.style.background = user.color || '#0d9488';
      el.textContent = user.initials || api.initialsFromName(user.name);
    }
  }

  function renderAvatarStack(members) {
    if (!members || !members.length) {
      return `<span style="font-size:0.76rem; color:var(--text-light);">No members</span>`;
    }
    const visible = members.slice(0, 3);
    const extra = members.length - visible.length;
    return `<div class="avatar-stack">${visible.map((m) => renderAvatar(m, 'avatar-sm')).join('')}${extra > 0 ? `<div class="avatar avatar-sm avatar-more">+${extra}</div>` : ''}</div>`;
  }

  // ---------- UI Sync ----------
  function syncUserUI() {
    applyAvatarToElement(document.getElementById('sidebarAvatar'), currentUser);
    applyAvatarToElement(document.getElementById('topbarAvatar'), currentUser);
    document.getElementById('sidebarUserName').textContent = currentUser.name;
    document.getElementById('sidebarUserRole').textContent = currentUser.role;
    document.getElementById('topbarRoleBadge').textContent = currentUser.role;
    document.getElementById('menuUserName').textContent = currentUser.name;
    document.getElementById('menuUserEmail').textContent = currentUser.email;

    document.getElementById('navTaskCount').textContent = data.tasks.length;
    document.getElementById('navProjectCount').textContent = data.projects.length;
    document.getElementById('navTeamCount').textContent = currentUser.role === 'Employee' ? data.teams.length : data.team.length;
    document.getElementById('navRatingCount').textContent = data.ratings.length;

    const isAdmin = currentUser.role === 'Admin';
    const isManager = currentUser.role === 'Manager';
    document.getElementById('openNewProjectBtn').style.display = isAdmin || isManager ? 'inline-flex' : 'none';
    document.getElementById('openNewMemberBtn').style.display = isAdmin ? 'inline-flex' : 'none';
    document.getElementById('openNewTeamBtn').style.display = isAdmin || isManager ? 'inline-flex' : 'none';
    document.getElementById('teamDirectorySection').style.display = isAdmin || isManager ? 'flex' : 'none';
    document.getElementById('teamsSectionTitle').textContent = isAdmin ? 'All Teams' : 'My Teams';
    document.getElementById('teamsSectionSubtitle').textContent = isAdmin
      ? 'Create teams, assign managers, and manage employees across WorkSphere'
      : isManager
        ? 'Create and manage teams you lead'
        : 'Read-only view of teams you belong to';
  }

  function updateHeaderTitles() {
    const titleEl = document.getElementById('topbarTitle');
    const subEl = document.getElementById('topbarSubtitle');
    const titles = {
      dashboard: [`${currentUser.role} Dashboard`, 'Live data from Spring Boot + PostgreSQL'],
      kanban: ['Kanban Board', 'Drag cards or use move buttons to update tasks'],
      projects: ['Projects', 'Manage project timelines, progress, and team assignments'],
      team: ['Team Directory', 'View and manage registered workspace members'],
      performance: ['Performance & Ratings', 'Track real performance metrics and 5-star reviews'],
      help: ['Employee Help & Support', 'Request help, assist teammates, chat live, and review completed sessions'],
      settings: ['Profile & Settings', 'Manage your photo, details, security, and preferences']
    };
    const [t, s] = titles[currentView] || titles.dashboard;
    titleEl.textContent = t;
    subEl.textContent = s;
  }

  function renderActiveView() {
    updateHeaderTitles();
    if (currentView === 'dashboard') renderDashboard();
    if (currentView === 'kanban') renderKanban();
    if (currentView === 'projects') renderProjects();
    if (currentView === 'team') renderTeam();
    if (currentView === 'performance') renderPerformance();
    if (currentView === 'help' && window.WorkSphereHelp) {
      window.WorkSphereHelp.onViewShown({ currentUser, projects: data.projects, showToast, handleApiError });
    }
    if (currentView === 'settings') {
      renderSettings();
      if (window.WorkSphereHelp && currentUser) window.WorkSphereHelp.loadProfileRatingCard(currentUser.id);
    }
  }

  function switchView(viewName) {
    if (currentView === 'help' && viewName !== 'help' && window.WorkSphereHelp) {
      window.WorkSphereHelp.onViewHidden();
    }
    currentView = viewName;
    document.querySelectorAll('.nav-item[data-view]').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.view === viewName);
    });
    document.querySelectorAll('.view-section').forEach((sec) => {
      sec.classList.toggle('active', sec.id === `view-${viewName}`);
    });
    closeMobileSidebar();
    renderActiveView();
  }

  function renderNotifications() {
    const list = document.getElementById('notifList');
    if (!data.activities.length) {
      list.innerHTML = `<div class="empty-state" style="padding:22px 14px;"><i class="fa-regular fa-bell-slash"></i><p>No updates yet</p></div>`;
      return;
    }
    list.innerHTML = data.activities.slice(0, 6).map((a) => `
      <div class="notif-item">
        <i class="fa-solid ${escapeHtml(a.icon)}"></i>
        <div>
          <strong>${escapeHtml(a.actor)} ${escapeHtml(a.action)} ${escapeHtml(a.target)}</strong>
          <span>${escapeHtml(formatTimeAgo(a.createdAt))}</span>
        </div>
      </div>`).join('');
  }

  function buildKpi(label, value, meta, icon, color, metaTone) {
    return `
      <div class="kpi-card">
        <div>
          <div class="kpi-label">${escapeHtml(label)}</div>
          <div class="kpi-value">${escapeHtml(value)}</div>
          <span class="kpi-meta ${metaTone || ''}">${escapeHtml(meta)}</span>
        </div>
        <div class="kpi-icon ${color}"><i class="fa-solid ${icon}"></i></div>
      </div>`;
  }

  function buildDonut(tasks) {
    const total = tasks.length;
    const done = tasks.filter((t) => t.status === 'done').length;
    const prog = tasks.filter((t) => t.status === 'progress').length;
    const todo = tasks.filter((t) => t.status === 'todo').length;
    const donePct = total ? Math.round((done / total) * 100) : 0;
    const progPct = total ? Math.round((prog / total) * 100) : 0;
    const todoPct = total ? Math.max(0, 100 - donePct - progPct) : 0;
    const bg = total
      ? `conic-gradient(#0d9488 0% ${donePct}%, #2563eb ${donePct}% ${donePct + progPct}%, #cbd5e1 ${donePct + progPct}% 100%)`
      : '#e2e8f0';

    return `
      <div class="overview-donut-wrap">
        <div class="donut-chart" style="background:${bg};">
          <div class="donut-hole"><strong>${donePct}%</strong><span>Completed</span></div>
        </div>
        <div class="donut-legend">
          <div class="legend-row">
            <div class="legend-meta"><span><i class="legend-dot" style="background:#0d9488;"></i>Done</span><strong>${done} (${donePct}%)</strong></div>
            <div class="progress-track"><div class="progress-fill" style="width:${donePct}%;"></div></div>
          </div>
          <div class="legend-row">
            <div class="legend-meta"><span><i class="legend-dot" style="background:#2563eb;"></i>In Progress</span><strong>${prog} (${progPct}%)</strong></div>
            <div class="progress-track"><div class="progress-fill is-blue" style="width:${progPct}%;"></div></div>
          </div>
          <div class="legend-row">
            <div class="legend-meta"><span><i class="legend-dot" style="background:#94a3b8;"></i>To Do</span><strong>${todo} (${todoPct}%)</strong></div>
            <div class="progress-track"><div class="progress-fill" style="width:${todoPct}%; background:#94a3b8;"></div></div>
          </div>
        </div>
      </div>`;
  }

  // ---------- 1. DASHBOARD VIEW ----------
  function renderDashboard() {
    const el = document.getElementById('view-dashboard');
    const d = data.dashboard || {};
    const canCreateProj = currentUser.role === 'Admin' || currentUser.role === 'Manager';

    let kpisHtml = '';
    if (currentUser.role === 'Admin') {
      kpisHtml =
        buildKpi('Total Projects', d.totalProjects ?? data.projects.length, `${d.totalTeams ?? data.teams.length} teams`, 'fa-folder-open', 'teal') +
        buildKpi('Total Employees', d.totalEmployees ?? 0, `of ${d.totalUsers ?? data.team.length} users`, 'fa-users', 'blue', 'muted') +
        buildKpi('Total Managers', d.totalManagers ?? 0, 'Leading squads', 'fa-briefcase', 'navy', 'muted') +
        buildKpi('Completed Tasks', d.completedTasks ?? 0, `${d.pendingTasks ?? 0} pending`, 'fa-circle-check', 'emerald');
    } else if (currentUser.role === 'Manager') {
      kpisHtml =
        buildKpi('My Teams', d.myTeams ?? data.teams.length, `${d.totalTeamMembers ?? 0} team members`, 'fa-people-group', 'navy', 'muted') +
        buildKpi('Assigned Projects', d.assignedProjects ?? 0, 'Managed by you', 'fa-briefcase', 'teal') +
        buildKpi('Pending Tasks', d.pendingTasks ?? 0, `${d.overdueTasks ?? 0} overdue`, 'fa-hourglass-half', 'amber', 'warn') +
        buildKpi('Completed Tasks', d.completedTasks ?? 0, `of ${d.totalTasks ?? 0} total`, 'fa-circle-check', 'emerald');
    } else {
      kpisHtml =
        buildKpi('My Assigned Tasks', d.myAssignedTasks ?? 0, `${d.myProjects ?? 0} projects`, 'fa-list-check', 'teal') +
        buildKpi('Pending Tasks', d.pendingTasks ?? 0, 'To Do', 'fa-clock', 'navy', 'muted') +
        buildKpi('In Progress Tasks', d.inProgressTasks ?? 0, 'Active now', 'fa-spinner', 'blue') +
        buildKpi('My Teams', d.myTeams ?? data.teams.length, `Rating: ${Number(d.myPerformanceRating || 0).toFixed(1)}/5`, 'fa-people-group', 'emerald');
    }

    const teamsSummaryHtml = data.teams.length
      ? `<div class="row-list">${data.teams.slice(0, 4).map((tm) => `
          <div class="list-item-row">
            <div class="list-item-main">
              <div class="activity-icon teal"><i class="fa-solid fa-people-group"></i></div>
              <div class="list-item-text">
                <strong>#${tm.id} ${escapeHtml(tm.name)}</strong>
                <span>Manager: ${escapeHtml(tm.managerName)} &bull; ${tm.members.length} member${tm.members.length === 1 ? '' : 's'}</span>
              </div>
            </div>
            ${renderAvatarStack(tm.members)}
          </div>`).join('')}</div>`
      : `<div class="empty-state" style="padding:22px 14px;"><i class="fa-solid fa-people-group"></i><h4>No teams yet</h4><p>${canCreateProj ? 'Create a team from the Team page to organize members.' : 'Teams you belong to will appear here.'}</p></div>`;

    const myRecentReviewsHtml = currentUser.role === 'Employee'
      ? `<div class="card">
          <div class="card-header"><div><h3 class="card-title"><i class="fa-solid fa-star" style="color:#f59e0b;"></i> My Performance Feedback</h3><p class="card-subtitle">Your own reviews and self-assessments</p></div><button type="button" class="btn btn-ghost btn-sm" data-goto="performance">View All</button></div>
          <div class="card-body">${data.ratings.length
            ? `<div class="row-list">${data.ratings.slice(0, 3).map((r) => `
                <div class="list-item-row">
                  <div class="list-item-main">
                    <div class="activity-icon amber"><i class="fa-solid fa-star"></i></div>
                    <div class="list-item-text">
                      <strong>${escapeHtml(r.category)} &bull; ${r.rating.toFixed(1)}/5</strong>
                      <span>${escapeHtml(r.feedback)} — ${escapeHtml(r.reviewerName)}</span>
                    </div>
                  </div>
                </div>`).join('')}</div>`
            : `<div class="empty-state" style="padding:22px 14px;"><i class="fa-regular fa-star"></i><p>No performance feedback yet.</p></div>`}</div>
        </div>`
      : '';

    const recentProjects = data.projects.length
      ? `<div class="table-responsive"><table class="data-table"><thead><tr><th>Project</th><th>Progress</th><th>Deadline</th><th>Status</th></tr></thead><tbody>
          ${data.projects.slice(0, 5).map((p) => `
            <tr>
              <td><span class="table-project-name">${escapeHtml(p.name)}</span><small style="color:var(--text-muted);">Lead: ${escapeHtml(p.managerName)}</small></td>
              <td class="table-progress-cell"><div class="progress-track"><div class="progress-fill ${progressColorClass(p.progress)}" style="width:${p.progress}%;"></div></div><small>${p.progress}%</small></td>
              <td>${escapeHtml(formatDate(p.deadline))}</td>
              <td><span class="badge ${statusBadgeClass(p.status)}">${escapeHtml(p.status)}</span></td>
            </tr>`).join('')}
        </tbody></table></div>`
      : `<div class="empty-state"><i class="fa-regular fa-folder-open"></i><h4>No projects yet</h4><p>${canCreateProj ? 'Create your first project to get started.' : 'Projects assigned to you will appear here.'}</p></div>`;

    const myTasks = data.tasks.filter((t) => currentUser.role !== 'Employee' || String(t.assigneeId) === String(currentUser.id));
    const deadlines = myTasks.filter((t) => t.status !== 'done').sort((a, b) => new Date(a.dueDate) - new Date(b.dueDate)).slice(0, 5);
    const deadlineHtml = deadlines.length
      ? `<div class="row-list">${deadlines.map((t) => {
          const days = getDaysUntil(t.dueDate);
          const lbl = days < 0 ? 'Overdue' : days <= 4 ? 'Due Soon' : `In ${days}d`;
          const cls = days < 0 ? 'badge-danger' : days <= 4 ? 'badge-warning' : 'badge-info';
          return `<div class="list-item-row"><div class="list-item-main"><div class="activity-icon ${days <= 4 ? 'amber' : 'blue'}"><i class="fa-regular fa-calendar"></i></div><div class="list-item-text"><strong>${escapeHtml(t.title)}</strong><span>${escapeHtml(t.projectName)} &bull; Due ${escapeHtml(formatDate(t.dueDate))}</span></div></div><span class="badge ${cls} no-dot">${lbl}</span></div>`;
        }).join('')}</div>`
      : `<div class="empty-state" style="padding:26px 14px;"><i class="fa-regular fa-calendar-check"></i><h4>No pending deadlines</h4><p>All clear right now.</p></div>`;

    el.innerHTML = `
      <div class="welcome-banner">
        <div class="welcome-text">
          <h2>Welcome, ${escapeHtml(currentUser.name.split(' ')[0])}</h2>
          <p>Connected live to your WorkSphere PostgreSQL backend.</p>
        </div>
        <div class="welcome-actions">
          <button type="button" class="btn btn-primary btn-sm" data-action="new-task"><i class="fa-solid fa-plus"></i> New Task</button>
          ${canCreateProj ? `<button type="button" class="btn btn-secondary btn-sm" data-action="new-project"><i class="fa-solid fa-folder-plus"></i> New Project</button>` : ''}
        </div>
      </div>
      <div class="kpi-grid">${kpisHtml}</div>
      <div class="dashboard-grid">
        <div class="card">
          <div class="card-header"><div><h3 class="card-title"><i class="fa-solid fa-diagram-project" style="color:var(--teal-600);"></i> Projects</h3><p class="card-subtitle">Live projects from server</p></div><button type="button" class="btn btn-ghost btn-sm" data-goto="projects">View All</button></div>
          ${recentProjects}
        </div>
        <div class="card">
          <div class="card-header"><div><h3 class="card-title"><i class="fa-solid fa-chart-pie" style="color:var(--teal-600);"></i> Task Overview</h3><p class="card-subtitle">Kanban distribution</p></div><button type="button" class="btn btn-ghost btn-sm" data-goto="kanban">Open Board</button></div>
          <div class="card-body">${buildDonut(data.tasks)}</div>
        </div>
      </div>
      <div class="dashboard-grid">
        <div class="card">
          <div class="card-header"><div><h3 class="card-title"><i class="fa-solid fa-people-group" style="color:var(--teal-600);"></i> ${currentUser.role === 'Admin' ? 'Workspace Teams' : 'My Teams'}</h3><p class="card-subtitle">${currentUser.role === 'Employee' ? 'Your assigned team details' : 'Active teams and managers'}</p></div><button type="button" class="btn btn-ghost btn-sm" data-goto="team">Manage Teams</button></div>
          <div class="card-body">${teamsSummaryHtml}</div>
        </div>
        <div class="card">
          <div class="card-header"><div><h3 class="card-title"><i class="fa-regular fa-calendar-days" style="color:var(--teal-600);"></i> Upcoming Deadlines</h3><p class="card-subtitle">Nearest pending tasks</p></div></div>
          <div class="card-body">${deadlineHtml}</div>
        </div>
      </div>
      ${myRecentReviewsHtml}`;
  }

  // ---------- 2. KANBAN BOARD ----------
  function getAssignablePool() {
    return (data.assignableMembers && data.assignableMembers.length) ? data.assignableMembers : data.team;
  }

  function populateTaskOptions() {
    const assigneeSelect = document.getElementById('taskAssignee');
    const filterAssignee = document.getElementById('kanbanAssigneeFilter');
    const projectSelect = document.getElementById('taskProject');
    const prevFilter = filterAssignee.value || 'All';
    // Match backend RBAC: Admin assigns to any active user; Manager assigns to team/project members; Employee assigns to self
    const pool = currentUser.role === 'Admin' ? getAssignablePool() : data.team;

    assigneeSelect.innerHTML = pool.map((m) => `<option value="${m.id}">${escapeHtml(m.name)} (${escapeHtml(m.role)})</option>`).join('');
    filterAssignee.innerHTML = `<option value="All">All Assignees</option>` + pool.map((m) => `<option value="${m.id}">${escapeHtml(m.name)}</option>`).join('');
    filterAssignee.value = pool.some((m) => String(m.id) === prevFilter) ? prevFilter : 'All';
    projectSelect.innerHTML = `<option value="">General (No Project)</option>` + data.projects.map((p) => `<option value="${p.id}">${escapeHtml(p.name)}</option>`).join('');
  }

  function renderKanban() {
    populateTaskOptions();
    const search = document.getElementById('kanbanSearch').value.trim().toLowerCase();
    const priority = document.getElementById('kanbanPriorityFilter').value;
    const assignee = document.getElementById('kanbanAssigneeFilter').value;
    const hasFilters = Boolean(search) || priority !== 'All' || assignee !== 'All';

    const filtered = data.tasks.filter((t) =>
      (!search || t.title.toLowerCase().includes(search) || (t.description || '').toLowerCase().includes(search)) &&
      (priority === 'All' || t.priority === priority) &&
      (assignee === 'All' || String(t.assigneeId) === assignee)
    );

    ['todo', 'progress', 'done'].forEach((col) => {
      const colTasks = filtered.filter((t) => t.status === col);
      document.getElementById(`count-${col}`).textContent = colTasks.length;
      const box = document.getElementById(`col-${col}`);

      if (!colTasks.length) {
        const emptyLabel = !data.tasks.length
          ? 'No tasks yet'
          : hasFilters
            ? 'No matching tasks'
            : 'No tasks in this column';
        box.innerHTML = `<div class="empty-state" style="padding:28px 12px;"><i class="fa-regular fa-clipboard"></i><p>${emptyLabel}</p></div>`;
        return;
      }

      box.innerHTML = colTasks.map((t) => {
        const urgent = t.status !== 'done' && t.dueDate && getDaysUntil(t.dueDate) <= 3;
        const prevCol = col === 'progress' ? 'todo' : col === 'done' ? 'progress' : null;
        const nextCol = col === 'todo' ? 'progress' : col === 'progress' ? 'done' : null;
        return `
          <article class="task-card" draggable="true" data-task-id="${t.id}">
            <div class="task-card-top">
              <span class="badge ${priorityBadgeClass(t.priority)}">${escapeHtml(t.priority)}</span>
              <div class="task-card-actions">
                <button type="button" class="task-mini-btn" data-edit-task="${t.id}" title="Edit"><i class="fa-regular fa-pen-to-square"></i></button>
                <button type="button" class="task-mini-btn delete" data-delete-task="${t.id}" title="Delete"><i class="fa-regular fa-trash-can"></i></button>
              </div>
            </div>
            <h4>${escapeHtml(t.title)}</h4>
            <p>${escapeHtml(t.description)}</p>
            <span class="task-project-tag"><i class="fa-regular fa-folder"></i> ${escapeHtml(t.projectName)}</span>
            <div class="task-card-footer">
              <div class="task-assignee">${renderAvatar(t.assignee, 'avatar-sm')}<span>${escapeHtml(t.assignee ? t.assignee.name.split(' ')[0] : 'Unassigned')}</span></div>
              <span class="task-due ${urgent ? 'urgent' : ''}"><i class="fa-regular fa-calendar"></i> ${escapeHtml(formatShortDate(t.dueDate))}</span>
            </div>
            <div class="task-move-bar">
              ${prevCol ? `<button type="button" class="move-btn" data-move-task="${t.id}" data-target="${prevCol}"><i class="fa-solid fa-arrow-left"></i> ${taskStatusLabel(prevCol)}</button>` : ''}
              ${nextCol ? `<button type="button" class="move-btn" data-move-task="${t.id}" data-target="${nextCol}">${taskStatusLabel(nextCol)} <i class="fa-solid fa-arrow-right"></i></button>` : ''}
            </div>
          </article>`;
      }).join('');
    });

    document.querySelectorAll('.task-card').forEach((card) => {
      card.addEventListener('dragstart', (e) => {
        draggedTaskId = card.dataset.taskId;
        card.classList.add('dragging');
        e.dataTransfer.effectAllowed = 'move';
      });
      card.addEventListener('dragend', () => {
        draggedTaskId = null;
        card.classList.remove('dragging');
        document.querySelectorAll('.kanban-column').forEach((c) => c.classList.remove('drag-over'));
      });
    });
  }

  document.querySelectorAll('.kanban-column').forEach((col) => {
    col.addEventListener('dragover', (e) => { e.preventDefault(); col.classList.add('drag-over'); });
    col.addEventListener('dragleave', (e) => { if (!col.contains(e.relatedTarget)) col.classList.remove('drag-over'); });
    col.addEventListener('drop', (e) => {
      e.preventDefault();
      col.classList.remove('drag-over');
      if (draggedTaskId) moveTask(draggedTaskId, col.dataset.status);
    });
  });

  async function moveTask(taskId, newStatus) {
    const key = String(taskId);
    if (movingTaskIds.has(key)) return;
    const task = data.tasks.find((t) => String(t.id) === key);
    if (!task || task.status === newStatus) return;

    const prevStatus = task.status;
    movingTaskIds.add(key);

    // Optimistic UI update so moving feels instantaneous
    task.status = newStatus;
    recomputeLocalDashboard();
    syncUserUI();
    renderKanban();

    try {
      const updatedRaw = await api.request(`/tasks/${task.id}`, {
        method: 'PUT',
        body: JSON.stringify({
          title: task.title,
          description: task.description,
          priority: api.taskPriorityToApi(task.priority),
          status: api.taskStatusToApi(newStatus),
          dueDate: task.dueDate,
          assigneeId: task.assigneeId || null,
          projectId: task.projectId ? Number(task.projectId) : null,
          clearProject: !task.projectId
        })
      });
      const updated = normalizeTask(updatedRaw);
      data.tasks = data.tasks.map((t) => (String(t.id) === key ? updated : t));
      syncProjectTaskCounts();
      recomputeLocalDashboard();
      syncUserUI();
      if (currentView === 'kanban') renderKanban();
      else if (currentView === 'dashboard') renderDashboard();
      addLocalActivity(currentUser.name, 'moved', `${task.title} → ${taskStatusLabel(newStatus)}`, 'fa-arrow-right-arrow-left', 'emerald');
      showToast(`Task moved to ${taskStatusLabel(newStatus)}`);
      refreshDashboardStatsInBackground();
    } catch (err) {
      // Revert optimistic move on failure
      task.status = prevStatus;
      recomputeLocalDashboard();
      syncUserUI();
      renderActiveView();
      handleApiError(err);
    } finally {
      movingTaskIds.delete(key);
    }
  }

  function openTaskModal(defaultStatus, task) {
    populateTaskOptions();
    document.getElementById('taskForm').reset();
    if (task) {
      document.getElementById('taskModalTitle').textContent = 'Edit Task';
      document.getElementById('saveTaskBtn').innerHTML = '<i class="fa-solid fa-check"></i> Update Task';
      document.getElementById('taskId').value = task.id;
      document.getElementById('taskTitle').value = task.title;
      document.getElementById('taskDescription').value = task.description;
      document.getElementById('taskPriority').value = task.priority;
      document.getElementById('taskStatus').value = task.status;
      document.getElementById('taskAssignee').value = task.assigneeId || currentUser.id;
      document.getElementById('taskDueDate').value = task.dueDate;
      document.getElementById('taskProject').value = task.projectId || '';
    } else {
      document.getElementById('taskModalTitle').textContent = 'Create New Task';
      document.getElementById('saveTaskBtn').innerHTML = '<i class="fa-solid fa-plus"></i> Save Task';
      document.getElementById('taskId').value = '';
      document.getElementById('taskStatus').value = defaultStatus || 'todo';
      const nextWeek = new Date();
      nextWeek.setDate(nextWeek.getDate() + 7);
      document.getElementById('taskDueDate').value = nextWeek.toISOString().split('T')[0];
      document.getElementById('taskAssignee').value = currentUser.id;
    }
    openModal('taskModal');
  }

  document.getElementById('taskForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const saveBtn = document.getElementById('saveTaskBtn');
    const id = document.getElementById('taskId').value;
    const projectVal = document.getElementById('taskProject').value;
    const payload = {
      title: document.getElementById('taskTitle').value.trim(),
      description: document.getElementById('taskDescription').value.trim(),
      priority: api.taskPriorityToApi(document.getElementById('taskPriority').value),
      status: api.taskStatusToApi(document.getElementById('taskStatus').value),
      dueDate: document.getElementById('taskDueDate').value,
      assigneeId: Number(document.getElementById('taskAssignee').value) || currentUser.id,
      projectId: projectVal ? Number(projectVal) : null,
      clearProject: !projectVal
    };
    await withButtonBusy(saveBtn, id ? 'Updating...' : 'Saving...', async () => {
      try {
        if (id) {
          const updatedRaw = await api.request(`/tasks/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
          const updated = normalizeTask(updatedRaw);
          data.tasks = data.tasks.map((t) => (String(t.id) === String(id) ? updated : t));
          addLocalActivity(currentUser.name, 'updated task', payload.title, 'fa-pen', 'blue');
          showToast('Task updated');
        } else {
          const createdRaw = await api.request('/tasks', { method: 'POST', body: JSON.stringify(payload) });
          data.tasks.push(normalizeTask(createdRaw));
          data.tasks.sort((a, b) => a.id - b.id);
          addLocalActivity(currentUser.name, 'created task', payload.title, 'fa-plus', 'teal');
          showToast('Task created');
        }
        syncProjectTaskCounts();
        recomputeLocalDashboard();
        syncUserUI();
        closeModal('taskModal');
        renderActiveView();
        refreshDashboardStatsInBackground();
      } catch (err) {
        handleApiError(err);
      }
    });
  });

  // ---------- 3. PROJECTS ----------
  function populateProjectOptions(managerId, memberIds, teamId) {
    const mgrSel = document.getElementById('projectManager');
    const teamSel = document.getElementById('projectTeam');
    const pool = getAssignablePool();
    if (currentUser.role === 'Manager') {
      mgrSel.innerHTML = `<option value="${currentUser.id}">${escapeHtml(currentUser.name)} (${escapeHtml(currentUser.role)})</option>`;
      mgrSel.value = currentUser.id;
    } else {
      mgrSel.innerHTML = pool.map((m) => `<option value="${m.id}">${escapeHtml(m.name)} (${escapeHtml(m.role)})</option>`).join('');
      mgrSel.value = managerId || currentUser.id;
    }

    const manageableTeams = currentUser.role === 'Admin'
      ? data.teams
      : data.teams.filter((t) => String(t.managerId) === String(currentUser.id));
    teamSel.innerHTML = `<option value="">No Linked Team</option>` + manageableTeams.map((t) => `<option value="${t.id}">#${t.id} ${escapeHtml(t.name)}</option>`).join('');
    teamSel.value = teamId && manageableTeams.some((t) => String(t.id) === String(teamId)) ? String(teamId) : '';

    const selected = new Set((memberIds || [currentUser.id]).map(String));
    document.getElementById('projectTeamCheckboxes').innerHTML = pool.map((m) => `
      <label><input type="checkbox" value="${m.id}" ${selected.has(String(m.id)) ? 'checked' : ''} /><span>${escapeHtml(m.name)} <small style="color:var(--text-muted);">(${escapeHtml(m.role)})</small></span></label>`).join('');
  }

  function openProjectModal(proj) {
    document.getElementById('projectForm').reset();
    if (proj) {
      document.getElementById('projectModalTitle').textContent = 'Edit Project';
      document.getElementById('saveProjectBtn').innerHTML = '<i class="fa-solid fa-check"></i> Update Project';
      document.getElementById('projectId').value = proj.id;
      document.getElementById('projectName').value = proj.name;
      document.getElementById('projectDescription').value = proj.description;
      document.getElementById('projectStartDate').value = proj.startDate;
      document.getElementById('projectDeadline').value = proj.deadline;
      document.getElementById('projectStatus').value = proj.status;
      document.getElementById('projectProgress').value = proj.progress;
      populateProjectOptions(proj.managerId, proj.teamIds, proj.teamId);
    } else {
      document.getElementById('projectModalTitle').textContent = 'Create New Project';
      document.getElementById('saveProjectBtn').innerHTML = '<i class="fa-solid fa-plus"></i> Create Project';
      document.getElementById('projectId').value = '';
      const today = new Date();
      const end = new Date();
      end.setDate(end.getDate() + 30);
      document.getElementById('projectStartDate').value = today.toISOString().split('T')[0];
      document.getElementById('projectDeadline').value = end.toISOString().split('T')[0];
      document.getElementById('projectProgress').value = 0;
      populateProjectOptions(currentUser.id, [currentUser.id], '');
    }
    openModal('projectModal');
  }

  function renderProjects() {
    const search = document.getElementById('projectSearch').value.trim().toLowerCase();
    const grid = document.getElementById('projectsGrid');
    const canManage = currentUser.role === 'Admin' || currentUser.role === 'Manager';
    const filtered = data.projects.filter((p) =>
      (!search || p.name.toLowerCase().includes(search) || p.description.toLowerCase().includes(search)) &&
      (projectStatusFilter === 'All' || p.status === projectStatusFilter)
    );

    if (!filtered.length) {
      grid.innerHTML = `<div class="empty-state card" style="grid-column:1/-1;"><i class="fa-regular fa-folder-open"></i><h4>${data.projects.length ? 'No matching projects' : 'No projects yet'}</h4><p>${canManage ? 'Create your first project to track progress.' : 'Assigned projects will appear here.'}</p></div>`;
      return;
    }

    grid.innerHTML = filtered.map((p) => `
      <article class="project-card">
        <div class="project-card-top">
          <div class="project-icon"><i class="fa-solid fa-folder-open"></i></div>
          <div class="card-action-group">
            <span class="badge ${statusBadgeClass(p.status)}">${escapeHtml(p.status)}</span>
            ${canManage ? `<button type="button" class="task-mini-btn" data-edit-project="${p.id}" title="Edit"><i class="fa-regular fa-pen-to-square"></i></button><button type="button" class="task-mini-btn delete" data-delete-project="${p.id}" title="Delete"><i class="fa-regular fa-trash-can"></i></button>` : ''}
          </div>
        </div>
        <div><h3>${escapeHtml(p.name)}</h3><p class="project-desc">${escapeHtml(p.description)}</p></div>
        <div><div class="project-progress-row"><span>Progress</span><span>${p.progress}%</span></div><div class="progress-track"><div class="progress-fill ${progressColorClass(p.progress)}" style="width:${p.progress}%;"></div></div></div>
        <div class="project-dates"><div><small>Start Date</small><strong>${escapeHtml(formatDate(p.startDate))}</strong></div><div><small>Deadline</small><strong>${escapeHtml(formatDate(p.deadline))}</strong></div></div>
        <div class="project-card-footer">${renderAvatarStack(p.members)}<span style="font-size:0.78rem; color:var(--text-muted); font-weight:600;"><i class="fa-regular fa-square-check"></i> ${p.taskCount} tasks</span></div>
      </article>`).join('');
  }

  document.getElementById('projectForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const saveBtn = document.getElementById('saveProjectBtn');
    const id = document.getElementById('projectId').value;
    const memberIds = [...document.querySelectorAll('#projectTeamCheckboxes input:checked')].map((cb) => Number(cb.value));
    const startDate = document.getElementById('projectStartDate').value;
    const deadline = document.getElementById('projectDeadline').value;
    if (startDate && deadline && deadline < startDate) {
      return showToast('Deadline cannot be earlier than start date.', 'error');
    }
    const teamVal = document.getElementById('projectTeam').value;
    const payload = {
      name: document.getElementById('projectName').value.trim(),
      description: document.getElementById('projectDescription').value.trim(),
      startDate,
      deadline,
      status: api.projectStatusToApi(document.getElementById('projectStatus').value),
      progress: Math.min(100, Math.max(0, Number(document.getElementById('projectProgress').value) || 0)),
      managerId: Number(document.getElementById('projectManager').value) || currentUser.id,
      teamId: teamVal ? Number(teamVal) : null,
      memberIds
    };
    await withButtonBusy(saveBtn, id ? 'Updating...' : 'Creating...', async () => {
      try {
        if (id) {
          const updatedRaw = await api.request(`/projects/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
          const updated = normalizeProject(updatedRaw);
          data.projects = data.projects.map((p) => (String(p.id) === String(id) ? updated : p));
          // Keep task projectName labels in sync immediately
          data.tasks.forEach((t) => {
            if (String(t.projectId) === String(updated.id)) t.projectName = updated.name;
          });
          // Ensure newly assigned members appear in data.team immediately
          (updated.members || []).forEach((m) => {
            if (!data.team.some((u) => String(u.id) === String(m.id))) {
              data.team.push({ ...m, projects: [] });
            }
          });
          data.team.sort((a, b) => a.id - b.id);
          addLocalActivity(currentUser.name, 'updated project', payload.name, 'fa-pen', 'blue');
          showToast('Project updated');
        } else {
          const createdRaw = await api.request('/projects', { method: 'POST', body: JSON.stringify(payload) });
          const created = normalizeProject(createdRaw);
          data.projects.push(created);
          data.projects.sort((a, b) => a.id - b.id);
          (created.members || []).forEach((m) => {
            if (!data.team.some((u) => String(u.id) === String(m.id))) {
              data.team.push({ ...m, projects: [] });
            }
          });
          data.team.sort((a, b) => a.id - b.id);
          addLocalActivity(currentUser.name, 'created project', payload.name, 'fa-folder-plus', 'teal');
          showToast('Project created');
        }
        syncMemberProjectNames();
        syncProjectTaskCounts();
        recomputeLocalDashboard();
        syncUserUI();
        closeModal('projectModal');
        renderActiveView();
        refreshDashboardStatsInBackground();
      } catch (err) {
        handleApiError(err);
      }
    });
  });

  // ---------- 4. TEAM MANAGEMENT & DIRECTORY ----------
  function populateTeamOptions(managerId, memberIds) {
    const mgrSel = document.getElementById('teamManager');
    const pool = getAssignablePool();
    if (currentUser.role === 'Manager') {
      mgrSel.innerHTML = `<option value="${currentUser.id}">${escapeHtml(currentUser.name)} (${escapeHtml(currentUser.role)})</option>`;
      mgrSel.value = currentUser.id;
    } else {
      const managers = pool.filter((m) => m.role === 'Manager' || m.role === 'Admin');
      const list = managers.length ? managers : pool;
      mgrSel.innerHTML = list.map((m) => `<option value="${m.id}">${escapeHtml(m.name)} (${escapeHtml(m.role)})</option>`).join('');
      mgrSel.value = managerId || currentUser.id;
    }

    const selected = new Set((memberIds || [currentUser.id]).map(String));
    document.getElementById('teamMemberCheckboxes').innerHTML = pool.map((m) => `
      <label><input type="checkbox" value="${m.id}" ${selected.has(String(m.id)) ? 'checked' : ''} /><span>${escapeHtml(m.name)} <small style="color:var(--text-muted);">(${escapeHtml(m.role)})</small></span></label>`).join('');
  }

  function openTeamModal(team) {
    document.getElementById('teamForm').reset();
    if (team) {
      document.getElementById('teamModalTitle').textContent = `Edit Team #${team.id}`;
      document.getElementById('saveTeamBtn').innerHTML = '<i class="fa-solid fa-check"></i> Update Team';
      document.getElementById('teamId').value = team.id;
      document.getElementById('teamName').value = team.name;
      document.getElementById('teamDescription').value = team.description || '';
      populateTeamOptions(team.managerId, team.memberIds);
    } else {
      document.getElementById('teamModalTitle').textContent = 'Create New Team';
      document.getElementById('saveTeamBtn').innerHTML = '<i class="fa-solid fa-people-group"></i> Create Team';
      document.getElementById('teamId').value = '';
      populateTeamOptions(currentUser.id, [currentUser.id]);
    }
    openModal('teamModal');
  }

  function renderTeams() {
    const grid = document.getElementById('teamsGrid');
    const isAdmin = currentUser.role === 'Admin';
    const isManager = currentUser.role === 'Manager';
    if (!data.teams.length) {
      grid.innerHTML = `<div class="empty-state card" style="grid-column:1/-1; padding:32px 18px;">
        <i class="fa-solid fa-people-group"></i>
        <h4>${isAdmin ? 'No teams created yet' : 'No teams assigned yet'}</h4>
        <p>${isAdmin || isManager ? 'Click "New Team" to create a team and assign members.' : 'Once an Admin or Manager adds you to a team, its details will appear here.'}</p>
      </div>`;
      return;
    }

    grid.innerHTML = data.teams.map((tm) => {
      const canManage = isAdmin || (isManager && String(tm.managerId) === String(currentUser.id));
      const memberChips = tm.members.length
        ? tm.members.map((m) => `<span class="project-chip">${escapeHtml(m.name)} (${escapeHtml(m.role)})</span>`).join('')
        : '<span style="font-size:0.78rem; color:var(--text-light);">No members yet</span>';
      return `
        <article class="team-group-card">
          <div class="team-group-head">
            <div>
              <span class="team-id-pill">Team ID #${tm.id}</span>
              <h3>${escapeHtml(tm.name)}</h3>
            </div>
            <div class="card-action-group">
              ${canManage ? `<button type="button" class="task-mini-btn" data-edit-team="${tm.id}" title="Edit Team"><i class="fa-regular fa-pen-to-square"></i></button><button type="button" class="task-mini-btn delete" data-delete-team="${tm.id}" title="Delete Team"><i class="fa-regular fa-trash-can"></i></button>` : '<span class="badge badge-slate no-dot">Read-only</span>'}
            </div>
          </div>
          <p class="team-group-desc">${escapeHtml(tm.description || 'No description provided.')}</p>
          <div class="team-meta-row">
            <div class="team-manager-chip">${renderAvatar(tm.manager, 'avatar-sm')}<span>Manager: ${escapeHtml(tm.managerName)}</span></div>
            <span><i class="fa-regular fa-calendar"></i> Created ${escapeHtml(formatIsoDate(tm.createdAt))}</span>
          </div>
          <div>
            <div class="team-projects-label">Team Members (${tm.members.length})</div>
            <div class="tag-list">${memberChips}</div>
          </div>
          <div class="team-group-footer">
            ${renderAvatarStack(tm.members)}
            <span><i class="fa-regular fa-folder-open"></i> ${(tm.projectIds || []).length} linked project${(tm.projectIds || []).length === 1 ? '' : 's'}</span>
          </div>
        </article>`;
    }).join('');
  }

  document.getElementById('teamForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const saveBtn = document.getElementById('saveTeamBtn');
    const id = document.getElementById('teamId').value;
    const memberIds = [...new Set([...document.querySelectorAll('#teamMemberCheckboxes input:checked')].map((cb) => Number(cb.value)))];
    const payload = {
      name: document.getElementById('teamName').value.trim(),
      description: document.getElementById('teamDescription').value.trim(),
      managerId: Number(document.getElementById('teamManager').value) || currentUser.id,
      memberIds
    };
    await withButtonBusy(saveBtn, id ? 'Updating...' : 'Creating...', async () => {
      try {
        if (id) {
          const updatedRaw = await api.request(`/teams/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
          const updated = normalizeTeam(updatedRaw);
          data.teams = data.teams.map((t) => (String(t.id) === String(id) ? updated : t));
          (updated.members || []).forEach((m) => {
            if (!data.team.some((u) => String(u.id) === String(m.id))) data.team.push({ ...m, projects: [] });
          });
          data.team.sort((a, b) => a.id - b.id);
          addLocalActivity(currentUser.name, 'updated team', payload.name, 'fa-people-group', 'blue');
          showToast('Team updated!');
        } else {
          const createdRaw = await api.request('/teams', { method: 'POST', body: JSON.stringify(payload) });
          const created = normalizeTeam(createdRaw);
          data.teams.push(created);
          data.teams.sort((a, b) => a.id - b.id);
          (created.members || []).forEach((m) => {
            if (!data.team.some((u) => String(u.id) === String(m.id))) data.team.push({ ...m, projects: [] });
          });
          data.team.sort((a, b) => a.id - b.id);
          addLocalActivity(currentUser.name, 'created team', payload.name, 'fa-people-group', 'teal');
          showToast('Team created!');
        }
        recomputeLocalDashboard();
        syncUserUI();
        closeModal('teamModal');
        renderActiveView();
        refreshDashboardStatsInBackground();
      } catch (err) {
        handleApiError(err);
      }
    });
  });

  function openMemberModal(member) {
    document.getElementById('memberForm').reset();
    const pwGroup = document.getElementById('memberPasswordGroup');
    if (member) {
      document.getElementById('memberModalTitle').textContent = 'Edit Team Member';
      document.getElementById('saveMemberBtn').innerHTML = '<i class="fa-solid fa-check"></i> Update Member';
      document.getElementById('memberId').value = member.id;
      document.getElementById('memberName').value = member.name;
      document.getElementById('memberEmail').value = member.email;
      document.getElementById('memberRole').value = member.role;
      document.getElementById('memberTitle').value = member.title || '';
      document.getElementById('memberProjects').value = (member.projects || []).join(', ');
      pwGroup.style.display = currentUser.role === 'Admin' ? 'flex' : 'none';
      document.getElementById('memberPassword').required = false;
    } else {
      document.getElementById('memberModalTitle').textContent = 'Add Team Member';
      document.getElementById('saveMemberBtn').innerHTML = '<i class="fa-solid fa-user-plus"></i> Add Member';
      document.getElementById('memberId').value = '';
      pwGroup.style.display = 'flex';
      document.getElementById('memberPassword').required = true;
    }
    openModal('memberModal');
  }

  function renderTeam() {
    renderTeams();
    if (currentUser.role === 'Employee') {
      document.getElementById('teamGrid').innerHTML = '';
      return;
    }
    const search = document.getElementById('teamSearch').value.trim().toLowerCase();
    const grid = document.getElementById('teamGrid');
    const isAdmin = currentUser.role === 'Admin';
    const filtered = data.team.filter((m) =>
      (!search || m.name.toLowerCase().includes(search) || m.email.toLowerCase().includes(search) || (m.title || '').toLowerCase().includes(search)) &&
      (teamRoleFilter === 'All' || m.role === teamRoleFilter)
    );

    if (!filtered.length) {
      grid.innerHTML = `<div class="empty-state card" style="grid-column:1/-1;"><i class="fa-solid fa-users-slash"></i><h4>No team members found</h4></div>`;
      return;
    }

    grid.innerHTML = filtered.map((m) => {
      const isSelf = String(m.id) === String(currentUser.id);
      const stats = getMemberRatingStats(m.id);
      const chips = (m.projects || []).length
        ? m.projects.map((n) => `<span class="project-chip">${escapeHtml(n)}</span>`).join('')
        : `<span style="font-size:0.78rem; color:var(--text-light);">No projects assigned</span>`;
      return `
        <article class="team-card">
          <div class="team-card-header">
            ${renderAvatar(m, 'avatar-lg')}
            <div class="team-card-info"><h3>${escapeHtml(m.name)} ${isSelf ? '<small style="color:var(--teal-600);">(You)</small>' : ''}</h3><p>${escapeHtml(m.title)}</p></div>
            <span class="badge ${roleBadgeClass(m.role)} no-dot">${escapeHtml(m.role)}</span>
          </div>
          <div class="team-email"><i class="fa-regular fa-envelope"></i><span>${escapeHtml(m.email)}</span></div>
          <div><div class="team-projects-label">Assigned Projects</div><div class="tag-list">${chips}</div></div>
          <div class="team-card-footer">
            <div style="display:flex; align-items:center; gap:8px;">
              <span style="font-size:0.75rem; color:var(--text-muted);">${data.tasks.filter((t) => String(t.assigneeId) === String(m.id)).length} tasks</span>
              ${stats.count ? `<span class="team-rating-pill"><i class="fa-solid fa-star"></i> ${stats.avg.toFixed(1)}</span>` : ''}
            </div>
            <div class="card-action-group">
              <button type="button" class="task-mini-btn" data-rate-member="${m.id}" title="Rate" style="color:#d97706;"><i class="fa-solid fa-star"></i></button>
              ${isAdmin ? `<button type="button" class="task-mini-btn" data-edit-member="${m.id}" title="Edit"><i class="fa-regular fa-pen-to-square"></i></button>` : ''}
              ${isAdmin && !isSelf ? `<button type="button" class="task-mini-btn delete" data-delete-member="${m.id}" title="Delete"><i class="fa-regular fa-trash-can"></i></button>` : ''}
            </div>
          </div>
        </article>`;
    }).join('');
  }

  document.getElementById('memberForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const saveBtn = document.getElementById('saveMemberBtn');
    const id = document.getElementById('memberId').value;
    const password = document.getElementById('memberPassword').value;
    const payload = {
      name: document.getElementById('memberName').value.trim(),
      email: document.getElementById('memberEmail').value.trim().toLowerCase(),
      role: api.roleToApi(document.getElementById('memberRole').value),
      jobTitle: document.getElementById('memberTitle').value.trim(),
      password: password || undefined,
      active: true
    };
    await withButtonBusy(saveBtn, id ? 'Updating...' : 'Adding...', async () => {
      try {
        if (id) {
          const updatedRaw = await api.request(`/users/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
          const updated = api.normalizeUser(updatedRaw);
          if (String(updated.id) === String(currentUser.id)) {
            patchUserAcrossState(updated);
          } else {
            data.team = data.team.map((m) => (String(m.id) === String(id) ? updated : m));
            data.assignableMembers = (data.assignableMembers || []).map((m) => (String(m.id) === String(id) ? updated : m));
            data.tasks.forEach((t) => { if (t.assignee && String(t.assignee.id) === String(id)) t.assignee = updated; });
            data.projects.forEach((p) => {
              if (String(p.managerId) === String(id)) p.managerName = updated.name;
              p.members = (p.members || []).map((m) => (String(m.id) === String(id) ? updated : m));
            });
            syncMemberProjectNames();
          }
          showToast('Member updated');
        } else {
          const createdRaw = await api.request('/users', { method: 'POST', body: JSON.stringify(payload) });
          const createdUser = api.normalizeUser(createdRaw);
          data.team.push(createdUser);
          data.team.sort((a, b) => a.id - b.id);
          if (!data.assignableMembers.some((u) => String(u.id) === String(createdUser.id))) {
            data.assignableMembers.push(createdUser);
            data.assignableMembers.sort((a, b) => a.id - b.id);
          }
          addLocalActivity(currentUser.name, 'added member', payload.name, 'fa-user-plus', 'teal');
          showToast('Team member created');
        }
        recomputeLocalDashboard();
        syncUserUI();
        closeModal('memberModal');
        renderActiveView();
        refreshDashboardStatsInBackground();
      } catch (err) {
        handleApiError(err);
      }
    });
  });

  // ---------- 5. PERFORMANCE & 5-STAR RATINGS ----------
  const STAR_LABELS = { 1: '1 / 5 — Needs Work', 2: '2 / 5 — Fair', 3: '3 / 5 — Good', 4: '4 / 5 — Very Good', 5: '5 / 5 — Outstanding' };

  function getMemberRatingStats(memberId) {
    const list = data.ratings.filter((r) => String(r.targetId) === String(memberId));
    if (!list.length) return { avg: 0, count: 0 };
    return { avg: list.reduce((s, r) => s + r.rating, 0) / list.length, count: list.length };
  }

  function renderStars(score) {
    const rounded = Math.round(score * 2) / 2;
    let html = '<span class="star-display">';
    for (let i = 1; i <= 5; i++) {
      html += rounded >= i ? '<i class="fa-solid fa-star"></i>' : rounded >= i - 0.5 ? '<i class="fa-solid fa-star-half-stroke"></i>' : '<i class="fa-regular fa-star"></i>';
    }
    return html + `<span class="star-score">${score.toFixed(1)}</span></span>`;
  }

  function setStarPicker(val) {
    const n = Number(val) || 0;
    document.getElementById('ratingValue').value = n;
    document.querySelectorAll('#starPicker .star-pick-btn').forEach((b) => b.classList.toggle('active', Number(b.dataset.star) <= n));
    document.getElementById('starPickerLabel').textContent = n ? STAR_LABELS[n] : 'Select rating';
  }

  function populateRatingOptions() {
    const target = document.getElementById('ratingTarget');
    const filter = document.getElementById('ratingMemberFilter');
    const prev = filter.value || 'All';
    const isEmployee = currentUser.role === 'Employee';

    target.innerHTML = (isEmployee ? [currentUser] : data.team).map((m) => `<option value="${m.id}">${escapeHtml(m.name)} (${escapeHtml(m.role)})</option>`).join('');
    filter.innerHTML = `<option value="All">All Members</option>` + data.team.map((m) => `<option value="${m.id}">${escapeHtml(m.name)}</option>`).join('');
    filter.value = data.team.some((m) => String(m.id) === prev) ? prev : 'All';
    document.getElementById('ratingModalTitle').textContent = isEmployee ? 'Submit Self-Assessment (5 Stars)' : 'Add 5-Star Manager Review';
  }

  function openRatingModal(memberId) {
    populateRatingOptions();
    document.getElementById('ratingForm').reset();
    setStarPicker(0);
    if (memberId && currentUser.role !== 'Employee') document.getElementById('ratingTarget').value = memberId;
    openModal('ratingModal');
  }

  document.querySelectorAll('#starPicker .star-pick-btn').forEach((b) => {
    b.addEventListener('mouseenter', () => {
      const h = Number(b.dataset.star);
      document.querySelectorAll('#starPicker .star-pick-btn').forEach((x) => x.classList.toggle('hovered', Number(x.dataset.star) <= h));
      document.getElementById('starPickerLabel').textContent = STAR_LABELS[h];
    });
    b.addEventListener('click', () => setStarPicker(b.dataset.star));
  });
  document.getElementById('starPicker').addEventListener('mouseleave', () => setStarPicker(document.getElementById('ratingValue').value));

  document.getElementById('ratingForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const submitBtn = e.target.querySelector('button[type="submit"]');
    const ratingVal = Number(document.getElementById('ratingValue').value);
    if (ratingVal < 1 || ratingVal > 5) return showToast('Please select 1 to 5 stars.', 'error');
    const feedback = document.getElementById('ratingFeedback').value.trim();
    const category = document.getElementById('ratingCategory').value;

    await withButtonBusy(submitBtn, 'Submitting...', async () => {
      try {
        let createdRaw;
        if (currentUser.role === 'Employee') {
          createdRaw = await api.request('/performance/self-assessment', {
            method: 'POST',
            body: JSON.stringify({
              taskCompletionRating: ratingVal,
              workQualityRating: ratingVal,
              communicationRating: ratingVal,
              teamworkRating: ratingVal,
              deadlineManagementRating: ratingVal,
              category,
              feedback
            })
          });
        } else {
          createdRaw = await api.request('/performance/review', {
            method: 'POST',
            body: JSON.stringify({
              employeeId: Number(document.getElementById('ratingTarget').value),
              taskCompletionRating: ratingVal,
              workQualityRating: ratingVal,
              communicationRating: ratingVal,
              teamworkRating: ratingVal,
              deadlineManagementRating: ratingVal,
              category,
              feedback
            })
          });
        }
        data.ratings.unshift(normalizeRating(createdRaw));
        recomputeLocalDashboard();
        syncUserUI();
        closeModal('ratingModal');
        addLocalActivity(currentUser.name, 'submitted rating', `${ratingVal}/5`, 'fa-star', 'amber');
        renderActiveView();
        showToast(`${ratingVal}-star rating saved!`);
        refreshDashboardStatsInBackground();
      } catch (err) {
        handleApiError(err);
      }
    });
  });

  function renderPerformance() {
    populateRatingOptions();
    const box = document.getElementById('performanceContent');
    const search = document.getElementById('ratingSearch').value.trim().toLowerCase();
    const memberFilter = document.getElementById('ratingMemberFilter').value;
    const categoryFilter = document.getElementById('ratingCategoryFilter').value;

    const avgAll = data.ratings.length ? data.ratings.reduce((s, r) => s + r.rating, 0) / data.ratings.length : 0;
    const totalDone = data.tasks.filter((t) => t.status === 'done').length;
    const compPct = data.tasks.length ? Math.round((totalDone / data.tasks.length) * 100) : 0;
    const isMgrOrAdmin = currentUser.role === 'Admin' || currentUser.role === 'Manager';

    const tableRows = data.team.map((m) => {
      const assigned = data.tasks.filter((t) => String(t.assigneeId) === String(m.id));
      const done = assigned.filter((t) => t.status === 'done').length;
      const pct = assigned.length ? Math.round((done / assigned.length) * 100) : 0;
      const overdue = assigned.filter(isOverdueTask).length;
      const rs = getMemberRatingStats(m.id);
      return `
        <tr>
          <td><div style="display:flex; align-items:center; gap:10px;">${renderAvatar(m, 'avatar-sm')}<div><span class="table-project-name">${escapeHtml(m.name)}</span><small style="color:var(--text-muted);">${escapeHtml(m.role)}</small></div></div></td>
          <td class="table-progress-cell"><div class="progress-track"><div class="progress-fill ${progressColorClass(pct)}" style="width:${pct}%;"></div></div><small>${done}/${assigned.length} (${pct}%)</small></td>
          <td>${overdue} overdue</td>
          <td>${rs.count ? `${renderStars(rs.avg)} <small>(${rs.count})</small>` : '<span style="color:var(--text-light);">Not rated</span>'}</td>
          <td>${isMgrOrAdmin || String(m.id) === String(currentUser.id) ? `<button type="button" class="btn btn-secondary btn-sm" data-rate-member="${m.id}"><i class="fa-solid fa-star" style="color:#f59e0b;"></i> ${isMgrOrAdmin ? 'Rate' : 'Self-Rate'}</button>` : '—'}</td>
        </tr>`;
    }).join('');

    const filtered = data.ratings.filter((r) =>
      (!search || r.feedback.toLowerCase().includes(search) || (r.target && r.target.name.toLowerCase().includes(search))) &&
      (memberFilter === 'All' || String(r.targetId) === memberFilter) &&
      (categoryFilter === 'All' || r.category === categoryFilter)
    );

    const feedHtml = filtered.length
      ? `<div class="rating-card-list">${filtered.map((r) => `
          <article class="rating-card">
            <div class="rating-card-head">
              <div class="rating-person">${renderAvatar(r.target)}<div><strong>${escapeHtml(r.target ? r.target.name : 'Member')}</strong><small>${escapeHtml(r.reviewType === 'SELF_ASSESSMENT' ? 'Self-Assessment' : 'Manager Review')}</small></div></div>
              <div style="display:flex; align-items:center; gap:8px;">${renderStars(r.rating)}<span class="badge badge-teal no-dot">${escapeHtml(r.category)}</span></div>
            </div>
            <p class="rating-feedback-text">${escapeHtml(r.feedback)}</p>
            <div class="rating-card-meta"><span>By <strong>${escapeHtml(r.reviewerName)}</strong> (${escapeHtml(r.reviewerRole)})</span><span>${escapeHtml(formatTimeAgo(r.createdAt))}</span></div>
          </article>`).join('')}</div>`
      : `<div class="empty-state"><i class="fa-regular fa-star"></i><h4>No ratings yet</h4><p>Submit a 5-star review or self-assessment to see real feedback here.</p></div>`;

    box.innerHTML = `
      <div class="perf-summary-banner">
        <div class="perf-summary-left">${renderAvatar(currentUser, 'avatar-lg')}<div><h3>${isMgrOrAdmin ? 'Team Performance Overview' : 'My Performance Summary'}</h3><p>Live task completion and 5-star reviews saved in PostgreSQL.</p></div></div>
        <div class="perf-summary-score"><strong>${data.ratings.length ? avgAll.toFixed(1) : '—'}</strong><span>Avg Rating / 5</span></div>
      </div>
      <div class="kpi-grid">
        ${buildKpi('Average Rating', `${avgAll.toFixed(1)} / 5`, `${data.ratings.length} reviews`, 'fa-star', 'amber', 'warn')}
        ${buildKpi('Total Reviews', data.ratings.length, 'Saved in DB', 'fa-comments', 'blue', 'muted')}
        ${buildKpi('Task Completion', `${compPct}%`, `${totalDone} of ${data.tasks.length} done`, 'fa-chart-line', 'teal')}
        ${buildKpi('Team Members', data.team.length, 'Tracked', 'fa-users', 'emerald')}
      </div>
      <div class="card" style="margin-bottom:20px;">
        <div class="card-header"><h3 class="card-title"><i class="fa-solid fa-ranking-star" style="color:var(--teal-600);"></i> Performance Table</h3></div>
        <div class="table-responsive"><table class="data-table"><thead><tr><th>Member</th><th>Completion</th><th>Overdue</th><th>Avg Rating</th><th>Action</th></tr></thead><tbody>${tableRows}</tbody></table></div>
      </div>
      <div class="card">
        <div class="card-header"><h3 class="card-title"><i class="fa-solid fa-star" style="color:#f59e0b;"></i> Reviews &amp; Feedback</h3></div>
        <div class="card-body">${feedHtml}</div>
      </div>`;
  }

  // ---------- 6. PROFILE & SETTINGS ----------
  function compressToSquareDataUrl(sourceEl, w, h, size) {
    const canvas = document.createElement('canvas');
    canvas.width = size;
    canvas.height = size;
    const side = Math.min(w, h);
    canvas.getContext('2d').drawImage(sourceEl, (w - side) / 2, (h - side) / 2, side, side, 0, 0, size, size);
    return canvas.toDataURL('image/jpeg', 0.84);
  }

  async function saveProfilePatch(patch, toastMsg) {
    try {
      const updated = await api.request('/auth/profile', {
        method: 'PUT',
        body: JSON.stringify({
          name: patch.name ?? currentUser.name,
          email: patch.email ?? currentUser.email,
          jobTitle: patch.title ?? currentUser.title,
          phone: patch.phone ?? currentUser.phone,
          bio: patch.bio ?? currentUser.bio,
          avatarColor: patch.color ?? currentUser.color,
          photo: patch.photo !== undefined ? patch.photo : currentUser.photo
        })
      });
      patchUserAcrossState(api.normalizeUser(updated));
      if (toastMsg) showToast(toastMsg);
    } catch (err) {
      handleApiError(err);
    }
  }

  function renderSettings() {
    applyAvatarToElement(document.getElementById('settingsAvatarPreview'), currentUser);
    document.getElementById('profileName').value = currentUser.name || '';
    document.getElementById('profileEmail').value = currentUser.email || '';
    document.getElementById('profileRole').value = currentUser.role || 'Employee';
    document.getElementById('profileRole').disabled = true; // Role changes enforced server-side by Admin
    document.getElementById('profileTitle').value = currentUser.title || '';
    document.getElementById('profilePhone').value = currentUser.phone || '';
    document.getElementById('profileBio').value = currentUser.bio || '';
    document.getElementById('removePhotoBtn').style.display = currentUser.photo ? 'inline-flex' : 'none';
    document.querySelectorAll('#avatarColorSwatches .swatch-btn').forEach((b) => {
      b.classList.toggle('active', b.dataset.color.toLowerCase() === (currentUser.color || '').toLowerCase());
    });
    document.querySelectorAll('#accentPills .accent-pill').forEach((p) => p.classList.toggle('active', p.dataset.accent === prefs.accent));
    document.getElementById('prefCompact').checked = Boolean(prefs.compact);
    document.getElementById('prefNotifications').checked = Boolean(prefs.notifications);
    document.getElementById('prefStartView').value = prefs.startView || 'dashboard';
  }

  const photoFileInput = document.getElementById('photoFileInput');
  document.getElementById('uploadPhotoBtn').addEventListener('click', () => photoFileInput.click());
  document.getElementById('quickPhotoBtn').addEventListener('click', () => photoFileInput.click());
  photoFileInput.addEventListener('change', (e) => {
    const file = e.target.files && e.target.files[0];
    if (!file || !file.type.startsWith('image/')) return showToast('Select a valid image file.', 'error');
    const reader = new FileReader();
    reader.onload = () => {
      const img = new Image();
      img.onload = () => saveProfilePatch({ photo: compressToSquareDataUrl(img, img.naturalWidth, img.naturalHeight, 180) }, 'Profile photo saved!');
      img.onerror = () => showToast('Could not read that image file.', 'error');
      img.src = reader.result;
    };
    reader.onerror = () => showToast('Could not read that image file.', 'error');
    reader.readAsDataURL(file);
    photoFileInput.value = '';
  });
  document.getElementById('removePhotoBtn').addEventListener('click', () => saveProfilePatch({ photo: '' }, 'Profile photo removed'));
  document.querySelectorAll('#avatarColorSwatches .swatch-btn').forEach((b) => b.addEventListener('click', () => saveProfilePatch({ color: b.dataset.color }, 'Avatar color updated')));

  // Camera capture
  const cameraVideo = document.getElementById('cameraVideo');
  const cameraPreviewImg = document.getElementById('cameraPreviewImg');
  const cameraError = document.getElementById('cameraError');
  const captureBtn = document.getElementById('capturePhotoBtn');
  const retakeBtn = document.getElementById('retakePhotoBtn');
  const saveCamBtn = document.getElementById('useCapturedPhotoBtn');

  function stopCamera() {
    if (cameraStream) { cameraStream.getTracks().forEach((t) => t.stop()); cameraStream = null; }
    cameraVideo.srcObject = null;
  }
  function closeCam() { stopCamera(); closeModal('cameraModal'); }

  async function startCamera() {
    capturedPhotoDataUrl = '';
    cameraVideo.hidden = false; cameraPreviewImg.hidden = true; cameraError.hidden = true;
    captureBtn.hidden = false; retakeBtn.hidden = true; saveCamBtn.hidden = true;
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      cameraVideo.hidden = true; cameraError.hidden = false; captureBtn.hidden = true;
      return;
    }
    try {
      cameraStream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'user' }, audio: false });
      cameraVideo.srcObject = cameraStream;
    } catch {
      cameraVideo.hidden = true; cameraError.hidden = false; captureBtn.hidden = true;
    }
  }
  document.getElementById('openCameraBtn').addEventListener('click', () => { openModal('cameraModal'); startCamera(); });
  captureBtn.addEventListener('click', () => {
    if (!cameraVideo.videoWidth) return;
    capturedPhotoDataUrl = compressToSquareDataUrl(cameraVideo, cameraVideo.videoWidth, cameraVideo.videoHeight, 180);
    cameraPreviewImg.src = capturedPhotoDataUrl;
    cameraVideo.hidden = true; cameraPreviewImg.hidden = false;
    captureBtn.hidden = true; retakeBtn.hidden = false; saveCamBtn.hidden = false;
    stopCamera();
  });
  retakeBtn.addEventListener('click', startCamera);
  saveCamBtn.addEventListener('click', async () => { if (capturedPhotoDataUrl) { await saveProfilePatch({ photo: capturedPhotoDataUrl }, 'Profile photo saved!'); closeCam(); } });
  document.getElementById('closeCameraModal').addEventListener('click', closeCam);
  document.getElementById('cancelCameraBtn').addEventListener('click', closeCam);

  document.getElementById('profileForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const saveBtn = e.target.querySelector('button[type="submit"]');
    await withButtonBusy(saveBtn, 'Saving...', () => saveProfilePatch({
      name: document.getElementById('profileName').value.trim(),
      email: document.getElementById('profileEmail').value.trim().toLowerCase(),
      title: document.getElementById('profileTitle').value.trim(),
      phone: document.getElementById('profilePhone').value.trim(),
      bio: document.getElementById('profileBio').value.trim()
    }, 'Profile updated!'));
  });

  document.querySelectorAll('[data-toggle-pw]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const inp = document.getElementById(btn.dataset.togglePw);
      const isPw = inp.type === 'password';
      inp.type = isPw ? 'text' : 'password';
      btn.querySelector('i').className = isPw ? 'fa-regular fa-eye-slash' : 'fa-regular fa-eye';
    });
  });

  document.getElementById('passwordForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const submitBtn = e.target.querySelector('button[type="submit"]');
    const currentPassword = document.getElementById('currentPassword').value;
    const newPassword = document.getElementById('newPassword').value;
    const confirm = document.getElementById('confirmNewPassword').value;
    if (newPassword !== confirm) return showToast('New passwords do not match.', 'error');
    await withButtonBusy(submitBtn, 'Updating...', async () => {
      try {
        await api.request('/auth/change-password', { method: 'PUT', body: JSON.stringify({ currentPassword, newPassword }) });
        e.target.reset();
        showToast('Password updated successfully!');
      } catch (err) {
        handleApiError(err);
      }
    });
  });

  document.querySelectorAll('#accentPills .accent-pill').forEach((p) => p.addEventListener('click', () => { prefs.accent = p.dataset.accent; savePrefs(); applyPrefs(); renderSettings(); }));
  document.getElementById('prefCompact').addEventListener('change', (e) => { prefs.compact = e.target.checked; savePrefs(); applyPrefs(); });
  document.getElementById('prefNotifications').addEventListener('change', (e) => { prefs.notifications = e.target.checked; savePrefs(); applyPrefs(); });
  document.getElementById('prefStartView').addEventListener('change', (e) => { prefs.startView = e.target.value; savePrefs(); showToast('Start page saved'); });

  document.getElementById('exportDataBtn').addEventListener('click', () => {
    const blob = new Blob([JSON.stringify({ exportedAt: new Date().toISOString(), user: currentUser, teams: data.teams, projects: data.projects, tasks: data.tasks, team: data.team, ratings: data.ratings }, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = `worksphere-export-${new Date().toISOString().split('T')[0]}.json`; a.click();
    URL.revokeObjectURL(url);
  });
  document.getElementById('refreshDataBtn').addEventListener('click', () => loadAllData().then(() => showToast('Synced from server!')).catch(handleApiError));

  // ---------- Logout & Chrome Events ----------
  async function handleLogout() {
    try { await api.request('/auth/logout', { method: 'POST' }); } catch { /* ignore network errors */ }
    api.clearAuth();
    window.location.href = 'login.html?v=4';
  }
  document.getElementById('sidebarLogoutBtn').addEventListener('click', handleLogout);
  document.getElementById('menuLogoutBtn').addEventListener('click', handleLogout);
  document.getElementById('deleteAccountBtn').addEventListener('click', handleLogout);

  const sidebar = document.getElementById('sidebar');
  const backdrop = document.getElementById('sidebarBackdrop');
  function closeMobileSidebar() { sidebar.classList.remove('open'); backdrop.classList.remove('open'); }
  document.getElementById('mobileMenuBtn').addEventListener('click', () => { sidebar.classList.add('open'); backdrop.classList.add('open'); });
  document.getElementById('sidebarCloseBtn').addEventListener('click', closeMobileSidebar);
  backdrop.addEventListener('click', closeMobileSidebar);

  document.querySelectorAll('.nav-item[data-view]').forEach((b) => b.addEventListener('click', () => switchView(b.dataset.view)));
  document.getElementById('openSettingsMenuBtn').addEventListener('click', () => { closeAllDropdowns(); switchView('settings'); });

  document.getElementById('globalSearchInput').addEventListener('input', (e) => {
    const val = e.target.value;
    if (currentView === 'kanban') { document.getElementById('kanbanSearch').value = val; renderKanban(); }
    else if (currentView === 'projects') { document.getElementById('projectSearch').value = val; renderProjects(); }
    else if (currentView === 'team') { document.getElementById('teamSearch').value = val; renderTeam(); }
    else if (currentView === 'performance') { document.getElementById('ratingSearch').value = val; renderPerformance(); }
  });
  document.getElementById('globalSearchInput').addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && currentView === 'dashboard') {
      const val = e.target.value.trim();
      if (val) {
        document.getElementById('kanbanSearch').value = val;
        switchView('kanban');
      }
    }
  });

  document.getElementById('kanbanSearch').addEventListener('input', renderKanban);
  ['kanbanPriorityFilter', 'kanbanAssigneeFilter'].forEach((id) => {
    document.getElementById(id).addEventListener('change', renderKanban);
  });
  document.getElementById('projectSearch').addEventListener('input', renderProjects);
  document.getElementById('teamSearch').addEventListener('input', renderTeam);
  document.getElementById('ratingSearch').addEventListener('input', renderPerformance);
  ['ratingMemberFilter', 'ratingCategoryFilter'].forEach((id) => {
    document.getElementById(id).addEventListener('change', renderPerformance);
  });

  document.querySelectorAll('#projectStatusPills .filter-pill').forEach((p) => p.addEventListener('click', () => {
    document.querySelectorAll('#projectStatusPills .filter-pill').forEach((x) => x.classList.remove('active'));
    p.classList.add('active'); projectStatusFilter = p.dataset.status; renderProjects();
  }));
  document.querySelectorAll('#teamRolePills .filter-pill').forEach((p) => p.addEventListener('click', () => {
    document.querySelectorAll('#teamRolePills .filter-pill').forEach((x) => x.classList.remove('active'));
    p.classList.add('active'); teamRoleFilter = p.dataset.role; renderTeam();
  }));

  document.getElementById('openNewTaskBtn').addEventListener('click', () => openTaskModal('todo'));
  document.getElementById('openNewProjectBtn').addEventListener('click', () => openProjectModal(null));
  document.getElementById('openNewTeamBtn').addEventListener('click', () => openTeamModal(null));
  document.getElementById('openNewMemberBtn').addEventListener('click', () => openMemberModal(null));
  document.getElementById('openNewRatingBtn').addEventListener('click', () => openRatingModal(null));
  document.querySelectorAll('.kanban-col-add').forEach((b) => b.addEventListener('click', () => openTaskModal(b.dataset.addStatus)));

  document.querySelector('.content-wrapper').addEventListener('click', (e) => {
    const gotoBtn = e.target.closest('[data-goto]'); if (gotoBtn) return switchView(gotoBtn.dataset.goto);
    if (e.target.closest('[data-action="new-task"]')) return openTaskModal('todo');
    if (e.target.closest('[data-action="new-project"]')) return openProjectModal(null);
    const mv = e.target.closest('[data-move-task]'); if (mv) return moveTask(mv.dataset.moveTask, mv.dataset.target);
    const et = e.target.closest('[data-edit-task]'); if (et) return openTaskModal(null, data.tasks.find((t) => String(t.id) === et.dataset.editTask));
    const dt = e.target.closest('[data-delete-task]');
    if (dt) {
      const id = dt.dataset.deleteTask;
      return openConfirm('Delete Task?', 'Permanently delete this task from the database?', 'Delete', async () => {
        try {
          await api.request(`/tasks/${id}`, { method: 'DELETE' });
          data.tasks = data.tasks.filter((t) => String(t.id) !== String(id));
          syncProjectTaskCounts();
          recomputeLocalDashboard();
          syncUserUI();
          renderActiveView();
          showToast('Task deleted', 'info');
          refreshDashboardStatsInBackground();
        } catch (err) { handleApiError(err); }
      });
    }
    const ep = e.target.closest('[data-edit-project]'); if (ep) return openProjectModal(getProject(ep.dataset.editProject));
    const dp = e.target.closest('[data-delete-project]');
    if (dp) {
      const id = dp.dataset.deleteProject;
      return openConfirm('Delete Project?', 'Delete this project? Linked tasks remain intact.', 'Delete', async () => {
        try {
          await api.request(`/projects/${id}`, { method: 'DELETE' });
          data.projects = data.projects.filter((p) => String(p.id) !== String(id));
          data.tasks.forEach((t) => {
            if (String(t.projectId) === String(id)) {
              t.projectId = '';
              t.projectName = 'General';
            }
          });
          syncMemberProjectNames();
          recomputeLocalDashboard();
          syncUserUI();
          renderActiveView();
          showToast('Project deleted', 'info');
          refreshDashboardStatsInBackground();
        } catch (err) { handleApiError(err); }
      });
    }
    const etm = e.target.closest('[data-edit-team]'); if (etm) return openTeamModal(getTeamGroup(etm.dataset.editTeam));
    const dtm = e.target.closest('[data-delete-team]');
    if (dtm) {
      const id = dtm.dataset.deleteTeam;
      return openConfirm('Delete Team?', 'Delete this team? Linked projects and users will remain intact.', 'Delete', async () => {
        try {
          await api.request(`/teams/${id}`, { method: 'DELETE' });
          data.teams = data.teams.filter((t) => String(t.id) !== String(id));
          data.projects.forEach((p) => { if (String(p.teamId) === String(id)) p.teamId = null; });
          recomputeLocalDashboard();
          syncUserUI();
          renderActiveView();
          showToast('Team deleted', 'info');
          refreshDashboardStatsInBackground();
        } catch (err) { handleApiError(err); }
      });
    }
    const em = e.target.closest('[data-edit-member]'); if (em) return openMemberModal(getMember(em.dataset.editMember));
    const dm = e.target.closest('[data-delete-member]');
    if (dm) {
      const id = dm.dataset.deleteMember;
      return openConfirm('Delete User?', 'Delete this user from the database?', 'Delete', async () => {
        try {
          await api.request(`/users/${id}`, { method: 'DELETE' });
          data.team = data.team.filter((m) => String(m.id) !== String(id));
          data.assignableMembers = (data.assignableMembers || []).filter((m) => String(m.id) !== String(id));
          data.tasks.forEach((t) => { if (String(t.assigneeId) === String(id)) { t.assigneeId = null; t.assignee = null; } });
          data.projects.forEach((p) => {
            if (String(p.managerId) === String(id)) { p.managerId = null; p.managerName = 'Unassigned'; }
            p.teamIds = p.teamIds.filter((uid) => String(uid) !== String(id));
            p.members = p.members.filter((m) => String(m.id) !== String(id));
          });
          data.ratings = data.ratings.filter((r) => String(r.targetId) !== String(id) && String(r.reviewerId) !== String(id));
          recomputeLocalDashboard();
          syncUserUI();
          renderActiveView();
          showToast('User deleted', 'info');
          refreshDashboardStatsInBackground();
        } catch (err) { handleApiError(err); }
      });
    }
    const rm = e.target.closest('[data-rate-member]'); if (rm) return openRatingModal(rm.dataset.rateMember);
  });

  document.getElementById('confirmDeleteBtn').addEventListener('click', async () => {
    const btn = document.getElementById('confirmDeleteBtn');
    const fn = pendingConfirmAction;
    if (typeof fn !== 'function') return closeModal('confirmModal');
    pendingConfirmAction = null;
    await withButtonBusy(btn, 'Deleting...', async () => {
      await fn();
      closeModal('confirmModal');
    });
  });
  document.querySelectorAll('[data-close-modal]').forEach((b) => b.addEventListener('click', () => closeModal(b.dataset.closeModal)));
  document.querySelectorAll('.modal-backdrop').forEach((bg) => bg.addEventListener('click', (e) => { if (e.target === bg) { stopCamera(); bg.classList.remove('open'); } }));
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape') { stopCamera(); document.querySelectorAll('.modal-backdrop.open').forEach((m) => m.classList.remove('open')); closeAllDropdowns(); closeMobileSidebar(); } });

  const notifDropdown = document.getElementById('notifDropdown');
  const profileDropdown = document.getElementById('profileDropdown');
  function closeAllDropdowns() { notifDropdown.classList.remove('open'); profileDropdown.classList.remove('open'); }
  document.getElementById('notifBtn').addEventListener('click', (e) => { e.stopPropagation(); const open = notifDropdown.classList.contains('open'); closeAllDropdowns(); if (!open) notifDropdown.classList.add('open'); });
  document.getElementById('profileBtn').addEventListener('click', (e) => { e.stopPropagation(); const open = profileDropdown.classList.contains('open'); closeAllDropdowns(); if (!open) profileDropdown.classList.add('open'); });
  document.addEventListener('click', closeAllDropdowns);
  document.getElementById('clearNotifBtn').addEventListener('click', () => { document.getElementById('notifDot').style.display = 'none'; });

  // ---------- Initial Boot ----------
  applyPrefs();
  loadAllData()
    .then(() => {
      const start = ['dashboard', 'kanban', 'projects', 'team', 'performance', 'settings'].includes(prefs.startView) ? prefs.startView : 'dashboard';
      switchView(start);
    })
    .catch((err) => {
      handleApiError(err);
      document.getElementById('view-dashboard').innerHTML = `<div class="empty-state card"><i class="fa-solid fa-plug-circle-xmark"></i><h4>Could not connect to WorkSphere API</h4><p>${escapeHtml(err.message)}</p><button type="button" class="btn btn-primary btn-sm" style="margin-top:12px;" onclick="location.reload()">Retry</button></div>`;
    });
})();
