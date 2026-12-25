/** Grievance officer details, complaint filing and tracking. */
(function () {
  const $ = (id) => document.getElementById(id);
  const fmt = (d) => d ? new Date(d).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : '—';
  const STATUS = { OPEN: 'Received', ACKNOWLEDGED: 'Acknowledged', IN_PROGRESS: 'In progress', RESOLVED: 'Resolved', CLOSED: 'Closed' };

  async function showOfficer() {
    const b = await Shop.getBusiness();
    const rows = [];
    if (b.grievanceOfficerName) rows.push(`<strong>${escapeHtml(b.grievanceOfficerName)}</strong>${b.grievanceOfficerDesignation ? ', ' + escapeHtml(b.grievanceOfficerDesignation) : ''}`);
    if (b.grievanceOfficerEmail) rows.push(`Email: <a href="mailto:${escapeHtml(b.grievanceOfficerEmail)}">${escapeHtml(b.grievanceOfficerEmail)}</a>`);
    if (b.grievanceOfficerPhone) rows.push(`Phone: <a href="tel:${escapeHtml(b.grievanceOfficerPhone)}">${escapeHtml(b.grievanceOfficerPhone)}</a>`);
    if (b.legalName) rows.push(`For: ${escapeHtml(b.legalName)}${b.registeredAddress ? ', ' + escapeHtml(b.registeredAddress) : ''}`);
    if (b.supportHours) rows.push(`Hours: ${escapeHtml(b.supportHours)}`);
    $('officer').innerHTML = rows.length ? rows.map(r => `<p>${r}</p>`).join('')
      : '<p>Please use the form below. Your complaint goes straight to our grievance officer.</p>';
  }

  function prefill() {
    try {
      const c = JSON.parse(localStorage.getItem('bapi_customer') || 'null');
      if (c && API.account.isLoggedIn()) { $('cName').value = c.name || ''; $('cEmail').value = c.email || ''; }
    } catch (e) { /* ignore */ }
    if (new URLSearchParams(location.search).get('about') === 'PRIVACY') $('cCategory').value = 'PRIVACY';
    const order = new URLSearchParams(location.search).get('order');
    if (order) { $('cOrder').value = order; $('cCategory').value = 'ORDER'; }
  }

  function renderComplaint(c) {
    const replies = (c.replies || []).map(r => `<li><span class="muted">${fmt(r.at)}</span><p>${escapeHtml(r.message).replace(/\n/g, '<br>')}</p></li>`).join('');
    return `<div class="ticket-card">
      <div class="ticket-head"><strong>${escapeHtml(c.ticket)}</strong><span class="status-pill s-${escapeHtml(c.status)}">${STATUS[c.status] || escapeHtml(c.status)}</span></div>
      <p><strong>${escapeHtml(c.subject)}</strong></p>
      ${c.message ? `<p>${escapeHtml(c.message).replace(/\n/g, '<br>')}</p>` : ''}
      <p class="muted">Filed ${fmt(c.createdAt)} · Acknowledged ${fmt(c.acknowledgedAt)} · Resolve by ${fmt(c.resolveBy)}</p>
      ${replies ? `<h3>Replies from us</h3><ul class="reply-list">${replies}</ul>` : '<p class="muted">No reply yet.</p>'}
    </div>`;
  }

  document.addEventListener('DOMContentLoaded', () => {
    showOfficer();
    prefill();
    $('complaintForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      const btn = e.submitter || e.target.querySelector('button');
      btn.disabled = true;
      try {
        const c = await API.complaints.file({
          name: $('cName').value, email: $('cEmail').value, phone: $('cPhone').value, orderNumber: $('cOrder').value,
          category: $('cCategory').value, subject: $('cSubject').value, message: $('cMessage').value,
        });
        e.target.hidden = true;
        $('complaintDone').hidden = false;
        $('complaintDone').innerHTML = `<strong>Complaint received.</strong> Your ticket number is <strong>${escapeHtml(c.ticket)}</strong>.
          Please keep it to track progress. We will acknowledge it by ${fmt(c.acknowledgeBy)}.
          <h3>Your copy of the complaint, as we recorded it</h3>
          <dl class="complaint-copy">${[['Name', c.name], ['Email', c.email], ['Phone', c.phone], ['Order', c.orderNumber],
            ['About', $('cCategory').selectedOptions[0]?.textContent], ['Subject', c.subject], ['Message', c.message], ['Received', fmt(c.createdAt)], ['Resolve by', fmt(c.resolveBy)]]
            .filter(x => x[1]).map(([k, v]) => `<div><dt>${k}</dt><dd>${escapeHtml(v).replace(/\n/g, '<br>')}</dd></div>`).join('')}</dl>
          <button type="button" class="btn btn-outline" id="printCopy">Print or save this copy</button>`;
        $('printCopy').addEventListener('click', () => window.print());
        $('tTicket').value = c.ticket;
        $('tEmail').value = c.email;
      } catch (err) {
        showToast(err.message, 'error');
      } finally {
        btn.disabled = false;
      }
    });
    $('trackForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      try {
        $('trackResult').innerHTML = renderComplaint(await API.complaints.track($('tTicket').value, $('tEmail').value));
      } catch (err) {
        $('trackResult').innerHTML = `<p class="notice error">${escapeHtml(err.message)}</p>`;
      }
    });
  });
})();
