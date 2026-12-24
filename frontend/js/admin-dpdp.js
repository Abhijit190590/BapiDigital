/** Admin: data protection page (DPDP Act 2023 and DPDP Rules 2025). Owner only; the server enforces it. */
(function () {
  if (!window.AdminSections) return;
  const { icon, label, head, empty, loading, ask } = AdminUI;
  const { date, saveJson, err } = AdminOps;
  const $ = (id) => document.getElementById(id);
  const HOURS_72 = 72 * 3600000;
  const day = (d) => new Date(d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' });

  // Things only the owner can check; the keys match DpdpService.CONFIRMABLE
  const CONFIRM = {
    translations: ['Someone fluent has checked the Hindi and Odia notice', 'They were written by software. Correct them below if needed.', 'Act 5(3)'],
    backups: ['Backups of the live database are on', 'Look in MongoDB Atlas. The free plan has no automatic backups.', 'Rule 6(1)(d)'],
    encryption: ['The live database is encrypted and limited to known addresses', 'Look in MongoDB Atlas under Security.', 'Rule 6(1)(a), (b)'],
    staff: ['Everyone on the staff has their own login and knows how to handle customer data', 'Nobody shares a password or copies customer details to a personal phone.', 'Rule 6(1)(g)'],
  };
  const BUILT_IN = [
    ['Notice before consent, in English, Hindi and Odia', 'Act 5, Rule 3'], ['Separate consent for data use, offers and terms, with a dated record', 'Act 6'],
    ['Withdraw consent with one untick', 'Act 6(4)'], ['Accounts only for people aged 18 or older', 'Act 9, Rule 10'],
    ['See, download, correct and erase data, and see who received it', 'Act 11 and 12'], ['Name someone to act for you', 'Act 14, Rule 14'],
    ['Complaints answered within 30 days (the limit is 90)', 'Act 13, Rule 14(3)'], ['Closed accounts locked for one year, then erased', 'Act 8(7), Rule 8(3)'],
    ['Masked contact details, staff roles and a log of who opened what', 'Rule 6(1)(a) to (c)'], ['Logs kept for at least one year', 'Rule 6(1)(e)'],
    ['Gallery photos only after the people in them agreed', 'Act 4 and 6'], ['Visitor count without tracking anyone', 'Act 6(1)'],
  ];

  function checklist(d) {
    const agreed = d.processors.filter(p => p.agreement).length;
    const auto = [
      [Object.keys(d.contact).length > 0, 'A person who answers questions about data is published', 'Add their email or phone in Business & legal.', 'Rule 9', 'legal'],
      [!!d.boardUrl, 'The notice links to the Data Protection Board’s complaint page', 'Add the link in Business & legal once the Board opens its page.', 'Rule 3(c)', 'legal'],
      [agreed === d.processors.length, 'You have an agreement with every service that gets customer data', `${agreed} of ${d.processors.length} marked below.`, 'Act 8(2), Rule 6(1)(f)'],
      [d.customersWithNotice === d.customers, 'Every customer has answered the current notice', `${d.customersWithNotice} of ${d.customers}. The rest are asked when they next sign in.`, 'Act 5(2)'],
      [d.breachesOverdue === 0, 'No breach report is overdue', 'See Data breaches below.', 'Act 8(6), Rule 7'],
    ];
    const row = (ok, title, note, law, action) => `<li>${ok ? icon('check') : '<i></i>'}<div>${escapeHtml(title)}<span class="sr-only">${ok ? ' (done)' : ' (to do)'}</span><small>${ok && !action ? '' : escapeHtml(note) + ' '}${law}</small></div>${action || '<span></span>'}</li>`;
    const done = auto.filter(([ok]) => ok).length + Object.keys(CONFIRM).filter(k => d.confirmations[k]).length;
    return `<div class="card"><div class="card-head"><h2>For you to do</h2><span class="muted mono">${done} of ${auto.length + Object.keys(CONFIRM).length} done</span></div>
      <ul class="law">${auto.map(([ok, t, n, law, go]) => row(ok, t, n, law, !ok && go ? `<button class="btn btn-sm btn-outline" data-goto="${go}">Open</button>` : '')).join('')}
      ${Object.entries(CONFIRM).map(([k, [t, n, law]]) => { const c = d.confirmations[k]; return row(!!c, t, c ? `Confirmed by ${c.by}, ${day(c.at)}.` : n, law,
        `<button class="btn btn-sm btn-outline" data-confirm="${k}" data-done="${!c}">${c ? 'Undo' : 'Confirm'}</button>`); }).join('')}</ul></div>
      <details class="card"><summary><strong>What the store already does for you</strong></summary><ul class="law">${BUILT_IN.map(([t, law]) => row(true, t, '', law)).join('')}</ul>
      <p class="card-note">Data protection officer, yearly audit and impact assessment apply only if the government names your shop a “significant data fiduciary” (Act 10). Using a consent manager is the customer’s choice (Act 6(7)).</p></details>`;
  }

  // ---------- Breaches ----------
  const FIELDS = [
    ['nature', 'What happened?', 'area', true], ['extent', 'Whose data, what kind and how much?', 'area'], ['occurredAt', 'When did it happen?', 'time'], ['awareAt', 'When did you find out?', 'time', true],
    ['location', 'Where? (for example the database, or a lost phone)', 'text'], ['consequences', 'What may it mean for customers?', 'area'], ['measures', 'What have you done about it?', 'area'],
    ['safetySteps', 'What should customers do?', 'area'], ['cause', 'What led to it? (Board only)', 'area'], ['personFindings', 'Who caused it, if known? (Board only)', 'text'], ['prevention', 'How will you stop it happening again? (Board only)', 'area'],
  ];
  const localTime = (d) => d ? String(d).slice(0, 16) : '';

  function breachForm(b = {}) {
    return `<form class="card" id="brForm"><h2>${b.id ? 'Edit breach record' : 'Record a data breach'}</h2>
      <p class="card-note">Tell customers and the Board without delay. The Board also needs a detailed report within 72 hours. A cyber attack must be reported to CERT-In within 6 hours too.</p>
      <div class="field-grid">${FIELDS.map(([k, l, type, req]) => `<label class="field ${type === 'area' ? 'wide' : ''}">${l}${type === 'area' ? `<textarea class="form-control" rows="2" name="${k}" ${req ? 'required' : ''}>${escapeHtml(b[k] || '')}</textarea>`
        : `<input class="form-control" name="${k}" type="${type === 'time' ? 'datetime-local' : 'text'}" value="${escapeHtml(type === 'time' ? localTime(b[k]) : b[k] || '')}" ${req ? 'required' : ''}>`}</label>`).join('')}
        <label class="check wide"><input type="checkbox" name="allCustomers" ${b.allCustomers === false ? '' : 'checked'}><span>All customers may be affected</span></label>
        <label class="field wide" id="brWho">Emails of affected customers<textarea class="form-control" rows="3" name="affectedEmails">${escapeHtml((b.affectedEmails || []).join('\n'))}</textarea><small>One on each line.</small></label></div>
      <div class="btn-row"><button class="btn btn-primary">Save record</button><button class="btn btn-outline" type="button" data-br-cancel>Cancel</button></div></form>`;
  }

  function breachCard(b) {
    const due = new Date(b.awareAt).getTime() + HOURS_72, left = Math.floor((due - Date.now()) / 3600000);
    const state = b.boardReportAt ? '<span class="pill good">Reported</span>' : left < 0 ? '<span class="pill bad">Report overdue</span>' : `<span class="pill warn">${left} hours left to report</span>`;
    const step = (at, s, todo, done) => at ? `<li><strong>${done}</strong><small>${date(at)}</small></li>` : `<li><button class="btn btn-sm btn-outline" data-step="${s}">${todo}</button></li>`;
    return `<article class="card" data-breach="${escapeHtml(b.id)}"><div class="card-head"><h3>${escapeHtml(b.nature)}</h3>${state}</div>
      <p class="muted">Found ${date(b.awareAt)}. Detailed report due ${date(due)}.</p>
      <ol class="timeline">${step(b.customersToldAt, 'customers', 'Show the notice to customers', 'Customers told in their accounts')}${step(b.boardToldAt, 'board-told', 'I have told the Board', 'Board told')}
        ${step(b.boardReportAt, 'board-report', 'I have sent the detailed report', 'Detailed report sent')}</ol>
      <div class="breach-steps"><button class="btn btn-sm btn-outline" data-act="report">${icon('download')}Report for the Board</button>
        <button class="btn btn-sm btn-outline" data-act="emails">Download customers’ emails</button><button class="btn btn-sm btn-outline" data-act="edit">Edit</button></div></article>`;
  }

  function boardReport(b, d) {
    const c = d.contact, v = (x) => x || 'Not known yet';
    return ['PERSONAL DATA BREACH: REPORT TO THE DATA PROTECTION BOARD OF INDIA', '(DPDP Act 2023, section 8(6); DPDP Rules 2025, rule 7)', '',
      `Store: Bapi Digital`, `Contact: ${[c.name, c.email, c.phone].filter(Boolean).join(', ') || 'Add a contact in Business & legal'}`, `Prepared: ${date(new Date())}`, '',
      `1. Nature of the breach: ${v(b.nature)}`, `2. Extent: ${v(b.extent)}`, `3. Time it happened: ${b.occurredAt ? date(b.occurredAt) : 'Not known yet'}`, `4. Time we became aware: ${date(b.awareAt)}`,
      `5. Location: ${v(b.location)}`, `6. Likely impact: ${v(b.consequences)}`, `7. Events and reasons leading to it: ${v(b.cause)}`, `8. Measures taken or planned to reduce risk: ${v(b.measures)}`,
      `9. Findings about the person who caused it: ${v(b.personFindings)}`, `10. Steps to prevent it happening again: ${v(b.prevention)}`,
      `11. Notices to customers: ${b.customersToldAt ? `Shown in the accounts of ${b.allCustomers ? 'all customers' : b.affectedEmails.length + ' customers'} from ${date(b.customersToldAt)}` : 'Not sent yet'}`].join('\r\n');
  }
  function saveText(text, name) {
    const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }));
    Object.assign(document.createElement('a'), { href: url, download: name }).click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  // ---------- Services ----------
  const procRow = (p = {}) => `<div class="proc" data-when="${escapeHtml(p.when || 'ALWAYS')}"><div class="field-grid">
    <label class="field">Name<input class="form-control" data-k="name" value="${escapeHtml(p.name || '')}" required></label>
    <label class="field">Country where it keeps data<input class="form-control" data-k="location" value="${escapeHtml(p.location || '')}"></label>
    <label class="field">What it does<input class="form-control" data-k="purpose" value="${escapeHtml(p.purpose || '')}" required></label>
    <label class="field">Data it gets<input class="form-control" data-k="data" value="${escapeHtml(p.data || '')}"></label></div>
    <div class="btn-row"><label class="check"><input type="checkbox" data-k="agreement" ${p.agreement ? 'checked' : ''}><span>We have an agreement that covers data security</span></label>
      <button class="btn btn-sm btn-outline danger" type="button" data-remove>Remove</button></div></div>`;

  const REASON = { REQUESTED: 'Customer asked', CONSENT_WITHDRAWN: 'Consent withdrawn', INACTIVE: 'Unused', CLOSED_BY_STORE: 'Closed by the store' };

  async function dpdp(box) {
    box.innerHTML = head('Control', 'Data protection', 'What the Digital Personal Data Protection Act, 2023 and its 2025 Rules ask of the store. Most duties become binding in May 2027.') + `<div id="dp">${loading}</div>`;
    let d;
    try { d = await API.admin.dpdp(); } catch (e) { return err($('dp'), e); }
    const langs = Object.entries(PrivacyNotice.LANGS);
    $('dp').innerHTML = `${checklist(d)}
      <div class="block-head"><h2>Data breaches</h2><button class="btn btn-outline" id="brNew">${icon('plus')}Record a breach</button></div>
      <div id="brBox"></div>${d.breaches.map(breachCard).join('') || `<div class="card">${empty('security', 'No breaches recorded', 'A breach is any loss, leak or wrongful use of customer data.')}</div>`}
      <div class="block-head"><h2>Who gets customer data</h2></div>
      <form class="card" id="prForm"><p class="card-note">Customers see this list in the privacy notice. Keep it complete.</p><div id="prList">${d.processors.map(procRow).join('')}</div>
        <div class="btn-row"><button class="btn btn-primary">Save list</button><button class="btn btn-outline" type="button" id="prAdd">${icon('plus')}Add a service</button></div></form>
      <div class="block-head"><h2>Notice in other languages</h2></div>
      <form class="card" id="trForm"><label class="field">Language<select class="form-control" id="trLang">${langs.map(([k, l]) => `<option value="${k}" ${k === 'or' ? 'selected' : ''}>${l}${d.translations[k] ? ' (your text)' : PrivacyNotice.builtIn.includes(k) ? ' (built in)' : ''}</option>`).join('')}</select></label>
        <label class="field">Your text<textarea class="form-control" rows="8" id="trText"></textarea><small>Customers may ask for the notice in any of the 22 official languages. Your text replaces the built-in one. Start a heading with ##. Leave empty to go back.</small></label>
        <div class="btn-row"><button class="btn btn-primary">Save text</button><a class="btn btn-outline" href="../privacy-notice.html" target="_blank" rel="noopener">See the notice</a></div></form>
      <div class="block-head"><h2>Unused accounts</h2></div>
      <div class="card">${d.inactive.length ? `<p class="card-note">Email each customer, then mark it. The account closes after 48 hours unless they sign in.</p><div class="table-wrap"><table class="admin-table"><thead><tr><th>Customer</th><th>Last seen</th><th></th></tr></thead><tbody>
        ${d.inactive.map(c => `<tr><td><strong>${escapeHtml(c.name)}</strong><small>${escapeHtml(c.email)}</small></td><td>${day(c.lastSeen)}</td><td><div class="actions">${c.noticeAt ? `<span class="pill">Told ${day(c.noticeAt)}</span>`
          : `<a class="btn btn-sm btn-outline" href="mailto:${escapeHtml(c.email)}?subject=${encodeURIComponent('Your Bapi Digital account will be closed')}&body=${encodeURIComponent(`Hello ${c.name},\n\nYou have not used your Bapi Digital account for a long time. We will close it after 48 hours and later erase your data. To keep it, sign in at ${location.origin}/account.html\n\nBapi Digital`)}">Write email</a>
          <button class="btn btn-sm btn-outline" data-told="${escapeHtml(c.id)}">Mark as told</button>`}</div></td></tr>`).join('')}</tbody></table></div>` : empty('customers', 'No unused accounts')}</div>
      <div class="block-head"><h2>Closed accounts</h2></div>
      <div class="card">${d.closed.length ? `<p class="card-note">Kept locked for one year because the law requires it. Open one only for a lawful request. Your reason is logged.</p><div class="table-wrap"><table class="admin-table"><thead><tr><th>Closed</th><th>Why</th><th>Erased after</th><th></th></tr></thead><tbody>
        ${d.closed.map(c => `<tr><td>${day(c.closedAt)}</td><td>${escapeHtml(REASON[c.reason] || label(c.reason))}</td><td>${day(c.eraseAfter)}</td><td><div class="actions"><button class="btn btn-sm btn-outline" data-open="${escapeHtml(c.id)}">Open record</button></div></td></tr>`).join('')}</tbody></table></div>` : empty('customers', 'No closed accounts')}</div>`;

    const run = async (fn, done) => { try { await fn(); showToast(done); dpdp(box); } catch (x) { showToast(x.message, 'error'); } };
    const showText = () => { $('trText').value = d.translations[$('trLang').value] || ''; };
    $('trLang').onchange = showText; showText();
    $('trForm').onsubmit = (e) => { e.preventDefault(); run(() => API.admin.saveNotice($('trLang').value, $('trText').value), 'Notice saved'); };
    $('prAdd').onclick = () => { $('prList').insertAdjacentHTML('beforeend', procRow()); $('prList').lastElementChild.querySelector('input').focus(); };
    $('prForm').onsubmit = (e) => {
      e.preventDefault();
      const list = [...$('prList').children].map(r => ({ when: r.dataset.when, ...Object.fromEntries([...r.querySelectorAll('[data-k]')].map(i => [i.dataset.k, i.type === 'checkbox' ? i.checked : i.value.trim()])) }));
      run(() => API.admin.saveProcessors(list), 'List saved');
    };

    const editBreach = (b) => {
      $('brBox').innerHTML = breachForm(b);
      const f = $('brForm'), who = () => { $('brWho').hidden = f.elements.allCustomers.checked; };
      f.elements.allCustomers.onchange = who; who();
      f.querySelector('[data-br-cancel]').onclick = () => { $('brBox').innerHTML = ''; };
      f.onsubmit = (e) => {
        e.preventDefault();
        const data = { id: b?.id, allCustomers: f.elements.allCustomers.checked, affectedEmails: f.elements.affectedEmails.value.split(/[\n,;]+/).map(s => s.trim()).filter(Boolean) };
        FIELDS.forEach(([k, , type]) => { const v = f.elements[k].value.trim(); data[k] = type === 'time' ? v || null : v; });
        run(() => API.admin.saveBreach(data), 'Breach record saved');
      };
      f.scrollIntoView({ block: 'start' });
      f.elements.nature.focus({ preventScroll: true });
    };
    $('brNew').onclick = () => editBreach();

    $('dp').onclick = async (e) => {
      const t = e.target.closest('button');
      if (!t) return;
      if (t.dataset.goto) return showSection(t.dataset.goto);
      if (t.dataset.remove !== undefined) return t.closest('.proc').remove();
      if (t.dataset.confirm) return run(() => API.admin.dpdpConfirm(t.dataset.confirm, t.dataset.done === 'true'), 'Saved');
      if (t.dataset.told) return run(() => API.admin.inactiveNoticeSent(t.dataset.told), 'Marked as told');
      if (t.dataset.open) {
        const reason = await ask({ title: 'Open a closed account?', text: 'Its data is downloaded to this computer. Your reason goes into the audit log.', confirm: 'Open record', danger: true, field: { label: 'Reason, for example a court order number', required: true, minlength: 10 } });
        if (!reason) return;
        try { saveJson(await API.admin.openClosed(t.dataset.open, reason), 'closed-account.json'); } catch (x) { showToast(x.message, 'error'); }
        return;
      }
      const b = d.breaches.find(x => x.id === t.closest('[data-breach]')?.dataset.breach);
      if (!b) return;
      if (t.dataset.act === 'edit') editBreach(b);
      if (t.dataset.act === 'report') saveText(boardReport(b, d), 'breach-report.txt');
      if (t.dataset.act === 'emails') {
        try { saveText((await API.admin.breachContacts(b.id)).join('\r\n'), 'breach-contacts.txt'); } catch (x) { showToast(x.message, 'error'); }
      }
      if (t.dataset.step) {
        const s = t.dataset.step, who = b.allCustomers ? 'every customer' : `${b.affectedEmails.length} customer(s)`;
        const text = s === 'customers' ? `A warning appears in the account of ${who} straight away. Email them too, because they may not sign in soon.` : 'This records the time now. It does not send anything to the Board.';
        if (await ask({ title: s === 'customers' ? 'Show the notice to customers?' : 'Record this step?', text, confirm: s === 'customers' ? 'Show notice' : 'Record it' })) run(() => API.admin.breachStep(b.id, s), 'Saved');
      }
    };
  }

  window.AdminSections.dpdp = dpdp;
})();
