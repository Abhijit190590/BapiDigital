/**
 * Bapi Digital admin: orders, returns, complaints, customers, business & legal, staff, security, compliance.
 * Sections are shown or hidden by role (OWNER / MANAGER / SUPPORT); the server enforces the same rules.
 */
(function () {
  if (!API.isLoggedIn()) return;
  const role = (() => { try { return JSON.parse(localStorage.getItem('bapi_user') || '{}').role || ''; } catch (e) { return ''; } })();
  window.AdminRole = { role, canEditCatalog: () => role === 'OWNER' || role === 'MANAGER', isOwner: () => role === 'OWNER' };

  const $ = (id) => document.getElementById(id);
  const V = {
    STATUS: { PENDING_PAYMENT: 'Awaiting payment', PLACED: 'Placed', CONFIRMED: 'Confirmed', PACKED: 'Packed', SHIPPED: 'Shipped',
      OUT_FOR_DELIVERY: 'Out for delivery', READY_FOR_PICKUP: 'Ready for pickup', DELIVERED: 'Delivered', PICKED_UP: 'Collected', CANCELLED: 'Cancelled' },
    NEXT: { PENDING_PAYMENT: ['CANCELLED'], PLACED: ['CONFIRMED', 'CANCELLED'], CONFIRMED: ['PACKED', 'CANCELLED'],
      PACKED: ['SHIPPED', 'READY_FOR_PICKUP', 'CANCELLED'], SHIPPED: ['OUT_FOR_DELIVERY', 'DELIVERED'], OUT_FOR_DELIVERY: ['DELIVERED'],
      READY_FOR_PICKUP: ['PICKED_UP', 'CANCELLED'] },
  };
  const date = (d) => d ? new Date(d).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : '—';
  const pill = (s, label) => `<span class="status-pill s-${escapeHtml(s)}">${escapeHtml(label || V.STATUS[s] || s)}</span>`;
  const head = (title, extra = '') => `<div class="section-header"><h2>${title}</h2>${extra}</div>`;
  const err = (box, e) => { box.innerHTML = `<p class="ops-error">${escapeHtml(e.message)}</p>`; };

  // Hide menu entries this role cannot use
  document.querySelectorAll('.sidebar-nav a[data-roles]').forEach(a => {
    if (!a.dataset.roles.split(' ').includes(role)) a.hidden = true;
  });
  const roleBadge = document.createElement('div');
  roleBadge.className = 'role-badge';
  roleBadge.textContent = 'Signed in as ' + (role ? role.charAt(0) + role.slice(1).toLowerCase() : 'staff');
  document.querySelector('.sidebar-footer')?.prepend(roleBadge);

  // ---------- Orders ----------
  async function orders(box, status = '') {
    box.innerHTML = head('🧾 Orders', `<select id="oFilter" class="form-control" style="width:auto">
      <option value="">All statuses</option>${Object.entries(V.STATUS).map(([k, v]) => `<option value="${k}" ${k === status ? 'selected' : ''}>${v}</option>`).join('')}</select>`)
      + '<div id="oList">Loading…</div>';
    $('oFilter').onchange = () => orders(box, $('oFilter').value);
    try {
      const page = await API.admin.orders(status);
      $('oList').innerHTML = page.content.length ? `<div class="table-wrap"><table class="admin-table"><thead><tr><th>Order</th><th>Date</th><th>Customer</th>
        <th>Type</th><th>Payment</th><th>Total</th><th>Status</th><th></th></tr></thead><tbody>
        ${page.content.map(o => `<tr><td><strong>${escapeHtml(o.orderNumber)}</strong></td><td>${date(o.createdAt)}</td>
          <td>${escapeHtml(o.customerName || '')}<br><small>${escapeHtml(o.customerPhone || '')}</small></td>
          <td>${o.fulfilment === 'PICKUP' ? '🏬 Pickup' : '🚚 Delivery'}</td>
          <td>${escapeHtml(o.paymentMethod)}<br><small>${escapeHtml(o.paymentStatus)}</small></td>
          <td>${formatPrice(o.total)}</td><td>${pill(o.status)}</td>
          <td><button class="btn btn-sm btn-outline" data-order="${escapeHtml(o.orderNumber)}">Open</button></td></tr>`).join('')}
        </tbody></table></div>` : '<p>No orders.</p>';
      $('oList').onclick = (e) => { const b = e.target.closest('[data-order]'); if (b) orderDetail(box, b.dataset.order); };
    } catch (e) { err($('oList'), e); }
  }

  async function orderDetail(box, num) {
    box.innerHTML = 'Loading…';
    try {
      const o = await API.admin.order(num);
      const a = o.shippingAddress;
      const next = (V.NEXT[o.status] || []).filter(s => o.fulfilment === 'PICKUP'
        ? !['SHIPPED', 'OUT_FOR_DELIVERY', 'DELIVERED'].includes(s) : !['READY_FOR_PICKUP', 'PICKED_UP'].includes(s));
      box.innerHTML = head('🧾 ' + escapeHtml(o.orderNumber), '<button class="btn btn-sm btn-outline" id="back">← Back</button>') +
        `<p>${pill(o.status)} · ${escapeHtml(o.paymentMethod)} / ${escapeHtml(o.paymentStatus)} · ${date(o.createdAt)}</p>
        <p><strong>${escapeHtml(o.customerName || '')}</strong> ${escapeHtml(o.customerPhone || '')} ${escapeHtml(o.customerEmail || '')}<br>
        ${o.fulfilment === 'PICKUP' ? 'Store pickup' : a ? escapeHtml([a.line1, a.line2, a.city, a.state, a.pincode].filter(Boolean).join(', ')) : ''}</p>
        <ul>${o.items.map(i => `<li>${escapeHtml(i.name)} × ${i.quantity} — ${formatPrice(i.lineTotal)}</li>`).join('')}</ul>
        <p>Total <strong>${formatPrice(o.total)}</strong>${o.refundedAmount ? ` · Refunded ${formatPrice(o.refundedAmount)}` : ''}</p>
        ${o.customerNote ? `<p><em>Note: ${escapeHtml(o.customerNote)}</em></p>` : ''}
        ${next.length ? `<div class="ops-form"><h3>Update status</h3>
          <select id="nextSt" class="form-control">${next.map(s => `<option value="${s}">${V.STATUS[s]}</option>`).join('')}</select>
          <input id="courier" class="form-control" placeholder="Courier (when shipping)">
          <input id="trk" class="form-control" placeholder="Tracking number">
          <input id="stNote" class="form-control" placeholder="Note shown to customer">
          <button class="btn btn-primary" id="stSave">Save</button></div>` : ''}
        <h3>History</h3><ul>${o.history.map(h => `<li>${date(h.at)} — ${escapeHtml(V.STATUS[h.status] || h.status)} ${escapeHtml(h.note || '')} <small>(${escapeHtml(h.by || '')})</small></li>`).join('')}</ul>`;
      $('back').onclick = () => orders(box);
      if ($('stSave')) $('stSave').onclick = async () => {
        try {
          await API.admin.setOrderStatus(num, { status: $('nextSt').value, courier: $('courier').value, trackingNumber: $('trk').value, note: $('stNote').value });
          showToast('Order updated');
          orderDetail(box, num);
        } catch (e) { showToast(e.message, 'error'); }
      };
    } catch (e) { err(box, e); }
  }

  // ---------- Returns ----------
  const RNEXT = { REQUESTED: ['APPROVED', 'REJECTED'], APPROVED: ['RECEIVED', 'REJECTED'], RECEIVED: ['REFUNDED', 'REPLACED'] };
  async function returns(box) {
    box.innerHTML = head('↩️ Returns & replacements') + '<div id="rList">Loading…</div>';
    try {
      const list = await API.admin.returns();
      $('rList').innerHTML = list.length ? list.map(r => {
        const next = (RNEXT[r.status] || []).filter(s => !(s === 'REFUNDED' && r.type !== 'RETURN') && !(s === 'REPLACED' && r.type !== 'REPLACEMENT'));
        return `<div class="ops-card"><div><strong>${escapeHtml(r.number)}</strong> · order ${escapeHtml(r.orderNumber)} ${pill(r.status, r.status)}</div>
          <p>${r.type === 'RETURN' ? 'Refund' : 'Replacement'} · ${escapeHtml(r.reason)} · ${formatPrice(r.refundAmount)}</p>
          <ul>${r.items.map(i => `<li>${escapeHtml(i.name)} × ${i.quantity}</li>`).join('')}</ul>
          ${r.details ? `<p>${escapeHtml(r.details)}</p>` : ''}
          ${next.length && AdminRole.canEditCatalog() ? `<div>${next.map(s => `<button class="btn btn-sm btn-outline" data-ret="${escapeHtml(r.number)}" data-st="${s}">${s}</button>`).join(' ')}</div>` : ''}</div>`;
      }).join('') : '<p>No return requests.</p>';
      $('rList').onclick = async (e) => {
        const b = e.target.closest('[data-ret]');
        if (!b) return;
        const note = prompt(b.dataset.st === 'REJECTED' ? 'Reason for rejecting (required):' : 'Note for the customer (optional):', '');
        if (note === null) return;
        try { await API.admin.updateReturn(b.dataset.ret, { status: b.dataset.st, note }); showToast('Return updated'); returns(box); }
        catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('rList'), e); }
  }

  // ---------- Complaints ----------
  async function complaints(box) {
    box.innerHTML = head('📮 Complaints') + '<p><small>Acknowledge within 48 hours, resolve within 30 days.</small></p><div id="cList">Loading…</div>';
    try {
      const list = await API.admin.complaints();
      const now = Date.now();
      $('cList').innerHTML = list.length ? list.map(c => {
        const late = !['RESOLVED', 'CLOSED'].includes(c.status) &&
          (new Date(c.resolveBy).getTime() < now || (!c.acknowledgedAt && new Date(c.acknowledgeBy).getTime() < now));
        return `<details class="ops-card"><summary><strong>${escapeHtml(c.ticket)}</strong> · ${escapeHtml(c.subject)} ${pill(c.status, c.status)}${late ? ' <span class="pill-hidden">OVERDUE</span>' : ''}</summary>
          <p>${escapeHtml(c.name)} · ${escapeHtml(c.email)} ${escapeHtml(c.phone || '')}${c.orderNumber ? ' · order ' + escapeHtml(c.orderNumber) : ''}<br>
          <small>${escapeHtml(c.category)} · filed ${date(c.createdAt)} · resolve by ${date(c.resolveBy)}</small></p>
          <p>${escapeHtml(c.message)}</p>
          <ul>${(c.replies || []).map(r => `<li>${r.internal ? '🔒 ' : ''}${escapeHtml(r.by)}: ${escapeHtml(r.message)} <small>${date(r.at)}</small></li>`).join('')}</ul>
          <div class="ops-form" data-ticket="${escapeHtml(c.ticket)}">
            <textarea class="form-control" rows="2" placeholder="Reply to the customer (or an internal note)"></textarea>
            <label><input type="checkbox"> Internal note</label>
            <select class="form-control">${['', 'ACKNOWLEDGED', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'].map(s => `<option value="${s}">${s || 'Keep status'}</option>`).join('')}</select>
            <button class="btn btn-sm btn-primary">Send</button></div></details>`;
      }).join('') : '<p>No complaints.</p>';
      $('cList').onclick = async (e) => {
        const f = e.target.closest('[data-ticket]');
        if (!f || e.target.tagName !== 'BUTTON') return;
        try {
          await API.admin.respondComplaint(f.dataset.ticket, { message: f.querySelector('textarea').value,
            internal: f.querySelector('input').checked, status: f.querySelector('select').value || null });
          showToast('Saved');
          complaints(box);
        } catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('cList'), e); }
  }

  // ---------- Customers ----------
  async function customers(box, q = '') {
    box.innerHTML = head('👥 Customers', `<input id="cuQ" class="form-control" style="width:220px" placeholder="Search name, email, phone" value="${escapeHtml(q)}">`)
      + '<div id="cuList">Loading…</div>';
    $('cuQ').onchange = () => customers(box, $('cuQ').value);
    try {
      const list = await API.admin.customers(q);
      $('cuList').innerHTML = list.length ? `<div class="table-wrap"><table class="admin-table"><thead><tr><th>Name</th><th>Contact</th><th>Orders</th><th>Joined</th><th>Status</th><th>Actions</th></tr></thead><tbody>
        ${list.map(c => `<tr><td>${escapeHtml(c.name)}</td><td>${escapeHtml(c.email)}<br><small>${escapeHtml(c.phone || '')}</small></td><td>${c.orders}</td><td>${date(c.createdAt)}</td>
          <td>${c.active ? 'Active' : 'Blocked'}${c.deletionRequestedAt ? '<br><span class="pill-hidden">Deletion requested</span>' : ''}</td>
          <td>${AdminRole.canEditCatalog() ? `<button class="btn btn-sm btn-outline" data-block="${escapeHtml(c.id)}" data-active="${!c.active}">${c.active ? 'Block' : 'Unblock'}</button>` : ''}
          <button class="btn btn-sm btn-outline" data-data="${escapeHtml(c.id)}">Data</button>
          ${AdminRole.isOwner() ? `<button class="btn btn-sm btn-danger" data-erase="${escapeHtml(c.id)}">Erase</button>` : ''}</td></tr>`).join('')}
        </tbody></table></div>` : '<p>No customers.</p>';
      $('cuList').onclick = async (e) => {
        const t = e.target.closest('button');
        if (!t) return;
        try {
          if (t.dataset.block) {
            const reason = prompt('Reason (kept in the audit log):', '');
            if (reason === null) return;
            await API.admin.setCustomerActive(t.dataset.block, t.dataset.active === 'true', reason);
          } else if (t.dataset.data) {
            const data = await API.admin.customer(t.dataset.data);
            const url = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }));
            Object.assign(document.createElement('a'), { href: url, download: 'customer-data.json' }).click();
            return;
          } else if (t.dataset.erase) {
            if (!confirm('Permanently erase this customer? Orders are kept without personal details. This cannot be undone.')) return;
            await API.admin.eraseCustomer(t.dataset.erase);
          }
          showToast('Done');
          customers(box, q);
        } catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('cuList'), e); }
  }

  // ---------- Business details ----------
  const BIZ = [['legalName', 'Legal business name'], ['tradeName', 'Trade name'], ['registeredAddress', 'Registered address'],
    ['gstin', 'GSTIN'], ['pan', 'PAN'], ['email', 'Contact email'], ['phone', 'Contact phone'], ['supportHours', 'Support hours'],
    ['grievanceOfficerName', 'Grievance officer name'], ['grievanceOfficerDesignation', 'Officer designation'],
    ['grievanceOfficerEmail', 'Officer email'], ['grievanceOfficerPhone', 'Officer phone'],
    ['pickupAddress', 'Store pickup address'], ['pickupHours', 'Pickup hours']];
  const NUMS = [['returnWindowDays', 'Return window (days)'], ['shippingFee', 'Delivery fee (₹)'], ['freeShippingAbove', 'Free delivery above (₹)'],
    ['orderRetentionDays', 'Keep order personal data (days)'], ['auditRetentionDays', 'Keep audit logs (days)'], ['deletionGraceDays', 'Account deletion grace (days)']];
  const FLAGS = [['pickupEnabled', 'Allow store pickup'], ['onlinePaymentEnabled', 'Online payment (Razorpay)'],
    ['codEnabled', 'Cash on delivery'], ['whatsappOrderEnabled', 'WhatsApp ordering']];
  const POLICIES = ['TERMS', 'PRIVACY', 'RETURNS', 'SHIPPING', 'CANCELLATION', 'GRIEVANCE'];

  async function legal(box) {
    box.innerHTML = head('⚖️ Business & legal') + '<p><small>Blank fields are not shown to customers.</small></p><div id="bizForm">Loading…</div><div id="polBox"></div>';
    try {
      const b = await API.legal.business();
      $('bizForm').innerHTML = `<form id="bf" class="ops-grid">
        ${BIZ.map(([k, l]) => `<label>${l}<input class="form-control" name="${k}" value="${escapeHtml(b[k] || '')}"></label>`).join('')}
        ${NUMS.map(([k, l]) => `<label>${l}<input class="form-control" type="number" step="any" min="0" name="${k}" value="${b[k] ?? ''}"></label>`).join('')}
        ${FLAGS.map(([k, l]) => `<label class="ops-check"><input type="checkbox" name="${k}" ${b[k] ? 'checked' : ''}> ${l}</label>`).join('')}
        <button class="btn btn-primary">Save business details</button></form>`;
      $('bf').onsubmit = async (e) => {
        e.preventDefault();
        const f = e.target.elements, data = {};
        BIZ.forEach(([k]) => { data[k] = f[k].value.trim(); });
        NUMS.forEach(([k]) => { data[k] = f[k].value === '' ? null : Number(f[k].value); });
        FLAGS.forEach(([k]) => { data[k] = f[k].checked; });
        try { await API.admin.saveBusiness(data); sessionStorage.removeItem('bapi_business'); showToast('Saved'); }
        catch (x) { showToast(x.message, 'error'); }
      };
      policyEditor($('polBox'), 'TERMS');
    } catch (e) { err($('bizForm'), e); }
  }

  async function policyEditor(box, type) {
    box.innerHTML = `<h3>Policy versions</h3><select id="polType" class="form-control" style="width:auto">${POLICIES.map(t => `<option ${t === type ? 'selected' : ''}>${t}</option>`).join('')}</select><div id="polArea">Loading…</div>`;
    $('polType').onchange = () => policyEditor(box, $('polType').value);
    try {
      const hist = await API.admin.policyHistory(type);
      const cur = hist[0] || {};
      $('polArea').innerHTML = `<p><small>${cur.version ? 'Current: version ' + cur.version + ' (' + date(cur.publishedAt) + ' by ' + escapeHtml(cur.publishedBy || '') + ')' : 'Not published yet.'}
        Publishing creates a new version; old versions are kept.</small></p>
        <input id="polTitle" class="form-control" placeholder="Title" value="${escapeHtml(cur.title || '')}">
        <textarea id="polText" class="form-control" rows="14" placeholder="Plain text. Use ## for headings and - for bullet points.">${escapeHtml(cur.content || '')}</textarea>
        <input id="polSummary" class="form-control" placeholder="What changed?">
        ${['TERMS', 'PRIVACY'].includes(type) ? '<label class="ops-check"><input type="checkbox" id="polRe"> Ask customers to accept this version again</label>' : ''}
        <button class="btn btn-primary" id="polPub">Publish new version</button>
        ${hist.length ? `<ul>${hist.map(p => `<li>v${p.version} — ${date(p.publishedAt)} ${escapeHtml(p.changeSummary || '')} · <a href="../policy.html?type=${type}" target="_blank">view current</a></li>`).join('')}</ul>` : ''}`;
      $('polPub').onclick = async () => {
        if (!confirm(`Publish a new version of the ${type} policy? Customers will see it immediately.`)) return;
        try {
          await API.admin.publishPolicy(type, { title: $('polTitle').value, content: $('polText').value, changeSummary: $('polSummary').value,
            requiresReconsent: !!$('polRe')?.checked });
          showToast('Policy published');
          policyEditor(box, type);
        } catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('polArea'), e); }
  }

  // ---------- Staff ----------
  const ROLES = ['OWNER', 'MANAGER', 'SUPPORT'];
  async function staff(box) {
    box.innerHTML = head('🔑 Staff & roles') + '<p><small>Owner: everything. Manager: catalogue, orders, returns, complaints. Support: orders and complaints.</small></p><div id="stList">Loading…</div>';
    try {
      const list = await API.admin.staff();
      $('stList').innerHTML = `<div class="table-wrap"><table class="admin-table"><thead><tr><th>Username</th><th>Role</th><th>Status</th><th>Last login</th><th></th></tr></thead><tbody>
        ${list.map(u => `<tr data-id="${escapeHtml(u.id)}"><td>${escapeHtml(u.username)}<br><small>${escapeHtml(u.name || '')}</small></td>
          <td><select class="form-control" data-role>${ROLES.map(r => `<option ${r === u.role ? 'selected' : ''}>${r}</option>`).join('')}</select></td>
          <td>${u.active ? 'Active' : 'Disabled'}</td><td>${date(u.lastLoginAt)}</td>
          <td><button class="btn btn-sm btn-outline" data-toggle="${!u.active}">${u.active ? 'Disable' : 'Enable'}</button>
          <button class="btn btn-sm btn-outline" data-reset>Reset password</button></td></tr>`).join('')}
        </tbody></table></div>
        <h3>Add staff</h3><form id="stForm" class="ops-grid">
          <label>Username<input name="username" class="form-control" required></label><label>Name<input name="name" class="form-control"></label>
          <label>Role<select name="role" class="form-control">${ROLES.map(r => `<option ${r === 'SUPPORT' ? 'selected' : ''}>${r}</option>`).join('')}</select></label>
          <label>Password<input name="password" type="password" autocomplete="new-password" class="form-control" required minlength="8"></label>
          <button class="btn btn-primary">Create account</button></form>`;
      const run = async (fn) => { try { await fn(); showToast('Saved'); } catch (x) { showToast(x.message, 'error'); } staff(box); };
      $('stList').querySelector('table').onclick = (e) => {
        const b = e.target.closest('button'), row = e.target.closest('tr');
        if (!b) return;
        if (b.dataset.toggle) run(() => API.admin.updateStaff(row.dataset.id, { active: b.dataset.toggle === 'true' }));
        else { const pw = prompt('New password (8+ characters, letters and numbers):'); if (pw) run(() => API.admin.updateStaff(row.dataset.id, { password: pw })); }
      };
      $('stList').querySelector('table').onchange = (e) => {
        if (e.target.matches('[data-role]')) run(() => API.admin.updateStaff(e.target.closest('tr').dataset.id, { role: e.target.value }));
      };
      $('stForm').onsubmit = (e) => { e.preventDefault(); run(() => API.admin.createStaff(Object.fromEntries(new FormData(e.target)))); };
    } catch (e) { err($('stList'), e); }
  }

  // ---------- Security & audit ----------
  async function security(box, severity = '') {
    box.innerHTML = head('🛡️ Security & audit') + '<div id="secStats">Loading…</div><div id="secLog"></div>';
    try {
      const [s, log] = await Promise.all([API.admin.security(), AdminRole.isOwner() ? API.admin.audit(0, severity) : null]);
      $('secStats').innerHTML = `<div class="ops-stats">${[['Failed staff logins (24h)', s.failedStaffLogins24h], ['Failed customer logins (24h)', s.failedCustomerLogins24h],
        ['Lockouts (24h)', s.lockouts24h], ['Warnings (7d)', s.warnings7d], ['Alerts (7d)', s.alerts7d]]
        .map(([l, v]) => `<div class="ops-stat"><b>${v}</b><span>${l}</span></div>`).join('')}</div>`;
      if (!log) { $('secLog').innerHTML = '<p><small>The full audit log is visible to the Owner.</small></p>'; return; }
      $('secLog').innerHTML = `<h3>Report a security incident</h3><div class="ops-form">
          <input id="incSum" class="form-control" placeholder="What happened?"><input id="incAct" class="form-control" placeholder="Action taken">
          <button class="btn btn-outline" id="incBtn">Record incident</button></div>
        <h3>Audit log <select id="sevF" class="form-control" style="width:auto">${['', 'INFO', 'WARN', 'ALERT'].map(v => `<option value="${v}" ${v === severity ? 'selected' : ''}>${v || 'All'}</option>`).join('')}</select></h3>
        <div class="table-wrap"><table class="admin-table"><thead><tr><th>When</th><th>Level</th><th>Who</th><th>Action</th><th>Details</th><th>IP</th></tr></thead><tbody>
        ${log.content.map(a => `<tr><td>${date(a.at)}</td><td>${escapeHtml(a.severity)}</td><td>${escapeHtml(a.actor || '')}</td><td>${escapeHtml(a.action)}</td>
          <td>${escapeHtml([a.target, a.details].filter(Boolean).join(' · '))}</td><td>${escapeHtml(a.ip || '')}</td></tr>`).join('')}</tbody></table></div>`;
      $('sevF').onchange = () => security(box, $('sevF').value);
      $('incBtn').onclick = async () => {
        try { await API.admin.reportIncident($('incSum').value, $('incAct').value); showToast('Incident recorded'); security(box); }
        catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('secStats'), e); }
  }

  // ---------- Compliance ----------
  async function compliance(box) {
    box.innerHTML = head('✅ Compliance report', '<button class="btn btn-sm btn-outline" id="cmpDl">Download</button>') + '<div id="cmp">Loading…</div>';
    try {
      const r = await API.admin.compliance();
      const sla = r.complaintSla || {};
      $('cmp').innerHTML = `<h3>Set-up checklist</h3><ul class="ops-checklist">${Object.entries(r.checks).map(([k, ok]) => `<li>${ok ? '✅' : '❌'} ${escapeHtml(k)}</li>`).join('')}</ul>
        <h3>Last 30 days</h3><div class="ops-stats">${[['Orders', r.orders30d], ['Cancelled', r.cancelled30d], ['Revenue', formatPrice(r.revenue30d)], ['Refunded', formatPrice(r.refunded30d)],
          ['Returns pending', r.returnsPending], ['Complaints', r.complaints30d], ['Acknowledged in 48h', r.complaintsAckedIn48h], ['Open complaints', r.complaintsOpen],
          ['Overdue acknowledgement', sla.ackOverdue], ['Overdue resolution', sla.resolveOverdue], ['Deletion requests', r.deletionRequestsPending]]
          .map(([l, v]) => `<div class="ops-stat"><b>${v ?? 0}</b><span>${l}</span></div>`).join('')}</div>
        ${AdminRole.isOwner() ? '<h3>Data retention</h3><p><small>Runs automatically every night.</small></p><button class="btn btn-outline" id="retBtn">Run retention now</button>' : ''}`;
      $('cmpDl').onclick = () => {
        const url = URL.createObjectURL(new Blob([JSON.stringify(r, null, 2)], { type: 'application/json' }));
        Object.assign(document.createElement('a'), { href: url, download: 'compliance-report.json' }).click();
      };
      if ($('retBtn')) $('retBtn').onclick = async () => {
        if (!confirm('Run retention now? Due accounts are erased and old data anonymised.')) return;
        try { const x = await API.admin.runRetention(); showToast(`Erased ${x.accountsErased}, anonymised ${x.ordersAnonymised}`); compliance(box); }
        catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('cmp'), e); }
  }

  const SECTIONS = { orders, returns, complaints, customers, legal, staff, security, compliance };
  const baseShow = window.showSection;
  window.showSection = function (name) {
    baseShow(name);
    if (SECTIONS[name]) SECTIONS[name]($('ops-' + name));
  };
})();
