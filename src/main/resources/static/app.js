// Minimal client for the Banking Operations Copilot API. All rendering escapes user/model text.
const state = { token: sessionStorage.getItem('token'), user: JSON.parse(sessionStorage.getItem('user') || 'null'), categories: [] };
const $ = (s) => document.querySelector(s);
const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const badge = (v) => `<span class="badge ${esc(v)}">${esc(v)}</span>`;

async function api(path, opts = {}) {
  const headers = { ...(opts.body && !(opts.body instanceof FormData) ? { 'Content-Type': 'application/json' } : {}), ...(state.token ? { Authorization: 'Bearer ' + state.token } : {}) };
  const res = await fetch(path, { ...opts, headers, body: opts.body && !(opts.body instanceof FormData) ? JSON.stringify(opts.body) : opts.body });
  if (res.status === 401 && state.token) { logout(); throw new Error('Session expired, please sign in again'); }
  const text = await res.text();
  const data = text ? JSON.parse(text) : null;
  if (!res.ok) throw new Error((data && (data.detail + (data.errors ? '\n- ' + data.errors.join('\n- ') : ''))) || res.statusText);
  return data;
}

function showModal(html) { $('#modalBody').innerHTML = html; $('#modal').showModal(); }
$('#modalClose').onclick = () => $('#modal').close();

// ---------- auth ----------
$('#loginForm').onsubmit = async (e) => {
  e.preventDefault();
  const f = new FormData(e.target);
  try {
    const r = await api('/api/auth/login', { method: 'POST', body: { username: f.get('username'), password: f.get('password') } });
    state.token = r.accessToken; state.user = r.user;
    sessionStorage.setItem('token', r.accessToken); sessionStorage.setItem('user', JSON.stringify(r.user));
    start();
  } catch (err) { $('#loginError').textContent = err.message; }
};
function logout() { sessionStorage.clear(); state.token = null; location.reload(); }

function start() {
  $('#login').hidden = true; $('#app').hidden = false;
  document.body.classList.toggle('supervisor', state.user.role === 'SUPERVISOR');
  $('#who').innerHTML = `${esc(state.user.fullName)} (${esc(state.user.role)}, ${esc(state.user.branch)}) <button class="secondary" id="logout">Sign out</button>`;
  $('#logout').onclick = logout;
  loadCategories();
}

document.querySelectorAll('nav button').forEach((b) => b.onclick = () => {
  document.querySelectorAll('nav button').forEach((x) => x.classList.toggle('active', x === b));
  document.querySelectorAll('.tab').forEach((t) => t.hidden = t.id !== 'tab-' + b.dataset.tab);
  ({ requests: loadMyRequests, approvals: loadApprovals, audit: loadAudit, docs: loadDocs })[b.dataset.tab]?.();
});

// ---------- copilot ----------
$('#askForm').onsubmit = async (e) => {
  e.preventDefault();
  const f = new FormData(e.target);
  const btn = e.target.querySelector('button'); btn.disabled = true;
  $('#answer').innerHTML = '<p class="muted">Thinking...</p>';
  try {
    const a = await api('/api/copilot/ask', { method: 'POST', body: { question: f.get('question'), prepareRequest: f.get('prepareRequest') === 'on' } });
    renderAnswer(a);
  } catch (err) { $('#answer').innerHTML = `<p class="error">${esc(err.message)}</p>`; }
  btn.disabled = false;
};

function renderAnswer(a) {
  let html = `<p>${badge(a.outcome)} ${a.mode === 'FALLBACK' ? badge('FALLBACK') : ''} <span class="muted">run ${esc(a.runId)}</span></p>`;
  if (a.outcome === 'ANSWERED') html += `<div class="answer">${esc(a.answer)}</div>`;
  if (a.outcome === 'REFUSED') html += `<div class="answer">${esc(a.refusalReason)}</div>`;
  if (a.outcome === 'CLARIFICATION_NEEDED') html += `<div class="answer">Please clarify:\n${a.clarificationQuestions.map((q) => '- ' + esc(q)).join('\n')}</div>`;
  if (a.citations?.length) {
    html += '<h3>Sources</h3><ol class="citations">' + a.citations.map((c) =>
      `<li><b>[${esc(c.sourceId)}]</b> ${esc(c.documentTitle)} <span class="muted">(${esc(c.sourceFilename)}, ${esc(c.location)}, v${esc(c.documentVersion)})</span><br><span class="muted">${esc(c.snippet)}</span></li>`).join('') + '</ol>';
  }
  if (a.requestDraft) {
    const d = a.requestDraft;
    html += `<h3>Suggested service request</h3><p>${esc(d.category)}: ${esc(d.title)}</p><pre>${esc(JSON.stringify(d.fields, null, 2))}</pre>`;
    if (d.missingFields.length) html += `<p class="muted">Missing: ${esc(d.missingFields.join(', '))}</p>`;
    html += `<p class="muted">${esc(d.rationale)}</p><button id="useDraft">Open as draft</button>`;
  }
  html += `<details class="trace"><summary>Agent trace and usage</summary><ul>${a.agentTrace.map((s) => `<li>${esc(s.agent)}: ${esc(s.status)} (${s.durationMs} ms) ${esc(s.summary)}</li>`).join('')}</ul>
    ${a.fallbackReason ? `<p>Fallback reason: ${esc(a.fallbackReason)}</p>` : ''}
    <p>Tokens: ${a.usage?.totalTokens ?? 0}, estimated cost: $${a.usage?.estimatedCostUsd ?? 0}, latency ${a.usage?.latencyMs ?? 0} ms</p></details>`;
  $('#answer').innerHTML = html;
  if (a.requestDraft) $('#useDraft').onclick = () => { fillRequestForm(a.requestDraft.category, a.requestDraft.title, a.requestDraft.fields, null, a.runId); document.querySelector('nav button[data-tab=requests]').click(); };
}

// ---------- requests ----------
async function loadCategories() {
  state.categories = await api('/api/requests/categories');
  $('#categorySelect').innerHTML = state.categories.map((c) => `<option value="${esc(c.category)}">${esc(c.label)}</option>`).join('');
  $('#categorySelect').onchange = () => renderFieldInputs({});
  renderFieldInputs({});
}
function renderFieldInputs(values) {
  const cat = state.categories.find((c) => c.category === $('#categorySelect').value);
  $('#fieldInputs').innerHTML = cat.fields.map((f) => f.allowedValues.length
    ? `<label>${esc(f.label)}${f.required ? ' *' : ''} <select name="f_${esc(f.name)}"><option value=""></option>${f.allowedValues.map((v) => `<option ${values[f.name] === v ? 'selected' : ''}>${esc(v)}</option>`).join('')}</select></label>`
    : `<label>${esc(f.label)}${f.required ? ' *' : ''} <input name="f_${esc(f.name)}" value="${esc(values[f.name] || '')}" placeholder="${esc(f.hint)}"></label>`).join('');
}
function fillRequestForm(category, title, fields, editId, runId) {
  const form = $('#requestForm');
  form.category.value = category; form.category.disabled = !!editId;
  renderFieldInputs(fields || {});
  form.title.value = title || ''; form.editId.value = editId || ''; form.copilotRunId.value = runId || '';
  $('#saveRequestBtn').textContent = editId ? 'Save changes' : 'Save draft';
  $('#cancelEdit').hidden = !editId;
}
$('#cancelEdit').onclick = () => fillRequestForm(state.categories[0].category, '', {}, null, null);
function collectDetails(form) {
  const details = {};
  [...new FormData(form).entries()].forEach(([k, v]) => { if (k.startsWith('f_') && v) details[k.slice(2)] = v; });
  return details;
}
$('#requestForm').onsubmit = async (e) => {
  e.preventDefault();
  const form = e.target; $('#requestError').textContent = '';
  try {
    if (form.editId.value) {
      await api('/api/requests/' + form.editId.value, { method: 'PUT', body: { title: form.title.value, details: collectDetails(form) } });
    } else {
      await api('/api/requests', { method: 'POST', body: { category: form.category.value, title: form.title.value, details: collectDetails(form), copilotRunId: form.copilotRunId.value || null } });
    }
    fillRequestForm(state.categories[0].category, '', {}, null, null);
    loadMyRequests();
  } catch (err) { $('#requestError').textContent = err.message; }
};

function requestTable(rows, actions) {
  if (!rows.length) return '<p class="muted">Nothing here.</p>';
  return `<div class="table-wrap"><table><tr><th>Ref</th><th>Category</th><th>Title</th><th>By</th><th>Status</th><th>Decision</th><th></th></tr>${rows.map((r) =>
    `<tr><td>${esc(r.reference)}</td><td>${esc(r.categoryLabel)}</td><td>${esc(r.title)}${r.missingRequiredFields.length ? `<br><span class="muted">missing: ${esc(r.missingRequiredFields.join(', '))}</span>` : ''}</td>
     <td>${esc(r.requester)}</td><td>${badge(r.status)}</td><td>${esc(r.decision || '')} ${r.decidedBy ? 'by ' + esc(r.decidedBy) : ''}${r.decisionReason ? `<br><span class="muted">${esc(r.decisionReason)}</span>` : ''}${r.executionOutcome ? `<br><span class="muted">${esc(r.executionOutcome)}</span>` : ''}</td>
     <td class="actions">${actions(r)}</td></tr>`).join('')}</table></div>`;
}
async function loadMyRequests() {
  const rows = await api('/api/requests');
  state.mine = rows;
  $('#myRequests').innerHTML = requestTable(rows, (r) => `<button class="secondary" data-history="${r.id}">History</button>` +
    (r.status === 'DRAFT' ? `<button class="secondary" data-edit="${r.id}">Edit</button><button data-submit="${r.id}">Submit</button>` : ''));
  bindRequestActions('#myRequests');
}
function bindRequestActions(root) {
  document.querySelectorAll(`${root} [data-history]`).forEach((b) => b.onclick = () => showHistory(b.dataset.history));
  document.querySelectorAll(`${root} [data-edit]`).forEach((b) => b.onclick = () => {
    const r = state.mine.find((x) => String(x.id) === b.dataset.edit);
    fillRequestForm(r.category, r.title, r.details, r.id, null); window.scrollTo(0, 0);
  });
  document.querySelectorAll(`${root} [data-submit]`).forEach((b) => b.onclick = async () => {
    try { await api(`/api/requests/${b.dataset.submit}/submit`, { method: 'POST' }); loadMyRequests(); } catch (err) { showModal(`<p class="error">${esc(err.message)}</p>`); }
  });
}
async function showHistory(id) {
  const h = await api(`/api/requests/${id}/history`);
  showModal('<h3>Change history</h3><table><tr><th>When</th><th>Who</th><th>Action</th><th>Status</th><th>Changes / comment</th></tr>' + h.map((x) =>
    `<tr><td>${esc(new Date(x.createdAt).toLocaleString())}</td><td>${esc(x.actor)}</td><td>${esc(x.action)}</td><td>${esc(x.fromStatus || '')} &rarr; ${esc(x.toStatus || '')}</td><td>${esc(x.changes || '')} ${esc(x.comment || '')}</td></tr>`).join('') + '</table>');
}

// ---------- approvals (supervisor) ----------
async function loadApprovals() {
  const [queue, all] = await Promise.all([api('/api/approvals/queue'), api('/api/approvals/requests')]);
  $('#queue').innerHTML = requestTable(queue, (r) => `<button data-review="${r.id}">Review</button>`);
  $('#allRequests').innerHTML = requestTable(all, (r) => `<button class="secondary" data-history="${r.id}">History</button>` +
    (r.status === 'APPROVED' ? `<button data-execute="${r.id}">Execute</button>` : ''));
  document.querySelectorAll('#queue [data-review]').forEach((b) => b.onclick = () => review(b.dataset.review));
  document.querySelectorAll('#allRequests [data-history]').forEach((b) => b.onclick = () => showHistory(b.dataset.history));
  document.querySelectorAll('#allRequests [data-execute]').forEach((b) => b.onclick = () => decide(b.dataset.execute, 'execute', null));
}
async function review(id) {
  const v = await api('/api/approvals/' + id);
  const r = v.request;
  const cat = state.categories.find((c) => c.category === r.category);
  showModal(`<h3>${esc(r.reference)}: ${esc(r.title)}</h3>
    <p>Requested by ${esc(r.requesterName)} (${esc(r.requester)}), ${badge(r.status)}</p>
    <p>Validation: ${v.valid ? '<span class="badge APPROVED">valid</span>' : '<span class="badge REJECTED">invalid</span><br>' + esc(v.validationErrors.join('; '))}</p>
    <form id="reviewForm">
      <label>Title <input name="title" value="${esc(r.title)}"></label>
      ${cat.fields.map((f) => `<label>${esc(f.label)} <input name="f_${esc(f.name)}" value="${esc(r.details[f.name] || '')}"></label>`).join('')}
      <label>Comment / reason <textarea name="comment" rows="2"></textarea></label>
      <label class="inline"><input type="checkbox" name="executeNow" checked> Execute the simulated action immediately after approval</label>
      <p class="actions"><button type="button" data-act="approve">Approve</button><button type="button" data-act="edit-approve" class="secondary">Save edits and approve</button><button type="button" data-act="reject" class="danger">Reject</button></p>
      <p class="error" id="reviewError"></p>
    </form>`);
  document.querySelectorAll('#reviewForm [data-act]').forEach((b) => b.onclick = () => {
    const f = $('#reviewForm');
    const body = b.dataset.act === 'reject' ? { reason: f.comment.value }
      : b.dataset.act === 'approve' ? { comment: f.comment.value, executeNow: f.executeNow.checked }
      : { title: f.title.value, details: collectDetails(f), comment: f.comment.value, executeNow: f.executeNow.checked };
    decide(id, b.dataset.act, body);
  });
}
async function decide(id, act, body) {
  try {
    await api(`/api/approvals/${id}/${act}`, { method: 'POST', body: body || undefined });
    if ($('#modal').open) $('#modal').close();
    loadApprovals();
  } catch (err) {
    if ($('#reviewError')) $('#reviewError').textContent = err.message; else showModal(`<p class="error">${esc(err.message)}</p>`);
  }
}

// ---------- audit & documents ----------
async function loadAudit() {
  const [summary, events] = await Promise.all([api('/api/audit/ai-usage/summary'), api('/api/audit/events')]);
  $('#usageSummary').innerHTML = `<div class="table-wrap"><table><tr><th>Component</th><th>Model</th><th>Calls</th><th>Prompt tokens</th><th>Completion tokens</th><th>Est. cost (USD)</th></tr>${summary.map((s) =>
    `<tr><td>${esc(s.component)}</td><td>${esc(s.model)}</td><td>${s.calls}</td><td>${s.promptTokens}</td><td>${s.completionTokens}</td><td>${esc(s.estimatedCostUsd)}</td></tr>`).join('')}</table></div>`;
  $('#auditEvents').innerHTML = `<div class="table-wrap"><table><tr><th>When</th><th>Actor</th><th>Action</th><th>Entity</th><th>Run id</th><th>Details</th></tr>${events.map((e) =>
    `<tr><td>${esc(new Date(e.createdAt).toLocaleString())}</td><td>${esc(e.actor)}</td><td>${esc(e.action)}</td><td>${esc(e.entityType || '')} ${esc(e.entityId || '')}</td><td class="muted">${esc(e.runId || '')}</td><td class="muted">${esc(e.details || '')}</td></tr>`).join('')}</table></div>`;
}
async function loadDocs() {
  const docs = await api('/api/documents');
  $('#docList').innerHTML = `<div class="table-wrap"><table><tr><th>Title</th><th>File</th><th>Format</th><th>Version</th><th>Pages/sections</th><th>Chunks</th><th>Ingested</th></tr>${docs.map((d) =>
    `<tr><td>${esc(d.title)}</td><td>${esc(d.sourceFilename)}</td><td>${esc(d.format)}</td><td>${esc(d.docVersion)}</td><td>${d.pageCount}</td><td>${d.chunkCount}</td><td>${esc(new Date(d.ingestedAt).toLocaleString())}</td></tr>`).join('')}</table></div>`;
}
$('#uploadForm').onsubmit = async (e) => {
  e.preventDefault();
  try { const r = await api('/api/admin/documents', { method: 'POST', body: new FormData(e.target) }); $('#uploadResult').textContent = JSON.stringify(r, null, 2); loadDocs(); }
  catch (err) { $('#uploadResult').textContent = err.message; }
};

if (state.token && state.user) start();
