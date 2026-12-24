/** Customer account: sign in / register, orders, returns, profile, privacy rights, security. */
(function () {
  const $ = (id) => document.getElementById(id);
  const V = window.OrderView;
  let me = null;
  const next = new URLSearchParams(location.search).get('next');

  const WITHDRAW = 'Withdraw your consent? We stop offers and new orders now, and close your account after the waiting period. Orders you have already placed are still completed. You can agree again before then.';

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
      const missing = [['rAdult', 'Accounts are for people aged 18 or older. Please confirm your age.'], ['rData', 'Please agree to the use of your data, or order at our store instead.'],
        ['rTerms', 'Please accept the Terms & Conditions.']].find(([id]) => !$(id).checked);
      if (missing) { showToast(missing[1], 'error'); $(missing[0]).focus(); return; }
      try {
        await API.account.register({ name: $('rName').value, email: $('rEmail').value, phone: $('rPhone').value,
          password: $('rPass').value, acceptTerms: true, dataConsent: true, adult: true, language: PrivacyNotice.lang, marketingOptIn: $('rMarketing').checked });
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
    breachNotices();
    openTab((location.hash || '#orders').slice(1));
  }

  async function policyBanner() {
    const pending = await API.account.pendingPolicies().catch(() => []);
    $('policyBanner').innerHTML = pending.map(p => p.type === 'DATA' ? `<div class="notice">Please read how we use your data, then tell us if you agree. You can change your mind any time.
      <div id="bannerNotice"></div><button class="btn btn-sm btn-primary" data-accept="DATA" data-version="${p.version}">I agree</button>
      <button class="btn btn-sm btn-outline" data-refuse>I do not agree</button></div>` : `<div class="notice">We updated our <a href="policy.html?type=${p.type}" target="_blank">${escapeHtml(p.title)}</a>.
      <button class="btn btn-sm btn-primary" data-accept="${p.type}" data-version="${p.version}">I accept</button></div>`).join('');
    if ($('bannerNotice')) PrivacyNotice.render($('bannerNotice'));
  }

  /** DPDP Rules, rule 7(1): tell each affected customer about a data breach in their account. */
  async function breachNotices() {
    const list = await API.account.breachNotices().catch(() => []);
    $('breachBox').innerHTML = list.map(b => `<section class="notice error" role="alert"><h2>Important: your data was involved in a security problem</h2>
      ${[['What happened', b.nature], ['When', V.date(b.occurredAt)], ['Whose data', b.extent], ['What it may mean for you', b.consequences], ['What we have done', b.measures],
        ['What you can do', b.safetySteps]].map(([h, t]) => `<p><strong>${h}:</strong> ${escapeHtml(t)}</p>`).join('')}
      <p><strong>Questions:</strong> ${PrivacyNotice.contactHtml(b.contact)}</p></section>`).join('');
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
        ${f('pEmail', 'Email', me.email, 'disabled')}
        ${f('pPhone', 'Mobile', me.phone, 'type="tel" maxlength="15"')}
        <h3 class="full">Default delivery address</h3>
        ${f('pLine1', 'House / street', a.line1)}${f('pLine2', 'Area / landmark', a.line2)}
        ${f('pCity', 'City', a.city)}${f('pState', 'State', a.state)}${f('pPin', 'PIN code', a.pincode, 'inputmode="numeric" maxlength="6"')}
        <div class="full"><button class="btn btn-primary" type="submit">Save changes</button></div></form>
        <h2>Change email</h2><form id="emailForm" class="form-grid two-col">
          <div class="form-field"><label for="eNew">New email</label><input id="eNew" type="email" autocomplete="email" maxlength="120" required></div>
          <div class="form-field"><label for="ePass">Your password</label><input id="ePass" type="password" autocomplete="current-password" required></div>
          <div class="full"><button class="btn btn-outline" type="submit">Change email</button></div></form>`;
    },
    async privacy() {
      const last = (t) => [...me.consents].reverse().find(c => c.type === t);
      const terms = last('TERMS'), data = last('DATA'), n = me.nominee || {};
      const s = await API.account.privacySummary();
      const agreed = !!data?.granted;
      return `<h2>Your consents</h2>
        <label class="consent"><input type="checkbox" id="cData" ${agreed ? 'checked' : ''}><span>Use of my data for my account and orders, as the <a href="privacy-notice.html" target="_blank">privacy notice</a> describes</span></label>
        <label class="consent"><input type="checkbox" id="cMarketing" ${me.marketingOptIn ? 'checked' : ''}><span>Offers and news by email, SMS or WhatsApp</span></label>
        <p class="muted">${[data && `${agreed ? 'Data use agreed' : 'Consent withdrawn'} ${V.date(data.at)}`, terms && `Terms accepted ${V.date(terms.at)}${terms.policyVersion ? ' (version ' + terms.policyVersion + ')' : ''}`].filter(Boolean).join('<br>')}</p>
        <h2>How your data is used</h2>
        <table class="data-table"><thead><tr><th>Data</th><th>Why</th></tr></thead><tbody>${s.activities.map(a => `<tr><td>${escapeHtml(a.what)}</td><td>${escapeHtml(a.why)}</td></tr>`).join('')}</tbody></table>
        <h3>Who it is shared with</h3>
        <table class="data-table"><thead><tr><th>Who</th><th>Why</th><th>Data</th></tr></thead><tbody>${s.sharedWith.map(p => `<tr><td><strong>${escapeHtml(p.name)}</strong></td><td>${escapeHtml(p.purpose)}</td><td>${escapeHtml(p.data)}</td></tr>`).join('')}</tbody></table>
        <h2>Your data</h2>
        <p>Download a copy of everything we hold about you: account, addresses, consents, orders, returns and complaints.</p>
        <button class="btn btn-outline" data-do="export">Download my data</button>
        <p>To correct your details use <a href="#profile" data-tab-link="profile">Profile</a>.</p>
        <p>Questions or complaints about your data: ${s.contact.email || s.contact.phone ? PrivacyNotice.contactHtml(s.contact) + ', or ' : ''}<a href="grievance.html?about=PRIVACY">write to us</a>. We reply within 30 days.</p>
        <h2>Someone to act for you</h2>
        <p>This person can use your data rights if you die or cannot act yourself. Please tell them you have named them.</p>
        <form id="nomForm" class="form-grid two-col">
          <div class="form-field"><label for="nName">Their name</label><input id="nName" maxlength="80" value="${escapeHtml(n.name || '')}" required></div>
          <div class="form-field"><label for="nRel">Relation to you</label><input id="nRel" maxlength="60" value="${escapeHtml(n.relation || '')}"></div>
          <div class="form-field"><label for="nContact">Their email or phone</label><input id="nContact" maxlength="120" value="${escapeHtml(n.contact || '')}" required></div>
          <div class="full"><button class="btn btn-outline" type="submit">Save</button>
            ${n.name ? '<button class="btn btn-ghost" type="button" data-do="unnominate">Remove</button>' : ''}</div></form>
        <h2>Delete my account</h2>
        ${me.deletionRequestedAt
          ? `<div class="notice">You asked for this on ${V.date(me.deletionRequestedAt)}. Your account closes after the waiting period and once any open order is finished.
             You cannot place new orders until then.</div>
             <button class="btn btn-outline" data-do="undelete">Keep my account</button>`
          : `<p>We close your account after a short waiting period. The law makes us keep your details, locked away, for one year after your last activity. Then we erase them. Invoices stay for tax law.</p>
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
      if (what === 'unnominate') { me = await API.account.saveNominee({}); showToast('Removed'); openTab('privacy'); }
      if (what === 'undelete') { me = await API.account.requestDeletion(true); openTab('privacy'); }
      if (what === 'logoutAll') { await API.account.logoutAll(); location.reload(); }
      if (what === 'logout') { API.account.logout(); location.href = 'index.html'; }
    } catch (e) { showToast(e.message, 'error'); }
  }

  function bindAccount() {
    document.querySelector('.tabs').addEventListener('click', (e) => { const t = e.target.closest('[data-tab]'); if (t) openTab(t.dataset.tab); });
    $('policyBanner').addEventListener('click', async (e) => {
      const b = e.target.closest('[data-accept]'), no = e.target.closest('[data-refuse]');
      if (!b && !no) return;
      if (no && !confirm(WITHDRAW)) return;
      try {
        me = no || b.dataset.accept === 'DATA' ? await API.account.setConsent('DATA', !no, PrivacyNotice.lang) : await API.account.acceptPolicy(b.dataset.accept, Number(b.dataset.version));
        policyBanner();
        openTab(no ? 'privacy' : location.hash.slice(1));
      }
      catch (err) { showToast(err.message, 'error'); }
    });
    $('tabBody').addEventListener('click', (e) => {
      const d = e.target.closest('[data-do]'); if (d) act(d.dataset.do);
      const l = e.target.closest('[data-tab-link]'); if (l) { e.preventDefault(); openTab(l.dataset.tabLink); }
    });
    $('tabBody').addEventListener('change', async (e) => {
      if (e.target.id === 'cData') {
        const on = e.target.checked;
        if (!on && !confirm(WITHDRAW)) { e.target.checked = true; return; }
        try { me = await API.account.setConsent('DATA', on, PrivacyNotice.lang); showToast(on ? 'Thank you. Your account stays open.' : 'Consent withdrawn'); policyBanner(); openTab('privacy'); }
        catch (err) { showToast(err.message, 'error'); e.target.checked = !on; }
        return;
      }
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
        if (e.target.id === 'emailForm') {
          me = await API.account.changeEmail($('ePass').value, $('eNew').value);
          showToast('Email changed. Use it the next time you sign in.');
          openTab('profile');
        }
        if (e.target.id === 'nomForm') {
          if (!$('nName').value.trim()) throw new Error('Enter the person\'s name');
          me = await API.account.saveNominee({ name: $('nName').value.trim(), relation: $('nRel').value.trim(), contact: $('nContact').value.trim() });
          showToast('Saved');
          openTab('privacy');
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
    // The questions follow the language chosen for the notice
    PrivacyNotice.render($('regNotice'), (t, lang) => [['rAdult', 'adult'], ['rData', 'data'], ['rMarketing', 'marketing']].forEach(([id, k]) => {
      const span = $(id).nextElementSibling; span.textContent = t[k]; span.lang = lang; }));
    if (API.account.isLoggedIn()) showAccount(); else $('authBox').hidden = false;
  });
})();
