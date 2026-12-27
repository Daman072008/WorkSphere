/* ==========================================================================
   WorkSphere — Employee Help & Support Center Module (Lazy-Loaded)
   Connects to /api/help-requests, /api/help-sessions, /api/help-ratings,
   and authenticated real-time SSE chat (/api/help-requests/{id}/messages/stream).
   ========================================================================== */

(function () {
  const api = window.WorkSphereAPI;
  const MAX_FILES = 5;
  const MAX_BYTES = 2 * 1024 * 1024;
  const ALLOWED_TYPES = ['image/png', 'image/jpeg', 'image/webp', 'image/gif', 'application/pdf', 'text/plain'];

  const CATEGORY_LABELS = {
    TECHNICAL_ISSUE: 'Technical Issue',
    CODING_HELP: 'Coding Help',
    PROJECT_RELATED_ISSUE: 'Project Related Issue',
    DATABASE_ISSUE: 'Database Issue',
    FRONTEND_ISSUE: 'Frontend Issue',
    BACKEND_ISSUE: 'Backend Issue',
    OTHER: 'Other'
  };

  const STATUS_LABELS = {
    OPEN: 'Open',
    IN_PROGRESS: 'In Progress',
    RESOLVED: 'Resolved',
    CLOSED: 'Closed'
  };

  let ctx = { currentUser: null, projects: [], showToast: () => {}, handleApiError: () => {} };
  let activeTab = 'browse';
  let currentPage = 0;
  let pendingFiles = [];
  let chatPendingFiles = [];
  let openRequestId = null;
  let openDetail = null;
  let chatAbort = null;
  let eventsBound = false;
  let searchTimer = null;
  let pendingResolveTarget = null;
  const ratingDraft = { overall: 0, communication: 0, problemSolving: 0 };
  const STAR_TEXT = {
    1: '1 / 5 — Needs Work',
    2: '2 / 5 — Fair',
    3: '3 / 5 — Good',
    4: '4 / 5 — Very Good',
    5: '5 / 5 — Outstanding'
  };

  function esc(v) {
    return String(v ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function formatDateTime(iso) {
    if (!iso) return '—';
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return String(iso);
    return d.toLocaleString('en-US', { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
  }

  function formatSize(bytes) {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  }

  function initials(name) {
    return api.initialsFromName(name);
  }

  function renderAvatar(u, size) {
    if (!u) return `<div class="avatar ${size || ''}" style="background:#64748b;">--</div>`;
    if (u.photo) {
      return `<div class="avatar ${size || ''}" title="${esc(u.name)}"><img src="${esc(u.photo)}" alt="${esc(u.name)}" style="width:100%;height:100%;object-fit:cover;display:block;" /></div>`;
    }
    return `<div class="avatar ${size || ''}" style="background:${esc(u.avatarColor || '#0d9488')}" title="${esc(u.name)}">${esc(initials(u.name))}</div>`;
  }

  function renderStars(val) {
    const num = Number(val || 0);
    const rounded = Math.round(num * 2) / 2;
    let html = '<span class="star-display">';
    for (let i = 1; i <= 5; i++) {
      html += rounded >= i ? '<i class="fa-solid fa-star"></i>' : rounded >= i - 0.5 ? '<i class="fa-solid fa-star-half-stroke"></i>' : '<i class="fa-regular fa-star"></i>';
    }
    return `${html}<span class="star-score">${num.toFixed(1)}</span></span>`;
  }

  function priorityBadge(p) {
    const cls = p === 'HIGH' ? 'badge-danger' : p === 'MEDIUM' ? 'badge-warning' : 'badge-teal';
    return `<span class="badge ${cls} no-dot">${esc(p === 'HIGH' ? 'High' : p === 'MEDIUM' ? 'Medium' : 'Low')}</span>`;
  }

  function statusBadge(s) {
    const cls = s === 'RESOLVED' ? 'badge-success' : s === 'IN_PROGRESS' ? 'badge-info' : s === 'CLOSED' ? 'badge-slate' : 'badge-warning';
    return `<span class="badge ${cls}">${esc(STATUS_LABELS[s] || s)}</span>`;
  }

  async function busy(btn, label, fn) {
    if (!btn || btn.disabled) return;
    const prev = btn.innerHTML;
    btn.disabled = true;
    btn.innerHTML = `<i class="fa-solid fa-spinner fa-spin"></i> ${esc(label)}`;
    try {
      return await fn();
    } finally {
      btn.disabled = false;
      btn.innerHTML = prev;
    }
  }

  function readFilesToDataUrls(fileList, existing) {
    const files = [...fileList];
    const combined = [...existing];
    const promises = [];

    for (const f of files) {
      if (combined.length + promises.length >= MAX_FILES) {
        ctx.showToast(`Maximum ${MAX_FILES} attachments allowed.`, 'error');
        break;
      }
      const mime = (f.type || '').toLowerCase();
      if (!ALLOWED_TYPES.includes(mime)) {
        ctx.showToast(`Unsupported file type: ${f.name}`, 'error');
        continue;
      }
      if (f.size > MAX_BYTES) {
        ctx.showToast(`${f.name} exceeds the 2 MB limit.`, 'error');
        continue;
      }
      promises.push(new Promise((resolve) => {
        const reader = new FileReader();
        reader.onload = () => resolve({ fileName: f.name, contentType: mime, fileSize: f.size, dataUrl: reader.result });
        reader.onerror = () => resolve(null);
        reader.readAsDataURL(f);
      }));
    }

    return Promise.all(promises).then((res) => combined.concat(res.filter(Boolean)));
  }

  function populateProjectDropdowns() {
    const listFilter = document.getElementById('helpProjectFilter');
    const createSel = document.getElementById('helpProjectSelect');
    const prev = listFilter.value;
    const options = (ctx.projects || []).map((p) => `<option value="${p.id}">${esc(p.name)}</option>`).join('');
    listFilter.innerHTML = `<option value="">All Projects</option>${options}`;
    listFilter.value = prev;
    createSel.innerHTML = `<option value="">General (No Specific Project)</option>${options}`;
  }

  function renderAttachmentChips(files, targetEl, onRemove) {
    if (!targetEl) return;
    if (!files.length) { targetEl.innerHTML = ''; return; }
    targetEl.innerHTML = files.map((f, idx) => `
      <span class="help-att-chip">
        <i class="fa-regular ${f.contentType.startsWith('image/') ? 'fa-image' : 'fa-file-pdf'}"></i>
        <span>${esc(f.fileName)} (${formatSize(f.fileSize)})</span>
        <button type="button" data-remove-att="${idx}" aria-label="Remove attachment">&times;</button>
      </span>`).join('');
    targetEl.querySelectorAll('[data-remove-att]').forEach((b) => {
      b.addEventListener('click', () => onRemove(Number(b.dataset.removeAtt)));
    });
  }

  function renderAttachmentDisplay(attachments) {
    if (!attachments || !attachments.length) return '';
    return `<div class="help-att-grid">${attachments.map((a) => {
      if (a.contentType && a.contentType.startsWith('image/')) {
        return `<a href="${esc(a.dataUrl)}" download="${esc(a.fileName)}" class="help-att-img-card" title="Download ${esc(a.fileName)}">
          <img src="${esc(a.dataUrl)}" alt="${esc(a.fileName)}" loading="lazy" />
          <span>${esc(a.fileName)}</span>
        </a>`;
      }
      return `<a href="${esc(a.dataUrl)}" download="${esc(a.fileName)}" class="help-att-file-card">
        <i class="fa-regular fa-file-lines"></i>
        <span>${esc(a.fileName)} <small>(${formatSize(a.fileSize)})</small></span>
      </a>`;
    }).join('')}</div>`;
  }

  // ---------- Stats ----------
  async function loadStats() {
    try {
      const s = await api.request('/help-requests/stats');
      const badge = document.getElementById('navHelpCount');
      if (badge) {
        badge.textContent = s.unreadMessages || 0;
        badge.style.display = s.unreadMessages > 0 ? 'inline-flex' : 'none';
      }
      const grid = document.getElementById('helpStatsGrid');
      if (!grid) return;
      const avg = Number(s.myAverageHelperRating || 0).toFixed(1);
      grid.innerHTML = `
        <div class="kpi-card"><div><div class="kpi-label">Open Requests</div><div class="kpi-value">${s.openRequests}</div><span class="kpi-meta">${s.totalRequests} total</span></div><div class="kpi-icon amber"><i class="fa-regular fa-circle-question"></i></div></div>
        <div class="kpi-card"><div><div class="kpi-label">In Progress</div><div class="kpi-value">${s.inProgressRequests}</div><span class="kpi-meta">Helping: ${s.helpingRequests}</span></div><div class="kpi-icon blue"><i class="fa-solid fa-handshake-angle"></i></div></div>
        <div class="kpi-card"><div><div class="kpi-label">Resolved</div><div class="kpi-value">${s.resolvedRequests + s.closedRequests}</div><span class="kpi-meta">My requests: ${s.myRequests}</span></div><div class="kpi-icon emerald"><i class="fa-regular fa-circle-check"></i></div></div>
        <div class="kpi-card"><div><div class="kpi-label">Unread Messages</div><div class="kpi-value">${s.unreadMessages}</div><span class="kpi-meta muted">Helper rating: ${avg}/5</span></div><div class="kpi-icon teal"><i class="fa-regular fa-comments"></i></div></div>
      `;
    } catch { /* non-blocking */ }
  }

  // ---------- Tabs ----------
  function setTab(tab) {
    activeTab = tab;
    currentPage = 0;
    document.querySelectorAll('#helpSubTabs [data-help-tab]').forEach((b) => {
      b.classList.toggle('active', b.dataset.helpTab === tab);
    });
    const listPanel = document.getElementById('helpListPanel');
    const createPanel = document.getElementById('helpCreatePanel');
    const ratingsPanel = document.getElementById('helpRatingsPanel');

    listPanel.style.display = ['browse', 'mine', 'helping', 'completed'].includes(tab) ? 'block' : 'none';
    createPanel.style.display = tab === 'create' ? 'block' : 'none';
    ratingsPanel.style.display = tab === 'ratings' ? 'block' : 'none';

    if (tab === 'ratings') loadRatingsPanel();
    else if (tab !== 'create') loadRequests();
  }

  // ---------- List Requests (Paginated) ----------
  async function loadRequests() {
    const grid = document.getElementById('helpRequestsGrid');
    const pag = document.getElementById('helpPagination');
    grid.innerHTML = `<div class="empty-state card" style="grid-column:1/-1; padding:34px 18px;"><i class="fa-solid fa-spinner fa-spin" style="color:var(--teal-600);"></i><p>Loading help requests...</p></div>`;

    const params = new URLSearchParams({ tab: activeTab, page: String(currentPage), size: '12' });
    const q = document.getElementById('helpSearchInput').value.trim();
    const cat = document.getElementById('helpCategoryFilter').value;
    const pri = document.getElementById('helpPriorityFilter').value;
    const st = document.getElementById('helpStatusFilter').value;
    const proj = document.getElementById('helpProjectFilter').value;
    if (q) params.set('search', q);
    if (cat) params.set('category', cat);
    if (pri) params.set('priority', pri);
    if (st) params.set('status', st);
    if (proj) params.set('projectId', proj);

    try {
      const pageData = await api.request(`/help-requests?${params.toString()}`);
      const items = pageData.content || [];
      if (!items.length) {
        grid.innerHTML = `<div class="empty-state card" style="grid-column:1/-1; padding:38px 18px;">
          <i class="fa-solid fa-life-ring"></i>
          <h4>No help requests found</h4>
          <p>${activeTab === 'mine' ? 'You have not submitted any help requests yet.' : activeTab === 'helping' ? 'Volunteer on an open request to assist a teammate.' : 'Try adjusting your filters or create a new request.'}</p>
        </div>`;
        pag.innerHTML = '';
        return;
      }

      grid.innerHTML = items.map((r) => {
        const isOwner = ctx.currentUser && String(r.requester.id) === String(ctx.currentUser.id);
        const canQuickHelp = r.status === 'OPEN' && !isOwner;
        const canQuickResolve = isOwner && (r.status === 'OPEN' || r.status === 'IN_PROGRESS');
        const canQuickRate = isOwner && r.sessionId && !r.rated && (r.status === 'RESOLVED' || r.status === 'CLOSED');
        return `
          <article class="help-card" data-open-help="${r.id}">
            <div class="help-card-top">
              <div style="display:flex; align-items:center; gap:6px; flex-wrap:wrap;">
                ${statusBadge(r.status)}
                ${priorityBadge(r.priority)}
              </div>
              <span class="help-id-tag">#${r.id}</span>
            </div>
            <h3 class="help-card-title">${esc(r.title)}</h3>
            <p class="help-card-desc">${esc(r.descriptionPreview)}</p>
            <div class="help-meta-tags">
              <span class="project-chip"><i class="fa-solid fa-tag"></i> ${esc(CATEGORY_LABELS[r.category] || r.category)}</span>
              <span class="project-chip"><i class="fa-regular fa-folder"></i> ${esc(r.projectName)}</span>
              ${r.attachmentCount ? `<span class="project-chip"><i class="fa-solid fa-paperclip"></i> ${r.attachmentCount}</span>` : ''}
              ${r.unreadCount ? `<span class="badge badge-danger no-dot">${r.unreadCount} unread</span>` : ''}
            </div>
            <div class="help-card-footer">
              <div class="task-assignee">
                ${renderAvatar(r.requester, 'avatar-sm')}
                <div>
                  <strong style="font-size:0.8rem; color:var(--navy-900); display:block;">${esc(r.requester.name)}</strong>
                  <small style="font-size:0.72rem; color:var(--text-muted);">${esc(formatDateTime(r.createdAt))}</small>
                </div>
              </div>
              <div style="display:flex; align-items:center; gap:6px; flex-wrap:wrap; justify-content:flex-end;">
                ${canQuickHelp ? `<button type="button" class="btn btn-primary btn-sm" data-quick-accept="${r.id}"><i class="fa-solid fa-handshake-angle"></i> Help</button>` : ''}
                ${canQuickResolve ? `<button type="button" class="btn btn-primary btn-sm" data-quick-resolve="${r.id}" data-session-id="${r.sessionId || ''}" data-helper-name="${esc(r.helper ? r.helper.name : '')}"><i class="fa-solid fa-check"></i> Mark as Resolved</button>` : ''}
                ${canQuickRate ? `<button type="button" class="btn btn-secondary btn-sm" data-quick-rate="${r.id}" data-session-id="${r.sessionId}" data-helper-name="${esc(r.helper ? r.helper.name : '')}"><i class="fa-solid fa-star" style="color:#f59e0b;"></i> Rate Helper</button>` : ''}
                ${!canQuickHelp && !canQuickResolve && !canQuickRate ? `<button type="button" class="btn btn-secondary btn-sm" data-open-help="${r.id}">Open</button>` : ''}
              </div>
            </div>
            ${r.helper ? `<div class="help-helper-strip"><i class="fa-solid fa-user-check"></i> Helper: <strong>${esc(r.helper.name)}</strong> ${r.resolutionSuggested && r.status === 'IN_PROGRESS' ? '<span class="badge badge-teal no-dot" style="margin-left:auto;">Resolution Suggested</span>' : r.rated ? '<span class="badge badge-success no-dot" style="margin-left:auto;"><i class="fa-solid fa-star"></i> Reviewed</span>' : ''}</div>` : ''}
          </article>`;
      }).join('');

      if (pageData.totalPages > 1) {
        pag.innerHTML = `
          <button type="button" class="btn btn-secondary btn-sm" ${pageData.page <= 0 ? 'disabled' : ''} data-help-page="${pageData.page - 1}">Previous</button>
          <span>Page ${pageData.page + 1} of ${pageData.totalPages} (${pageData.totalElements} requests)</span>
          <button type="button" class="btn btn-secondary btn-sm" ${pageData.page + 1 >= pageData.totalPages ? 'disabled' : ''} data-help-page="${pageData.page + 1}">Next</button>`;
        pag.querySelectorAll('[data-help-page]').forEach((b) => {
          b.addEventListener('click', () => { currentPage = Number(b.dataset.helpPage); loadRequests(); });
        });
      } else {
        pag.innerHTML = '';
      }
    } catch (err) {
      grid.innerHTML = `<div class="empty-state card" style="grid-column:1/-1;"><i class="fa-solid fa-circle-exclamation"></i><p>${esc(err.message)}</p></div>`;
      ctx.handleApiError(err);
    }
  }

  // ---------- Ratings & Reviews Panel ----------
  async function loadRatingsPanel() {
    const panel = document.getElementById('helpRatingsPanel');
    panel.innerHTML = `<div class="card empty-state" style="padding:36px;"><i class="fa-solid fa-spinner fa-spin" style="color:var(--teal-600);"></i><p>Loading ratings &amp; reviews...</p></div>`;
    try {
      const [mySummary, allRatings] = await Promise.all([
        api.request(`/users/${ctx.currentUser.id}/ratings`),
        api.request('/help-ratings')
      ]);

      const reviewsHtml = allRatings.length
        ? `<div class="rating-card-list">${allRatings.map((r) => `
            <article class="rating-card">
              <div class="rating-card-head">
                <div class="rating-person">${renderAvatar(r.helper)}<div><strong>${esc(r.helper.name)}</strong><small>Helped on #${r.requestId} ${esc(r.requestTitle)}</small></div></div>
                ${renderStars(r.overallRating)}
              </div>
              <div class="help-rating-subscores">
                <span>Overall: <strong>${r.overallRating}/5</strong></span>
                <span>Communication: <strong>${r.communicationRating}/5</strong></span>
                <span>Problem Solving: <strong>${r.problemSolvingRating}/5</strong></span>
              </div>
              <p class="rating-feedback-text">${esc(r.review || 'No written comment provided.')}</p>
              <div class="rating-card-meta"><span>Reviewed by <strong>${esc(r.requester.name)}</strong></span><span>${esc(formatDateTime(r.createdAt))}</span></div>
            </article>`).join('')}</div>`
        : `<div class="empty-state"><i class="fa-regular fa-star"></i><h4>No help reviews yet</h4><p>Complete a help session and rate your helper to see feedback here.</p></div>`;

      panel.innerHTML = `
        <div class="perf-summary-banner" style="margin-bottom:20px;">
          <div class="perf-summary-left">${renderAvatar(ctx.currentUser, 'avatar-lg')}<div><h3>My Helper Reputation</h3><p>Verified ratings earned from resolved Help &amp; Support sessions.</p></div></div>
          <div class="perf-summary-score"><strong>${mySummary.totalReviews ? Number(mySummary.averageOverallRating).toFixed(1) : '—'}</strong><span>${mySummary.totalReviews} review${mySummary.totalReviews === 1 ? '' : 's'}</span></div>
        </div>
        <div class="kpi-grid" style="margin-bottom:20px;">
          <div class="kpi-card"><div><div class="kpi-label">Overall Avg</div><div class="kpi-value">${Number(mySummary.averageOverallRating).toFixed(1)}</div></div><div class="kpi-icon amber"><i class="fa-solid fa-star"></i></div></div>
          <div class="kpi-card"><div><div class="kpi-label">Communication</div><div class="kpi-value">${Number(mySummary.averageCommunicationRating).toFixed(1)}</div></div><div class="kpi-icon blue"><i class="fa-regular fa-comments"></i></div></div>
          <div class="kpi-card"><div><div class="kpi-label">Problem Solving</div><div class="kpi-value">${Number(mySummary.averageProblemSolvingRating).toFixed(1)}</div></div><div class="kpi-icon emerald"><i class="fa-solid fa-lightbulb"></i></div></div>
          <div class="kpi-card"><div><div class="kpi-label">Total Reviews</div><div class="kpi-value">${mySummary.totalReviews}</div></div><div class="kpi-icon teal"><i class="fa-solid fa-award"></i></div></div>
        </div>
        <div class="card">
          <div class="card-header"><h3 class="card-title"><i class="fa-solid fa-star" style="color:#f59e0b;"></i> All Helper Reviews &amp; Feedback</h3></div>
          <div class="card-body">${reviewsHtml}</div>
        </div>`;
    } catch (err) {
      panel.innerHTML = `<div class="card empty-state"><p>${esc(err.message)}</p></div>`;
    }
  }

  // ---------- Detail Modal & Real-Time SSE Chat ----------
  function closeChatStream() {
    if (chatAbort) { chatAbort.abort(); chatAbort = null; }
  }

  function closeDetailModal() {
    closeChatStream();
    openRequestId = null;
    openDetail = null;
    chatPendingFiles = [];
    document.getElementById('helpDetailModal').classList.remove('open');
  }

  async function openDetailModal(requestId) {
    closeChatStream();
    openRequestId = requestId;
    chatPendingFiles = [];
    const modal = document.getElementById('helpDetailModal');
    const body = document.getElementById('helpDetailBody');
    document.getElementById('helpDetailTitle').textContent = `Help Request #${requestId}`;
    document.getElementById('helpDetailSub').textContent = 'Loading details...';
    body.innerHTML = `<div class="empty-state" style="padding:40px;"><i class="fa-solid fa-spinner fa-spin" style="color:var(--teal-600);"></i><p>Loading help request...</p></div>`;
    modal.classList.add('open');

    try {
      const detail = await api.request(`/help-requests/${requestId}`);
      openDetail = detail;
      renderDetailModal(detail);
      if (detail.canAccessChat) {
        await loadMessages(requestId);
        startChatStream(requestId);
        loadStats();
      }
    } catch (err) {
      body.innerHTML = `<div class="empty-state"><p>${esc(err.message)}</p></div>`;
      ctx.handleApiError(err);
    }
  }

  function renderDetailModal(d) {
    document.getElementById('helpDetailTitle').textContent = `#${d.id} ${d.title}`;
    document.getElementById('helpDetailSub').textContent = `${CATEGORY_LABELS[d.category] || d.category} · ${d.projectName} · Opened ${formatDateTime(d.createdAt)}`;
    const isAdmin = ctx.currentUser && ctx.currentUser.role === 'Admin';

    const contactHtml = d.requesterPhone
      ? `<div class="help-contact-box">
           <i class="fa-solid fa-phone" style="color:var(--teal-600);"></i>
           <div><strong>Contact Employee</strong><span>${esc(d.requesterPhone)} (explicitly shared for this request)</span></div>
           <a href="tel:${esc(d.requesterPhone)}" class="btn btn-secondary btn-sm">Call</a>
         </div>`
      : `<div class="help-contact-box muted">
           <i class="fa-solid fa-lock"></i>
           <div><strong>Phone Hidden (Privacy Default)</strong><span>${d.sharePhone && !d.canAccessChat ? 'Only assigned helper or Admin can view shared contact.' : 'Requester preferred in-app chat or has not shared a phone number.'}</span></div>
         </div>`;

    const ratingHtml = d.rating
      ? `<div class="help-saved-rating">
           <h4><i class="fa-solid fa-star" style="color:#f59e0b;"></i> Helper Review for ${esc(d.rating.helper.name)}</h4>
           <div class="help-rating-subscores">
             <span>Overall: ${renderStars(d.rating.overallRating)}</span>
             <span>Communication: <strong>${d.rating.communicationRating}/5</strong></span>
             <span>Problem Solving: <strong>${d.rating.problemSolvingRating}/5</strong></span>
           </div>
           <p style="font-size:0.86rem; color:var(--text-main); margin-top:6px;">${esc(d.rating.review || 'No written comment provided.')}</p>
           <small style="color:var(--text-muted); font-size:0.74rem; display:block; margin-top:6px;">Reviewed by ${esc(d.rating.requester.name)} · ${esc(formatDateTime(d.rating.createdAt))}</small>
         </div>`
      : d.canRate
        ? `<div class="help-saved-rating" style="display:flex; align-items:center; justify-content:space-between; gap:10px; flex-wrap:wrap;">
             <div>
               <h4 style="margin:0;"><i class="fa-solid fa-star" style="color:#f59e0b;"></i> Ready to rate ${esc(d.session.helper.name)}?</h4>
               <small style="color:var(--text-muted);">Share your honest experience to finalize this request as Closed.</small>
             </div>
             <button type="button" id="hdOpenRateBtn" class="btn btn-primary btn-sm"><i class="fa-solid fa-star"></i> Rate Helper</button>
           </div>`
        : '';

    const timelineHtml = (d.timeline || []).map((ev) => `
      <div class="help-tl-item"><strong>${esc(ev.label)}</strong><span>${esc(ev.detail)}</span><small>${esc(formatDateTime(ev.timestamp))}</small></div>`).join('');

    const chatPane = d.canAccessChat
      ? `<div class="help-chat-pane">
           <div class="help-chat-head">
             <div><strong><i class="fa-regular fa-comments"></i> Live In-App Chat</strong><small>Private to requester, helper &amp; Admin</small></div>
             <span id="helpChatStatus" class="help-live-pill"><i class="fa-solid fa-circle"></i> Connecting</span>
           </div>
           <div id="helpChatMessages" class="help-chat-messages"><div class="empty-state" style="padding:24px;"><p>Loading messages...</p></div></div>
           <form id="helpChatForm" class="help-chat-form">
             <div id="helpChatAttPreview" class="help-attachment-preview" style="margin-bottom:6px;"></div>
             <div class="help-chat-input-row">
               <label class="btn btn-secondary btn-sm help-file-btn" title="Attach file">
                 <i class="fa-solid fa-paperclip"></i>
                 <input type="file" id="helpChatFileInput" hidden multiple accept="image/png,image/jpeg,image/webp,image/gif,application/pdf,text/plain" />
               </label>
               <input type="text" id="helpChatInput" class="form-control" placeholder="Type a message..." maxlength="4000" />
               <button type="submit" id="helpChatSendBtn" class="btn btn-primary btn-sm"><i class="fa-solid fa-paper-plane"></i> Send</button>
             </div>
           </form>
         </div>`
      : `<div class="help-chat-pane locked">
           <div class="empty-state" style="padding:40px 20px;">
             <i class="fa-solid fa-lock"></i>
             <h4>Private Conversation</h4>
             <p>${d.status === 'OPEN' ? 'Click "Help This Employee" to accept this request and unlock the live chat.' : 'Only the requester, assigned helper, or an Admin can view this conversation.'}</p>
           </div>
         </div>`;

    document.getElementById('helpDetailBody').innerHTML = `
      <div class="help-detail-split">
        <div class="help-info-pane">
          <div style="display:flex; align-items:center; gap:8px; flex-wrap:wrap;">
            ${statusBadge(d.status)}
            ${priorityBadge(d.priority)}
            ${d.resolutionSuggested && d.status === 'IN_PROGRESS' ? '<span class="badge badge-teal no-dot">Helper Suggested Resolution</span>' : ''}
          </div>
          <div class="help-req-author">
            ${renderAvatar(d.requester)}
            <div><strong>${esc(d.requester.name)}</strong><small>${esc(d.requester.jobTitle || d.requester.role)} · Prefers ${esc(d.preferredContact === 'PHONE' ? 'Phone' : 'In-app Chat')}</small></div>
          </div>
          <p class="help-full-desc">${esc(d.description)}</p>
          ${renderAttachmentDisplay(d.attachments)}
          ${contactHtml}
          <div class="help-actions-bar">
            ${d.canAccept ? `<button type="button" id="hdAcceptBtn" class="btn btn-primary btn-sm"><i class="fa-solid fa-handshake-angle"></i> Help This Employee</button>` : ''}
            ${d.canSuggestResolution ? `<button type="button" id="hdSuggestBtn" class="btn btn-secondary btn-sm"><i class="fa-solid fa-lightbulb"></i> Suggest Resolution</button>` : ''}
            ${d.canResolve ? `<button type="button" id="hdResolveBtn" class="btn btn-primary btn-sm"><i class="fa-solid fa-check"></i> Mark as Resolved</button>` : ''}
            ${isAdmin ? `<select id="hdAdminStatus" class="filter-select" aria-label="Admin status control">${['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'].filter((st) => st !== 'RESOLVED' || d.status === 'RESOLVED' || (ctx.currentUser && String(d.requester.id) === String(ctx.currentUser.id))).map((st) => `<option value="${st}" ${d.status === st ? 'selected' : ''}>${STATUS_LABELS[st]}</option>`).join('')}</select>` : ''}
            ${d.canDelete ? `<button type="button" id="hdDeleteBtn" class="btn btn-danger btn-sm"><i class="fa-regular fa-trash-can"></i> Delete</button>` : ''}
          </div>
          ${d.session ? `<div class="help-helper-strip"><i class="fa-solid fa-user-check"></i> Assigned Helper: <strong>${esc(d.session.helper.name)}</strong> (${esc(d.session.status)})</div>` : ''}
          ${ratingHtml}
          <div class="help-timeline"><h4>Request History</h4>${timelineHtml}</div>
        </div>
        ${chatPane}
      </div>`;

    wireDetailActions(d);
  }

  // ---------- Confirmation & Rating Popups ----------
  function openConfirmResolvePopup(requestId, sessionId, helperName) {
    pendingResolveTarget = { requestId: Number(requestId), sessionId: sessionId ? Number(sessionId) : null, helperName: helperName || '' };
    document.getElementById('helpConfirmResolveModal').classList.add('open');
  }

  function closeConfirmResolvePopup() {
    pendingResolveTarget = null;
    document.getElementById('helpConfirmResolveModal').classList.remove('open');
  }

  function setPopupStar(field, val) {
    const n = Number(val) || 0;
    ratingDraft[field] = n;
    const picker = document.querySelector(`.help-star-picker[data-rating-field="${field}"]`);
    if (picker) {
      picker.querySelectorAll('.star-pick-btn').forEach((b) => {
        b.classList.toggle('active', Number(b.dataset.val) <= n);
      });
    }
    const labelMap = { overall: 'helpRateOverallLabel', communication: 'helpRateCommLabel', problemSolving: 'helpRateSolveLabel' };
    const lbl = document.getElementById(labelMap[field]);
    if (lbl) lbl.textContent = n ? STAR_TEXT[n] : 'Select rating';
  }

  function openRatePopup(requestId, sessionId, helperName) {
    document.getElementById('helpRateRequestId').value = requestId || '';
    document.getElementById('helpRateSessionId').value = sessionId || '';
    document.getElementById('helpRateHelperLabel').textContent = helperName ? `Helping you: ${helperName}` : 'Share honest feedback about your helper';
    document.getElementById('helpRateReviewInput').value = '';
    // Never pre-assign 5 stars — requester chooses independently!
    setPopupStar('overall', 0);
    setPopupStar('communication', 0);
    setPopupStar('problemSolving', 0);
    document.getElementById('helpRateModal').classList.add('open');
  }

  function closeRatePopup() {
    document.getElementById('helpRateModal').classList.remove('open');
  }

  function wireDetailActions(d) {
    const acceptBtn = document.getElementById('hdAcceptBtn');
    if (acceptBtn) acceptBtn.addEventListener('click', () => busy(acceptBtn, 'Accepting...', async () => {
      try {
        await api.request(`/help-requests/${d.id}/accept`, { method: 'POST' });
        ctx.showToast('You are now the helper! Live chat unlocked.');
        await openDetailModal(d.id);
        loadRequests(); loadStats();
      } catch (err) { ctx.handleApiError(err); }
    }));

    const suggestBtn = document.getElementById('hdSuggestBtn');
    if (suggestBtn) suggestBtn.addEventListener('click', () => busy(suggestBtn, 'Sending...', async () => {
      try {
        const note = window.prompt('Optional note explaining the solution:', '') || '';
        await api.request(`/help-requests/${d.id}/suggest-resolution`, { method: 'POST', body: JSON.stringify({ note }) });
        ctx.showToast('Resolution suggested to the requester.');
        await openDetailModal(d.id);
        loadRequests();
      } catch (err) { ctx.handleApiError(err); }
    }));

    const resolveBtn = document.getElementById('hdResolveBtn');
    if (resolveBtn) resolveBtn.addEventListener('click', () => {
      openConfirmResolvePopup(d.id, d.session ? d.session.id : null, d.session ? d.session.helper.name : '');
    });

    const openRateBtn = document.getElementById('hdOpenRateBtn');
    if (openRateBtn) openRateBtn.addEventListener('click', () => {
      openRatePopup(d.id, d.session.id, d.session.helper.name);
    });

    const adminSel = document.getElementById('hdAdminStatus');
    if (adminSel) adminSel.addEventListener('change', async () => {
      try {
        await api.request(`/help-requests/${d.id}`, { method: 'PUT', body: JSON.stringify({ status: adminSel.value }) });
        ctx.showToast(`Status updated to ${STATUS_LABELS[adminSel.value]}`);
        await openDetailModal(d.id);
        loadRequests(); loadStats();
      } catch (err) { ctx.handleApiError(err); }
    });

    const delBtn = document.getElementById('hdDeleteBtn');
    if (delBtn) delBtn.addEventListener('click', async () => {
      if (!window.confirm('Delete this help request permanently?')) return;
      await busy(delBtn, 'Deleting...', async () => {
        try {
          await api.request(`/help-requests/${d.id}`, { method: 'DELETE' });
          ctx.showToast('Help request deleted', 'info');
          closeDetailModal();
          loadRequests(); loadStats();
        } catch (err) { ctx.handleApiError(err); }
      });
    });

    const chatFile = document.getElementById('helpChatFileInput');
    if (chatFile) chatFile.addEventListener('change', async (e) => {
      chatPendingFiles = await readFilesToDataUrls(e.target.files, chatPendingFiles);
      chatFile.value = '';
      renderAttachmentChips(chatPendingFiles, document.getElementById('helpChatAttPreview'), (idx) => {
        chatPendingFiles.splice(idx, 1);
        renderAttachmentChips(chatPendingFiles, document.getElementById('helpChatAttPreview'), () => {});
      });
    });

    const chatForm = document.getElementById('helpChatForm');
    if (chatForm) chatForm.addEventListener('submit', (e) => {
      e.preventDefault();
      const input = document.getElementById('helpChatInput');
      const sendBtn = document.getElementById('helpChatSendBtn');
      const body = input.value.trim();
      if (!body && !chatPendingFiles.length) return;
      busy(sendBtn, '...', async () => {
        try {
          const msg = await api.request(`/help-requests/${d.id}/messages`, {
            method: 'POST',
            body: JSON.stringify({ body, attachments: chatPendingFiles })
          });
          input.value = '';
          chatPendingFiles = [];
          renderAttachmentChips([], document.getElementById('helpChatAttPreview'), () => {});
          appendMessageIfNew(msg);
        } catch (err) { ctx.handleApiError(err); }
      });
    });
  }

  function renderMessageBubble(m) {
    const isMe = ctx.currentUser && String(m.sender.id) === String(ctx.currentUser.id);
    return `
      <div class="chat-msg ${isMe ? 'mine' : ''}" data-msg-id="${m.id}">
        <div class="chat-msg-meta"><strong>${esc(isMe ? 'You' : m.sender.name)}</strong><span>${esc(formatDateTime(m.createdAt))}</span></div>
        <div class="chat-bubble">${esc(m.body)}${renderAttachmentDisplay(m.attachments)}</div>
      </div>`;
  }

  async function loadMessages(requestId) {
    const box = document.getElementById('helpChatMessages');
    if (!box) return;
    try {
      const msgs = await api.request(`/help-requests/${requestId}/messages`);
      if (!msgs.length) {
        box.innerHTML = `<div class="empty-state" style="padding:24px;"><p>No messages yet. Say hello to start the conversation!</p></div>`;
      } else {
        box.innerHTML = msgs.map(renderMessageBubble).join('');
        box.scrollTop = box.scrollHeight;
      }
    } catch (err) {
      box.innerHTML = `<div class="empty-state"><p>${esc(err.message)}</p></div>`;
    }
  }

  function appendMessageIfNew(msg) {
    const box = document.getElementById('helpChatMessages');
    if (!box || box.querySelector(`[data-msg-id="${msg.id}"]`)) return;
    if (box.querySelector('.empty-state')) box.innerHTML = '';
    box.insertAdjacentHTML('beforeend', renderMessageBubble(msg));
    box.scrollTop = box.scrollHeight;
  }

  // Real-time Server-Sent Events (SSE) using fetch() so JWT stays in Authorization header
  async function startChatStream(requestId) {
    closeChatStream();
    chatAbort = new AbortController();
    const pill = document.getElementById('helpChatStatus');
    try {
      const res = await fetch(`${api.API_BASE}/help-requests/${requestId}/messages/stream`, {
        headers: { Authorization: `Bearer ${api.getToken()}`, Accept: 'text/event-stream' },
        signal: chatAbort.signal
      });
      if (!res.ok || !res.body) {
        if (pill) { pill.className = 'help-live-pill offline'; pill.innerHTML = '<i class="fa-solid fa-circle"></i> Offline'; }
        return;
      }
      if (pill) { pill.className = 'help-live-pill live'; pill.innerHTML = '<i class="fa-solid fa-circle"></i> Live'; }

      const reader = res.body.getReader();
      const decoder = new TextDecoder();
      let buf = '';
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        buf += decoder.decode(value, { stream: true });
        const chunks = buf.split('\n\n');
        buf = chunks.pop() || '';
        for (const chunk of chunks) {
          let eventName = 'message';
          let dataLine = '';
          for (const line of chunk.split('\n')) {
            if (line.startsWith('event:')) eventName = line.slice(6).trim();
            else if (line.startsWith('data:')) dataLine += line.slice(5).trim();
          }
          if (eventName === 'message' && dataLine) {
            try { appendMessageIfNew(JSON.parse(dataLine)); } catch { /* ignore */ }
          } else if (eventName === 'status' && dataLine && openRequestId === requestId) {
            loadRequests(); loadStats();
          }
        }
      }
    } catch (err) {
      if (err && err.name !== 'AbortError' && pill) {
        pill.className = 'help-live-pill offline';
        pill.innerHTML = '<i class="fa-solid fa-circle"></i> Offline';
      }
    }
  }

  // ---------- Wire Static Events Once ----------
  function bindEventsOnce() {
    if (eventsBound) return;
    eventsBound = true;

    document.querySelectorAll('#helpSubTabs [data-help-tab]').forEach((b) => {
      b.addEventListener('click', () => setTab(b.dataset.helpTab));
    });
    document.getElementById('helpRefreshBtn').addEventListener('click', () => { loadStats(); if (activeTab === 'ratings') loadRatingsPanel(); else if (activeTab !== 'create') loadRequests(); });
    document.getElementById('helpNewReqQuickBtn').addEventListener('click', () => setTab('create'));
    document.getElementById('helpCancelCreateBtn').addEventListener('click', () => setTab('browse'));
    document.getElementById('closeHelpDetailBtn').addEventListener('click', closeDetailModal);
    document.getElementById('helpDetailModal').addEventListener('click', (e) => { if (e.target.id === 'helpDetailModal') closeDetailModal(); });

    // Confirm Resolution Popup events
    document.getElementById('closeHelpConfirmResolveBtn').addEventListener('click', closeConfirmResolvePopup);
    document.getElementById('cancelHelpResolveBtn').addEventListener('click', closeConfirmResolvePopup);
    document.getElementById('helpConfirmResolveModal').addEventListener('click', (e) => { if (e.target.id === 'helpConfirmResolveModal') closeConfirmResolvePopup(); });
    document.getElementById('confirmHelpResolveBtn').addEventListener('click', () => {
      const target = pendingResolveTarget;
      if (!target) return closeConfirmResolvePopup();
      const btn = document.getElementById('confirmHelpResolveBtn');
      busy(btn, 'Resolving...', async () => {
        try {
          if (target.sessionId) {
            await api.request(`/help-sessions/${target.sessionId}/complete`, { method: 'PUT' });
          } else {
            await api.request(`/help-requests/${target.requestId}`, { method: 'PUT', body: JSON.stringify({ status: 'RESOLVED' }) });
          }
          closeConfirmResolvePopup();
          ctx.showToast('Marked as Resolved!');
          if (openRequestId === target.requestId) await openDetailModal(target.requestId);
          loadRequests(); loadStats();
          if (target.sessionId) openRatePopup(target.requestId, target.sessionId, target.helperName);
        } catch (err) { ctx.handleApiError(err); }
      });
    });

    // Rate Your Help Experience Popup events
    document.getElementById('closeHelpRateModalBtn').addEventListener('click', closeRatePopup);
    document.getElementById('skipHelpRateBtn').addEventListener('click', closeRatePopup);
    document.getElementById('helpRateModal').addEventListener('click', (e) => { if (e.target.id === 'helpRateModal') closeRatePopup(); });
    document.querySelectorAll('.help-star-picker').forEach((picker) => {
      const field = picker.dataset.ratingField;
      picker.querySelectorAll('.star-pick-btn').forEach((star) => {
        star.addEventListener('mouseenter', () => {
          const h = Number(star.dataset.val);
          picker.querySelectorAll('.star-pick-btn').forEach((x) => x.classList.toggle('hovered', Number(x.dataset.val) <= h));
        });
        star.addEventListener('click', () => setPopupStar(field, star.dataset.val));
      });
      picker.addEventListener('mouseleave', () => {
        picker.querySelectorAll('.star-pick-btn').forEach((x) => x.classList.remove('hovered'));
      });
    });
    document.getElementById('helpRatePopupForm').addEventListener('submit', (e) => {
      e.preventDefault();
      if (!ratingDraft.overall || !ratingDraft.communication || !ratingDraft.problemSolving) {
        return ctx.showToast('Please select 1 to 5 stars for Overall, Communication, and Problem Solving.', 'error');
      }
      const sessionId = document.getElementById('helpRateSessionId').value;
      const reqId = Number(document.getElementById('helpRateRequestId').value);
      const review = document.getElementById('helpRateReviewInput').value.trim();
      const btn = document.getElementById('submitHelpRateBtn');
      busy(btn, 'Submitting...', async () => {
        try {
          await api.request(`/help-sessions/${sessionId}/rating`, {
            method: 'POST',
            body: JSON.stringify({
              overallRating: ratingDraft.overall,
              communicationRating: ratingDraft.communication,
              problemSolvingRating: ratingDraft.problemSolving,
              review
            })
          });
          closeRatePopup();
          ctx.showToast('Review submitted! Request finalized as Closed.');
          if (openRequestId === reqId) await openDetailModal(reqId);
          loadRequests(); loadStats();
          if (activeTab === 'ratings') loadRatingsPanel();
        } catch (err) { ctx.handleApiError(err); }
      });
    });

    document.getElementById('helpSearchInput').addEventListener('input', () => {
      clearTimeout(searchTimer);
      searchTimer = setTimeout(() => { currentPage = 0; loadRequests(); }, 250);
    });
    ['helpCategoryFilter', 'helpPriorityFilter', 'helpStatusFilter', 'helpProjectFilter'].forEach((id) => {
      document.getElementById(id).addEventListener('change', () => { currentPage = 0; loadRequests(); });
    });

    document.getElementById('helpRequestsGrid').addEventListener('click', (e) => {
      const qa = e.target.closest('[data-quick-accept]');
      if (qa) {
        e.stopPropagation();
        const id = Number(qa.dataset.quickAccept);
        busy(qa, '...', async () => {
          try {
            await api.request(`/help-requests/${id}/accept`, { method: 'POST' });
            ctx.showToast('Request accepted! Opening live chat...');
            loadRequests(); loadStats();
            openDetailModal(id);
          } catch (err) { ctx.handleApiError(err); }
        });
        return;
      }
      const qr = e.target.closest('[data-quick-resolve]');
      if (qr) {
        e.stopPropagation();
        openConfirmResolvePopup(qr.dataset.quickResolve, qr.dataset.sessionId, qr.dataset.helperName);
        return;
      }
      const qrt = e.target.closest('[data-quick-rate]');
      if (qrt) {
        e.stopPropagation();
        openRatePopup(qrt.dataset.quickRate, qrt.dataset.sessionId, qrt.dataset.helperName);
        return;
      }
      const card = e.target.closest('[data-open-help]');
      if (card) openDetailModal(Number(card.dataset.openHelp));
    });

    const attInput = document.getElementById('helpAttachmentsInput');
    attInput.addEventListener('change', async (e) => {
      pendingFiles = await readFilesToDataUrls(e.target.files, pendingFiles);
      attInput.value = '';
      const draw = () => renderAttachmentChips(pendingFiles, document.getElementById('helpAttachmentPreview'), (idx) => {
        pendingFiles.splice(idx, 1); draw();
      });
      draw();
    });

    document.getElementById('helpCreateForm').addEventListener('submit', (e) => {
      e.preventDefault();
      const btn = document.getElementById('helpSubmitCreateBtn');
      const projectVal = document.getElementById('helpProjectSelect').value;
      busy(btn, 'Submitting...', async () => {
        try {
          const created = await api.request('/help-requests', {
            method: 'POST',
            body: JSON.stringify({
              title: document.getElementById('helpTitle').value.trim(),
              projectId: projectVal ? Number(projectVal) : null,
              category: document.getElementById('helpCategorySelect').value,
              description: document.getElementById('helpDescription').value.trim(),
              priority: document.getElementById('helpPrioritySelect').value,
              preferredContact: document.getElementById('helpContactSelect').value,
              sharePhone: document.getElementById('helpSharePhone').checked,
              attachments: pendingFiles
            })
          });
          e.target.reset();
          pendingFiles = [];
          renderAttachmentChips([], document.getElementById('helpAttachmentPreview'), () => {});
          ctx.showToast(`Help request #${created.id} created!`);
          await loadStats();
          setTab('mine');
          openDetailModal(created.id);
        } catch (err) { ctx.handleApiError(err); }
      });
    });
  }

  async function loadProfileRatingCard(userId) {
    const body = document.getElementById('settingsHelpReputationBody');
    if (!body || !userId) return;
    try {
      const s = await api.request(`/users/${userId}/ratings`);
      if (!s.totalReviews) {
        body.innerHTML = `<p style="font-size:0.84rem; color:var(--text-muted);">No help &amp; support reviews yet. Help a teammate in <strong>Employee Help &amp; Support</strong> to earn ratings.</p>`;
        return;
      }
      const recent = (s.reviews || []).slice(0, 3).map((r) => `
        <div class="help-tl-item" style="margin-top:8px;">
          <strong>${renderStars(r.overallRating)} <small style="color:var(--text-muted); font-weight:500;">· ${esc(r.requester.name)} · ${esc(formatDateTime(r.createdAt))}</small></strong>
          <span>${esc(r.review || 'No written comment provided.')}</span>
        </div>`).join('');
      body.innerHTML = `
        <div style="display:flex; align-items:center; justify-content:space-between; gap:12px; margin-bottom:10px;">
          <div>${renderStars(s.averageOverallRating)}</div>
          <span class="badge badge-teal no-dot">${s.totalReviews} review${s.totalReviews === 1 ? '' : 's'}</span>
        </div>
        <div class="help-rating-subscores">
          <span>Communication: <strong>${Number(s.averageCommunicationRating).toFixed(1)}/5</strong></span>
          <span>Problem Solving: <strong>${Number(s.averageProblemSolvingRating).toFixed(1)}/5</strong></span>
        </div>
        ${recent}`;
    } catch {
      body.innerHTML = `<p style="font-size:0.84rem; color:var(--text-muted);">Unable to load help ratings right now.</p>`;
    }
  }

  window.WorkSphereHelp = {
    onViewShown(newCtx) {
      ctx = newCtx;
      bindEventsOnce();
      populateProjectDropdowns();
      loadStats();
      if (activeTab === 'ratings') loadRatingsPanel();
      else if (activeTab !== 'create') loadRequests();
    },
    onViewHidden() {
      closeChatStream();
    },
    loadProfileRatingCard
  };
})();
