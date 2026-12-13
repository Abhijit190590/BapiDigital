/** Customer account: sign in / register, orders, returns, profile, privacy rights, security. */
(function () {
  const $ = (id) => document.getElementById(id);
  const V = window.OrderView;
  let me = null;
  const next = new URLSearchParams(location.search).get('next');

  function afterLogin() {
    if (next && /^[\w.-]+\.html(\?[\w=&%.-]*)?$/.test(next)) { location.href = next; return; }
    showAccount();
  }

  function bindAuth() {
    $('loginForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      try { await API.account.login($('lEmail').value, $('lPass').value); afterLogin(); }
      catch (err) { showToast(err.message, 'error'); }
    });
    $('regForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      if (!$('rTerms').checked) { showToast('Please accept the Terms and Privacy Policy.', 'error'); return; }
      try {
        await API.account.register({ name: $('rName').value, email: $('rEmail').value, phone: $('rPhone').value,
          password: $('rPass').value, acceptTerms: true, marketingOptIn: $('rMarketing').checked });
        showToast('Welcome to Bapi Digital!');
        afterLogin();
      } catch (err) { showToast(err.message, 'error'); }
    });
  }

  async function showAccount() {
    $('authBox').hidden = true;
    try { me = await API.account.me(); }
    catch (e) { $('authBox').hidden = false; return; }
    $('accBox').hidden = false;
    $('accTitle').textContent = `Hello, ${me.name.split(' ')[0]}`;
    document.getElementById('accountBtn')?.classList.add('signed-in');
    policyBanner();
    openTab((location.hash || '#orders').slice(1));
  }

  async function policyBanner() {
    const pending = await API.account.pendingPolicies().catch(() => []);
    $('policyBanner').innerHTML = pending.map(p => `<div class="notice">We updated our <a href="policy.html?type=${p.type}" target="_blank">${escapeHtml(p.title)}</a>.
      <button class="btn btn-sm btn-primary" data-accept="${p.type}" data-version="${p.version}">I accept</button></div>`).join('');
  }

  const tabs = {
    async orders() {
      const list = await API.account.orders();
      if (!list.length) return '<div class="empty-state"><h3>No orders yet</h3><a class="btn btn-primary" href="products.html">Start shopping</a></div>';
      return `<table class="data-table"><thead><tr><th>Order</th><th>Date</th><th>Items</th><th>Total</th><th>Status</th></tr></thead><tbody>
        ${list.map(o => `<tr><td><a href="order.html?n=${encodeURIComponent(o.orderNumber)}">${escapeHtml(o.orderNumber)}</a></td>
          <td>${V.date(o.createdAt)}</td><td>${o.items.reduce((n, i) => n + i.quantity, 0)}</td><td>${formatPrice(o.total)}</td>
          <td>${V.pill(o.status)}</td></tr>`).join('')}</tbody></table>`;
    },
    async support() {
      const [rets, comps] = await Promise.all([API.account.returns(), API.account.complaints()]);
      const r = rets.map(x => `<tr><td>${escapeHtml(x.number)}</td><td><a href="order.html?n=${encodeURIComponent(x.orderNumber)}">${escapeHtml(x.orderNumber)}</a></td>
        <td>${x.type === 'RETURN' ? 'Refund' : 'Replacement'}</td><td>${formatPrice(x.refundAmount)}</td><td>${V.pill(x.status, V.RET)}</td></tr>`).join('');
      const c = comps.map(x => `<tr><td>${escapeHtml(x.ticket)}</td><td>${escapeHtml(x.subject)}</td><td>${V.date(x.createdAt)}</td>
        <td><span class="status-pill s-${escapeHtml(x.status)}">${escapeHtml(x.status)}</span></td>
        <td>${x.replies.length ? escapeHtml(x.replies[x.replies.length - 1].message) : '—'}</td></tr>`).join('');
      return `<h2>Returns &amp; replacements</h2>${r ? `<table class="data-table"><thead><tr><th>Request</th><th>Order</th><th>Type</th><th>Amount</th><th>Status</th></tr></thead><tbody>${r}</tbody></table>`
          : '<p class="muted">No return requests. Open a delivered order to request a return.</p>'}
        <h2>Complaints</h2>${c ? `<table class="data-table"><thead><tr><th>Ticket</th><th>Subject</th><th>Filed</th><th>Status</th><th>Latest reply</th></tr></thead><tbody>${c}</tbody></table>`
          : '<p class="muted">No complaints.</p>'}
        <a class="btn btn-outline" href="grievance.html">File a complaint</a>`;
    },
    async profile() {
      const a = (me.addresses || [])[0] || {};
      const f = (id, label, v, extra = '') => `<div class="form-field"><label for="${id}">${label}</label><input id="${id}" value="${escapeHtml(v || '')}" ${extra}></div>`;
      return `<form id="profileForm" class="form-grid two-col">
        ${f('pName', 'Full name', me.name, 'maxlength="80" autocomplete="name"')}
        ${f('pEmail', 'Email (contact support to change)', me.email, 'disabled')}
        ${f('pPhone', 'Mobile', me.phone, 'type="tel" maxlength="15"')}
        <h3 class="full">Default delivery address</h3>
        ${f('pLine1', 'House / street', a.line1)}${f('pLine2', 'Area / landmark', a.line2)}
        ${f('pCity', 'City', a.city)}${f('pState', 'State', a.state)}${f('pPin', 'PIN code', a.pincode, 'inputmode="numeric" maxlength="6"')}
        <div class="full"><button class="btn btn-primary" type="submit">Save changes</button></div></form>`;
    },
    async privacy() {
      const last = (t) => [...me.consents].reverse().find(c => c.type === t);
      const terms = last('TERMS'), priv = last('PRIVACY');
      return `<h2>Your consents</h2>
        <label class="consent"><input type="checkbox" id="cMarketing" ${me.marketingOptIn ? 'checked' : ''}><span>Offers and news by email/SMS/WhatsApp</span></label>
        <p class="muted">Terms accepted ${terms ? V.date(terms.at) + (terms.policyVersion ? ' (version ' + terms.policyVersion + ')' : '') : '—'} ·
          Privacy Policy accepted ${priv ? V.date(priv.at) + (priv.policyVersion ? ' (version ' + priv.policyVersion + ')' : '') : '—'}</p>
        <h2>Your data</h2>
        <p>Download a copy of everything we hold about you: account, addresses, consents, orders, returns and complaints.</p>
        <button class="btn btn-outline" data-do="export">Download my data</button>
        <p>To correct your details use <a href="#profile" data-tab-link="profile">Profile</a>. For anything else, <a href="grievance.html">contact our grievance officer</a>.</p>
        <h2>Delete my account</h2>
        ${me.deletionRequestedAt
          ? `<div class="notice">Deletion requested on ${V.date(me.deletionRequestedAt)}. Your account will be erased after the grace period.
             Orders are kept without your personal details where the law requires.</div>
             <button class="btn btn-outline" data-do="undelete">Keep my account</button>`
          : `<p>We will erase your account after a short grace period. Order records needed for tax law are kept without your name or contact details.</p>
             <button class="btn btn-danger" data-do="delete">Request account deletion</button>`}`;
    },
    async security() {
      return `<form id="pwForm" class="form-grid" style="max-width:420px">
        <div class="form-field"><label for="sOld">Current password</label><input id="sOld" type="password" autocomplete="current-password"></div>
        <div class="form-field"><label for="sNew">New password</label><input id="sNew" type="password" autocomplete="new-password" minlength="8"></div>
        <button class="btn btn-primary" type="submit">Change password</button></form>
        <h2>Sessions</h2><p>Changing your password signs you out on other devices.</p>
        <button class="btn btn-outline" data-do="logoutAll">Sign out everywhere</button>
        <button class="btn btn-ghost" data-do="logout">Sign out</button>`;
    },
  };

  async function openTab(name) {
    if (!tabs[name]) name = 'orders';
    document.querySelectorAll('.tabs [data-tab]').forEach(b => b.classList.toggle('active', b.dataset.tab === name));
    history.replaceState(null, '', '#' + name);
    $('tabBody').innerHTML = '<div class="spinner"></div>';
    try { $('tabBody').innerHTML = await tabs[name](); }
    catch (e) { $('tabBody').innerHTML = `<p class="notice error">${escapeHtml(e.message)}</p>`; }
  }

  function download(name, data) {
    const url = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }));
    const a = Object.assign(document.createElement('a'), { href: url, download: name });
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  async function act(what) {
    try {
      if (what === 'export') download('bapi-digital-my-data.json', await API.account.exportData());
      if (what === 'delete') {
        if (!confirm('Request deletion of your account? You can cancel during the grace period.')) return;
        me = await API.account.requestDeletion(false); openTab('privacy');
      }
      if (what === 'undelete') { me = await API.account.requestDeletion(true); openTab('privacy'); }
      if (what === 'logoutAll') { await API.account.logoutAll(); location.reload(); }
      if (what === 'logout') { API.account.logout(); location.href = 'index.html'; }
    } catch (e) { showToast(e.message, 'error'); }
  }

  function bindAccount() {
    document.querySelector('.tabs').addEventListener('click', (e) => { const t = e.target.closest('[data-tab]'); if (t) openTab(t.dataset.tab); });
    $('policyBanner').addEventListener('click', async (e) => {
      const b = e.target.closest('[data-accept]');
      if (!b) return;
      try { me = await API.account.acceptPolicy(b.dataset.accept, Number(b.dataset.version)); policyBanner(); }
      catch (err) { showToast(err.message, 'error'); }
    });
    $('tabBody').addEventListener('click', (e) => {
      const d = e.target.closest('[data-do]'); if (d) act(d.dataset.do);
      const l = e.target.closest('[data-tab-link]'); if (l) { e.preventDefault(); openTab(l.dataset.tabLink); }
    });
    $('tabBody').addEventListener('change', async (e) => {
      if (e.target.id !== 'cMarketing') return;
      try { me = await API.account.setConsent('MARKETING', e.target.checked); showToast(e.target.checked ? 'Subscribed' : 'Unsubscribed'); }
      catch (err) { showToast(err.message, 'error'); e.target.checked = !e.target.checked; }
    });
    $('tabBody').addEventListener('submit', async (e) => {
      e.preventDefault();
      try {
        if (e.target.id === 'profileForm') {
          const v = (id) => $(id).value.trim();
          const addr = { label: 'Home', name: v('pName'), phone: v('pPhone'), line1: v('pLine1'), line2: v('pLine2'),
            city: v('pCity'), state: v('pState'), pincode: v('pPin') };
          const hasAddr = addr.line1 || addr.city || addr.pincode;
          me = await API.account.update({ name: v('pName'), phone: v('pPhone'),
            addresses: hasAddr ? [addr, ...(me.addresses || []).slice(1)] : (me.addresses || []) });
          showToast('Profile saved');
        }
        if (e.target.id === 'pwForm') {
          await API.account.changePassword($('sOld').value, $('sNew').value);
          e.target.reset();
          showToast('Password changed. Other devices have been signed out.');
        }
      } catch (err) { showToast(err.message, 'error'); }
    });
  }

  document.addEventListener('DOMContentLoaded', () => {
    bindAuth();
    bindAccount();
    if (API.account.isLoggedIn()) showAccount(); else $('authBox').hidden = false;
  });
})();
