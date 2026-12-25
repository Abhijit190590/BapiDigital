/**
 * Bapi Digital admin: overview, orders, returns, complaints, customers, business & legal, staff, security, compliance.
 * Sections are shown or hidden by role (OWNER / MANAGER / SUPPORT); the server enforces the same rules.
 */
(function () {
  if (!API.isLoggedIn()) return;
  const { icon, label, head, empty, loading, ask } = AdminUI;
  const user = (() => { try { return JSON.parse(localStorage.getItem('bapi_user') || '{}') || {}; } catch (e) { return {}; } })();
  const role = user.role || '';
  window.AdminRole = { role, canEditCatalog: () => role === 'OWNER' || role === 'MANAGER', isOwner: () => role === 'OWNER' };

  const $ = (id) => document.getElementById(id);
  const ORDER_STATUSES = ['PENDING_PAYMENT', 'PLACED', 'CONFIRMED', 'PACKED', 'SHIPPED', 'OUT_FOR_DELIVERY', 'READY_FOR_PICKUP', 'DELIVERED', 'PICKED_UP', 'RETURNED_TO_STORE', 'CANCELLED'];
  const NEXT = { PENDING_PAYMENT: ['CANCELLED'], PLACED: ['CONFIRMED', 'CANCELLED'], CONFIRMED: ['PACKED', 'CANCELLED'],
    PACKED: ['SHIPPED', 'READY_FOR_PICKUP', 'CANCELLED'], SHIPPED: ['OUT_FOR_DELIVERY', 'DELIVERED', 'RETURNED_TO_STORE'], OUT_FOR_DELIVERY: ['DELIVERED', 'RETURNED_TO_STORE'],
    RETURNED_TO_STORE: ['SHIPPED', 'CANCELLED'],
    READY_FOR_PICKUP: ['PICKED_UP', 'CANCELLED'] };
  const date = (d) => d ? new Date(d).toLocaleString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', hour: 'numeric', minute: '2-digit' }) : '—';
  const pill = (s) => `<span class="pill s-${escapeHtml(s)}">${escapeHtml(label(s))}</span>`;
  const err = (box, e) => { box.innerHTML = `<p class="ops-error" role="alert">${escapeHtml(e.message)}</p>`; };
  const saveJson = (data, name) => {
    const url = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }));
    Object.assign(document.createElement('a'), { href: url, download: name }).click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  // Support can look at products but not change them
  document.body.classList.toggle('catalog-readonly', !AdminRole.canEditCatalog());

  // Hide menu entries this role cannot use
  document.querySelectorAll('.sidebar-nav [data-roles]').forEach(a => { a.hidden = !a.dataset.roles.split(' ').includes(role); });
  $('userName').textContent = user.username || '';
  $('roleBadge').textContent = label(role) || 'Staff';

  // ---------- Overview ----------
  const isOpenComplaint = (c) => !['RESOLVED', 'CLOSED'].includes(c.status);

  function setCount(id, n) { const el = $(id); el.textContent = n > 99 ? '99+' : n; el.hidden = !n; }

  /** Work waiting for someone; also drives the numbers in the menu. */
  async function waiting() {
    const [placed, confirmed, packed, returns, complaints] = await Promise.all([
      API.admin.orderCount('PLACED'), API.admin.orderCount('CONFIRMED'), API.admin.orderCount('PACKED'), API.admin.returns(), API.admin.complaints()]);
    const w = { placed, packing: confirmed + packed, returns: returns.filter(r => r.status === 'REQUESTED').length, complaints: complaints.filter(isOpenComplaint).length };
    setCount('countOrders', w.placed); setCount('countReturns', w.returns); setCount('countComplaints', w.complaints);
    return w;
  }
  const refreshCounts = () => waiting().catch(() => { /* the numbers are a convenience */ });

  const plural = (n, one, many) => `${n} ${n === 1 ? one : many}`;
  function summary(w) {
    const parts = [w.placed && plural(w.placed, 'new order to confirm', 'new orders to confirm'), w.packing && `${w.packing} to pack or send`,
      w.returns && plural(w.returns, 'return to review', 'returns to review'), w.complaints && plural(w.complaints, 'open complaint', 'open complaints')].filter(Boolean);
    if (!parts.length) return 'Nothing is waiting for you right now.';
    return `You have ${parts.length > 1 ? parts.slice(0, -1).join(', ') + ' and ' + parts[parts.length - 1] : parts[0]}.`;
  }

  function ordersChart(page) {
    const DAY = 86400000, today = new Date(); today.setHours(0, 0, 0, 0);
    const dayStart = (d) => { const x = new Date(d); x.setHours(0, 0, 0, 0); return x.getTime(); };
    let days = 14;
    // Only the latest 100 orders are loaded: show just the days they cover completely
    if ((page.totalElements ?? 0) > page.content.length && page.content.length) {
      const oldest = dayStart(page.content[page.content.length - 1].createdAt);
      days = Math.max(1, Math.min(14, Math.round((today.getTime() - oldest) / DAY)));
    }
    const data = Array.from({ length: days }, (_, i) => { const d = new Date(today); d.setDate(d.getDate() - (days - 1 - i)); return { t: d.getTime(), n: 0 }; });
    page.content.forEach(o => { const day = data.find(x => x.t === dayStart(o.createdAt)); if (day) day.n++; });
    const title = `Orders in the last ${days} days`;
    const total = data.reduce((a, d) => a + d.n, 0);
    if (!total) return `<div class="card"><h2>${title}</h2>${empty('orders', 'No orders in this period', 'New orders show up here day by day.')}</div>`;
    const max = Math.max(...data.map(d => d.n)), step = Math.max(1, Math.ceil(max / 2)), top = step * 2;
    const short = (t) => new Date(t).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' });
    return `<div class="card"><div class="card-head"><h2>${title}</h2><span class="muted mono">${plural(total, 'order', 'orders')}</span></div>
      <div class="chart" aria-hidden="true"><div class="chart-axis"><span>${top}</span><span>${step}</span><span>0</span></div>
        <div class="chart-bars">${data.map((d, i) => `<div class="chart-day"><i style="height:${d.n / top * 100}%"></i><em>${short(d.t)}: ${plural(d.n, 'order', 'orders')}</em>
          <span>${(days - 1 - i) % 3 === 0 ? short(d.t) : ''}</span></div>`).join('')}</div></div>
      <table class="sr-only"><caption>${title}</caption><tr><th>Day</th><th>Orders</th></tr>${data.map(d => `<tr><td>${short(d.t)}</td><td>${d.n}</td></tr>`).join('')}</table></div>`;
  }

  /** Visitors per day: totals only, nobody is identified. */
  function visitorsCard(v) {
    const today = v.days[v.days.length - 1], week = v.days.slice(-7).reduce((a, d) => a + d.visitors, 0);
    const top = Math.max(1, ...v.days.map(d => d.visitors));
    const short = (d) => new Date(d + 'T00:00').toLocaleDateString('en-IN', { day: 'numeric', month: 'short' });
    return `<div class="card visitors"><div class="card-head"><h2>Visitors</h2><span class="muted mono">last 14 days</span></div>
      <dl class="facts inline"><div><dt>Today</dt><dd>${today.visitors}</dd></div><div><dt>Last 7 days</dt><dd>${week}</dd></div><div><dt>Page views today</dt><dd>${today.views}</dd></div><div><dt>All visitors so far</dt><dd>${v.total}</dd></div></dl>
      <div class="spark" aria-hidden="true">${v.days.map(d => `<div class="chart-day"><i style="height:${d.visitors / top * 100}%"></i><em>${short(d.day)}: ${plural(d.visitors, 'visitor', 'visitors')}</em></div>`).join('')}</div>
      <table class="sr-only"><caption>Visitors in the last 14 days</caption><tr><th>Day</th><th>Visitors</th></tr>${v.days.map(d => `<tr><td>${short(d.day)}</td><td>${d.visitors}</td></tr>`).join('')}</table></div>`;
  }

  const orderRows = (list) => `<div class="table-wrap"><table class="admin-table"><thead><tr><th>Order</th><th>Customer</th><th>Delivery</th><th>Payment</th>
    <th class="num">Total</th><th>Status</th></tr></thead><tbody>${list.map(o => `<tr class="row-link" data-order="${escapeHtml(o.orderNumber)}">
      <td><button class="link-btn">${escapeHtml(o.orderNumber)}</button><small>${date(o.createdAt)}</small></td>
      <td>${escapeHtml(o.customerName || '—')}<small>${escapeHtml(o.customerPhone || '')}</small></td>
      <td>${o.fulfilment === 'PICKUP' ? 'Store pickup' : 'Delivery'}</td>
      <td>${escapeHtml(label(o.paymentMethod))}<small>${escapeHtml(label(o.paymentStatus))}</small></td>
      <td class="num">${formatPrice(o.total)}</td><td>${pill(o.status)}</td></tr>`).join('')}</tbody></table></div>`;

  async function dashboard() {
    const box = $('overview');
    const hour = new Date().getHours();
    const hello = hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening';
    const today = new Date().toLocaleDateString('en-IN', { weekday: 'long', day: 'numeric', month: 'long' });
    if (!box.innerHTML) box.innerHTML = head(today, hello) + loading;
    const manage = AdminRole.canEditCatalog();
    try {
      const [w, page, stats, report, visits] = await Promise.all([waiting(), API.admin.orders(''), API.getStats(), manage ? API.admin.compliance() : null, API.admin.visits().catch(() => null)]);
      const tile = (n, text, section, extra = '') => `<button class="tile" data-goto="${section}" ${extra}><b>${n}</b><span>${text}</span></button>`;
      const checks = report ? Object.entries(report.checks) : [];
      const todo = checks.filter(([, ok]) => !ok);
      const stock = [[stats.outOfStock, 'out of stock', 'out'], [stats.lowStock, 'running low', 'low']].filter(([n]) => n > 0);
      box.innerHTML = head(today, hello, summary(w), manage ? `<button class="btn btn-primary" data-new-product>${icon('plus')}Add product</button>` : '') + `
        <div class="tiles">${tile(w.placed, 'New orders', 'orders', 'data-status="PLACED"')}${tile(w.packing, 'To pack or send', 'orders')}
          ${tile(w.returns, 'Returns to review', 'returns')}${tile(w.complaints, 'Open complaints', 'complaints')}</div>
        <div class="overview-grid">${ordersChart(page)}
          <div class="card"><h2>${report ? 'Last 30 days' : 'Store'}</h2><dl class="facts">
            ${report ? `<div><dt>Money received</dt><dd>${formatPrice(report.revenue30d)}</dd></div><div><dt>Refunded</dt><dd>${formatPrice(report.refunded30d)}</dd></div>
              <div><dt>Orders</dt><dd>${report.orders30d}</dd></div><div><dt>Cancelled</dt><dd>${report.cancelled30d}</dd></div>` : ''}
            <div><dt>Products</dt><dd>${stats.totalProducts}</dd></div></dl>
            ${stock.map(([n, text, f]) => `<button class="note-link" data-goto="products" data-stock="${f}"><span>${plural(n, 'product', 'products')} ${text}</span>${icon('next')}</button>`).join('')}
            ${AdminRole.isOwner() && !stats.whatsappNumber ? `<button class="note-link" data-goto="whatsapp"><span>Add your WhatsApp number</span>${icon('next')}</button>` : ''}
            ${todo.length ? `<button class="note-link" data-goto="compliance"><span>Store set-up: ${checks.length - todo.length} of ${checks.length} done</span>${icon('next')}</button>` : ''}</div></div>
        ${visits ? visitorsCard(visits) : ''}
        <div class="block-head"><h2>Latest orders</h2>${page.content.length ? '<button class="view-all" data-goto="orders">All orders</button>' : ''}</div>
        ${page.content.length ? orderRows(page.content.slice(0, 6)) : `<div class="card">${empty('orders', 'No orders yet', 'Orders appear here as soon as customers place them.')}</div>`}`;
    } catch (e) { box.innerHTML = head(today, hello) + '<div id="ovErr"></div>'; err($('ovErr'), e); }
  }
  $('overview').addEventListener('click', (e) => {
    const go = e.target.closest('[data-goto]'), row = e.target.closest('[data-order]');
    if (e.target.closest('[data-new-product]')) return newProduct();
    if (row) { showSection('orders', { order: row.dataset.order }); return; }
    if (!go) return;
    if (go.dataset.stock) { $('adminProductSearch').value = ''; $('adminCategoryFilter').value = ''; $('adminStockFilter').value = go.dataset.stock; }
    showSection(go.dataset.goto, { status: go.dataset.status });
  });

  // ---------- Orders ----------
  let orderFilter = '';
  async function orders(box, opts = {}) {
    if (opts.order) return orderDetail(box, opts.order);
    if ('status' in opts || opts.fromMenu) orderFilter = opts.status || '';
    box.innerHTML = head('Sales', 'Orders', '', `<select id="oFilter" class="form-control" aria-label="Filter by status">
      <option value="">All orders</option>${ORDER_STATUSES.map(k => `<option value="${k}" ${k === orderFilter ? 'selected' : ''}>${label(k)}</option>`).join('')}</select>`)
      + `<div id="oList">${loading}</div>`;
    $('oFilter').onchange = () => orders(box, { status: $('oFilter').value });
    try {
      const page = await API.admin.orders(orderFilter);
      const total = page.totalElements ?? page.content.length;
      $('oList').innerHTML = !page.content.length ? `<div class="card">${orderFilter ? empty('orders', 'No orders with this status') : empty('orders', 'No orders yet', 'Orders appear here as soon as customers place them.')}</div>`
        : orderRows(page.content) + (total > page.content.length ? `<p class="table-note">Showing the latest ${page.content.length} of ${total}. Choose a status to narrow the list.</p>` : '');
      $('oList').onclick = (e) => { const b = e.target.closest('[data-order]'); if (b) orderDetail(box, b.dataset.order); };
    } catch (e) { err($('oList'), e); }
  }

  async function orderDetail(box, num) {
    box.innerHTML = loading;
    try {
      const o = await API.admin.order(num);
      const a = o.shippingAddress, pickup = o.fulfilment === 'PICKUP';
      const next = (NEXT[o.status] || []).filter(s => pickup
        ? !['SHIPPED', 'OUT_FOR_DELIVERY', 'DELIVERED'].includes(s) : !['READY_FOR_PICKUP', 'PICKED_UP'].includes(s))
        // Cancelling a paid order sends money back, which support staff may not do
        .filter(s => !(s === 'CANCELLED' && role === 'SUPPORT' && o.razorpayPaymentId));
      const waiting = (o.refunds || []).filter(r => r.status !== 'DONE');
      box.innerHTML = head('Order', o.orderNumber, `Placed ${date(o.createdAt)}`, `<button class="btn btn-outline" id="back">${icon('back')}All orders</button>`) +
        `<div class="form-columns"><div>
          <div class="card"><div class="card-head"><h2>Items</h2>${pill(o.status)}</div>
            <table class="line-items"><thead class="sr-only"><tr><th>Item</th><th>Quantity</th><th>Amount</th></tr></thead><tbody>
              ${o.items.map(i => `<tr><td>${escapeHtml(i.name)}<small>${formatPrice(i.unitPrice)} each</small></td><td class="num">× ${i.quantity}</td><td class="num">${formatPrice(i.lineTotal)}</td></tr>`).join('')}</tbody></table>
            <dl class="facts"><div><dt>Subtotal</dt><dd>${formatPrice(o.subtotal)}</dd></div><div><dt>Delivery</dt><dd>${o.shippingFee ? formatPrice(o.shippingFee) : 'Free'}</dd></div>
              <div class="total"><dt>Total</dt><dd>${formatPrice(o.total)}</dd></div>${o.refundedAmount ? `<div><dt>Refunded</dt><dd>${formatPrice(o.refundedAmount)}</dd></div>` : ''}</dl></div>
          <div class="card"><h2>History</h2><ol class="timeline">${[...o.history].reverse().map(h => `<li><strong>${escapeHtml(label(h.status))}</strong>
            ${h.note ? `<p>${escapeHtml(h.note)}</p>` : ''}<small>${date(h.at)}${h.by ? ' by ' + escapeHtml(h.by) : ''}</small></li>`).join('')}</ol></div></div>
        <div>
          ${next.length ? `<form class="card" id="stForm"><h2>Update order</h2>
            <label class="field">Change to<select id="nextSt" class="form-control">${next.map(s => `<option value="${s}">${label(s)}</option>`).join('')}</select></label>
            <div id="shipFields" hidden><label class="field">Courier<input id="courier" class="form-control"></label><label class="field">Tracking number<input id="trk" class="form-control"></label></div>
            <label class="field">Note to the customer<input id="stNote" class="form-control"><small>Optional. Shown on their order page.</small></label>
            <button class="btn btn-primary btn-block" id="stSave">Update order</button></form>` : ''}
          <div class="card"><h2>Customer</h2><p><strong>${escapeHtml(o.customerName || 'Details erased')}</strong></p>
            ${o.customerPhone ? `<p><a href="tel:${escapeHtml(o.customerPhone)}">${escapeHtml(o.customerPhone)}</a></p>` : ''}
            ${o.customerEmail ? `<p><a href="mailto:${escapeHtml(o.customerEmail)}">${escapeHtml(o.customerEmail)}</a></p>` : ''}
            ${o.customerNote ? `<blockquote>${escapeHtml(o.customerNote)}</blockquote>` : ''}</div>
          <div class="card"><h2>${pickup ? 'Store pickup' : 'Delivery'}</h2><p>${pickup ? 'The customer collects this order from the store.'
            : a ? escapeHtml([a.name, a.line1, a.line2, a.city, a.state, a.pincode].filter(Boolean).join(', ')) : 'No address on this order.'}</p>
            ${o.trackingNumber ? `<p class="mono">${escapeHtml(o.courier || 'Courier')}: ${escapeHtml(o.trackingNumber)}</p>` : ''}</div>
          <div class="card"><h2>Payment</h2><p>${escapeHtml(label(o.paymentMethod))}<br><span class="muted">${escapeHtml(label(o.paymentStatus))}</span></p>
            ${waiting.length ? `<p class="ops-error" role="alert">${formatPrice(waiting.reduce((n, r) => n + r.amount, 0))} has not been refunded yet${waiting.some(r => r.status === 'FAILED') ? ': Razorpay did not accept it' : ''}.</p>
              ${AdminRole.canEditCatalog() ? '<button class="btn btn-outline btn-sm" type="button" id="retryRefund">Try the refund again</button>' : ''}` : ''}</div>
        </div></div>`;
      $('back').onclick = () => orders(box);
      if ($('retryRefund')) $('retryRefund').onclick = async (e) => {
        e.target.disabled = true;
        try {
          const r = await API.admin.retryRefund(num);
          if (r.paymentStatus === 'REFUND_PENDING') showToast('Razorpay did not accept the refund. Check it in the Razorpay dashboard.', 'error'); else showToast('Refund sent');
          orderDetail(box, num);
        } catch (x) { showToast(x.message, 'error'); e.target.disabled = false; }
      };
      if (!next.length) return;
      const showShip = () => { $('shipFields').hidden = $('nextSt').value !== 'SHIPPED'; };
      $('nextSt').onchange = showShip;
      showShip();
      $('stForm').onsubmit = async (e) => {
        e.preventDefault();
        const status = $('nextSt').value;
        if (status === 'CANCELLED' && !await ask({ title: 'Cancel this order?', text: o.razorpayPaymentId ? `A cancelled order cannot be reopened. ${formatPrice(o.total - o.refundedAmount)} is sent back to the customer.` : 'A cancelled order cannot be reopened.', confirm: 'Cancel order', danger: true })) return;
        $('stSave').disabled = true;
        try {
          await API.admin.setOrderStatus(num, { status, courier: $('courier').value, trackingNumber: $('trk').value, note: $('stNote').value });
          showToast('Order updated');
          refreshCounts();
          orderDetail(box, num);
        } catch (x) { showToast(x.message, 'error'); $('stSave').disabled = false; }
      };
    } catch (e) { err(box, e); }
  }

  // ---------- Returns ----------
  const RNEXT = { REQUESTED: ['APPROVED', 'REJECTED'], APPROVED: ['RECEIVED', 'REJECTED'], RECEIVED: ['REFUNDED', 'REPLACED'] };
  const RVERB = { APPROVED: 'Approve', REJECTED: 'Reject', RECEIVED: 'Mark as received', REFUNDED: 'Refund', REPLACED: 'Mark as replaced' };
  async function returns(box) {
    box.innerHTML = head('Sales', 'Returns', 'Approve a request, mark the item as received, then refund or replace it.') + `<div id="rList">${loading}</div>`;
    try {
      const list = await API.admin.returns();
      $('rList').innerHTML = list.length ? list.map(r => {
        const next = (RNEXT[r.status] || []).filter(s => !(s === 'REFUNDED' && r.type !== 'RETURN') && !(s === 'REPLACED' && r.type !== 'REPLACEMENT'));
        return `<article class="card"><div class="card-head"><h2>${escapeHtml(r.number)}</h2>${pill(r.status)}</div>
          <dl class="facts inline"><div><dt>Order</dt><dd>${escapeHtml(r.orderNumber)}</dd></div><div><dt>Wants</dt><dd>${r.type === 'RETURN' ? 'Refund of ' + formatPrice(r.refundAmount) : 'Replacement'}</dd></div>
            <div><dt>Reason</dt><dd>${escapeHtml(label(r.reason))}</dd></div><div><dt>Asked on</dt><dd>${date(r.createdAt)}</dd></div></dl>
          <p>${r.items.map(i => `${escapeHtml(i.name)} × ${i.quantity}`).join('<br>')}</p>
          ${r.details ? `<blockquote>${escapeHtml(r.details)}</blockquote>` : ''}
          ${next.length && AdminRole.canEditCatalog() ? `<div class="btn-row">${next.map((s, n) => `<button class="btn btn-sm ${n ? 'btn-outline' : 'btn-primary'}" data-ret="${escapeHtml(r.number)}" data-st="${s}">${RVERB[s]}</button>`).join('')}</div>` : ''}</article>`;
      }).join('') : `<div class="card">${empty('returns', 'No return requests')}</div>`;
      $('rList').onclick = async (e) => {
        const b = e.target.closest('[data-ret]');
        if (!b) return;
        const st = b.dataset.st, r = list.find(x => x.number === b.dataset.ret), reject = st === 'REJECTED';
        const note = await ask({ title: `${RVERB[st]}: ${r.number}`, text: st === 'REFUNDED' ? `Refund ${formatPrice(r.refundAmount)}. An online payment is sent back to the customer.` : '',
          confirm: RVERB[st], danger: reject, field: { label: reject ? 'Reason, shown to the customer' : 'Note to the customer (optional)', required: reject } });
        if (note === null) return;
        try { await API.admin.updateReturn(r.number, { status: st, note }); showToast('Return updated'); refreshCounts(); returns(box); }
        catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('rList'), e); }
  }

  /** Lists show masked contact details; opening the full ones is written to the audit log. */
  async function showContact(btn, request) {
    try { const c = await request; btn.closest('[data-contact]').innerHTML = `<a href="mailto:${escapeHtml(c.email)}">${escapeHtml(c.email)}</a>${c.phone ? `<br><a href="tel:${escapeHtml(c.phone)}">${escapeHtml(c.phone)}</a>` : ''}`; }
    catch (x) { showToast(x.message, 'error'); }
  }

  // ---------- Complaints ----------
  async function complaints(box) {
    box.innerHTML = head('Sales', 'Complaints', 'Acknowledge within 48 hours and resolve within 30 days.') + `<div id="cList">${loading}</div>`;
    try {
      const list = await API.admin.complaints();
      const now = Date.now();
      $('cList').innerHTML = list.length ? list.map(c => {
        const late = isOpenComplaint(c) &&
          (new Date(c.resolveBy).getTime() < now || (!c.acknowledgedAt && new Date(c.acknowledgeBy).getTime() < now));
        return `<details class="card complaint"><summary><span><strong>${escapeHtml(c.subject)}</strong><small>${escapeHtml(c.ticket)}, ${escapeHtml(c.name)}</small></span>
            ${late ? '<span class="pill bad">Overdue</span>' : ''}${pill(c.status)}</summary>
          <dl class="facts inline"><div><dt>Contact</dt><dd data-contact>${c.email ? `${escapeHtml(c.email)}${c.phone ? '<br>' + escapeHtml(c.phone) : ''}${c.restricted || c.anonymised ? '' : `<br><button class="link-btn" type="button" data-show="${escapeHtml(c.ticket)}">Show contact</button>`}` : 'Closed account'}</dd></div>${c.orderNumber ? `<div><dt>Order</dt><dd>${escapeHtml(c.orderNumber)}</dd></div>` : ''}
            <div><dt>About</dt><dd>${escapeHtml(label(c.category))}</dd></div><div><dt>Received</dt><dd>${date(c.createdAt)}</dd></div><div><dt>Resolve by</dt><dd>${date(c.resolveBy)}</dd></div></dl>
          <blockquote>${escapeHtml(c.message)}</blockquote>
          ${(c.replies || []).length ? `<ol class="timeline">${c.replies.map(r => `<li><strong>${escapeHtml(r.by)}</strong>${r.internal ? ' <span class="pill">Staff only</span>' : ''}<p>${escapeHtml(r.message)}</p><small>${date(r.at)}</small></li>`).join('')}</ol>` : ''}
          <div class="reply" data-ticket="${escapeHtml(c.ticket)}">
            <label class="field">Reply<textarea class="form-control" rows="3"></textarea></label>
            <div class="reply-row"><label class="field">Status<select class="form-control">${['', 'ACKNOWLEDGED', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'].map(s => `<option value="${s}">${s ? label(s) : 'Keep as it is'}</option>`).join('')}</select></label>
              <label class="check"><input type="checkbox"><span>Staff only<small>The customer won't see it.</small></span></label>
              <button class="btn btn-primary" type="button">Save reply</button></div></div></details>`;
      }).join('') : `<div class="card">${empty('complaints', 'No complaints')}</div>`;
      $('cList').onclick = async (e) => {
        if (e.target.dataset.show) return showContact(e.target, API.admin.complaintContact(e.target.dataset.show));
        const f = e.target.closest('[data-ticket]');
        if (!f || e.target.tagName !== 'BUTTON') return;
        try {
          await API.admin.respondComplaint(f.dataset.ticket, { message: f.querySelector('textarea').value,
            internal: f.querySelector('input').checked, status: f.querySelector('select').value || null });
          showToast('Reply saved');
          refreshCounts();
          complaints(box);
        } catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('cList'), e); }
  }

  // ---------- Customers ----------
  async function customers(box, { q = '' } = {}) {
    box.innerHTML = head('Sales', 'Customers') + `<div class="filters"><label class="search-box">${icon('search')}<input type="search" id="cuQ" placeholder="Search name, email or phone" aria-label="Search customers" value="${escapeHtml(q)}"></label></div>
      <div id="cuList">${loading}</div>`;
    $('cuQ').onchange = () => customers(box, { q: $('cuQ').value });
    try {
      const list = await API.admin.customers(q);
      $('cuList').innerHTML = list.length ? `<div class="table-wrap"><table class="admin-table"><thead><tr><th>Customer</th><th>Contact</th><th class="num">Orders</th><th>Joined</th><th>Status</th><th><span class="sr-only">Actions</span></th></tr></thead><tbody>
        ${list.map(c => `<tr><td><strong>${escapeHtml(c.name)}</strong></td><td data-contact>${escapeHtml(c.email)}<small>${escapeHtml(c.phone || '')}</small><button class="link-btn" data-show="${escapeHtml(c.id)}">Show contact</button></td><td class="num">${c.orders}</td><td>${date(c.createdAt)}</td>
          <td><span class="pill ${c.active ? 'good' : 'bad'}">${c.active ? 'Active' : 'Blocked'}</span>${c.deletionRequestedAt ? '<br><span class="pill warn">Asked for deletion</span>' : ''}</td>
          <td><div class="actions">${AdminRole.canEditCatalog() ? `<button class="btn btn-sm btn-outline" data-data="${escapeHtml(c.id)}" title="Download everything stored about this customer">Export</button>
            <button class="btn btn-sm btn-outline" data-block="${escapeHtml(c.id)}" data-active="${!c.active}">${c.active ? 'Block' : 'Unblock'}</button>` : ''}
          ${AdminRole.isOwner() ? `<button class="btn btn-sm btn-outline danger" data-erase="${escapeHtml(c.id)}">Close</button>` : ''}</div></td></tr>`).join('')}
        </tbody></table></div>` : `<div class="card">${q ? empty('search', 'No customers match', 'Try another name, email or phone number.') : empty('customers', 'No customers yet')}</div>`;
      $('cuList').onclick = async (e) => {
        const t = e.target.closest('button');
        if (!t) return;
        if (t.dataset.show) return showContact(t, API.admin.customerContact(t.dataset.show));
        const c = list.find(x => x.id === (t.dataset.block || t.dataset.data || t.dataset.erase));
        try {
          if (t.dataset.block) {
            const on = t.dataset.active === 'true';
            const reason = await ask({ title: `${on ? 'Unblock' : 'Block'} ${c.name}?`, text: on ? '' : 'They will not be able to sign in or order.', confirm: on ? 'Unblock' : 'Block', danger: !on,
              field: { label: 'Reason (kept in the audit log)' } });
            if (reason === null) return;
            await API.admin.setCustomerActive(c.id, on, reason);
            showToast(on ? 'Customer unblocked' : 'Customer blocked');
          } else if (t.dataset.data) {
            saveJson(await API.admin.customer(c.id), 'customer-data.json');
            return;
          } else if (t.dataset.erase) {
            if (!await ask({ title: `Close ${c.name}'s account?`, text: 'They can no longer sign in, and staff no longer see their details. The law requires the data to be kept, locked, for one year after their last activity. Then it is erased. This cannot be undone.', confirm: 'Close account', danger: true })) return;
            const r = await API.admin.eraseCustomer(c.id);
            showToast(`Account closed. Data will be erased after ${new Date(r.eraseAfter).toLocaleDateString('en-IN', { day: 'numeric', month: 'long', year: 'numeric' })}.`);
          } else return;
          customers(box, { q });
        } catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('cuList'), e); }
  }

  // ---------- Business details ----------
  const GROUPS = [
    ['Business', [['legalName', 'Legal business name'], ['tradeName', 'Trade name'], ['registeredAddress', 'Registered address', 'wide'], ['gstin', 'GSTIN'], ['pan', 'PAN']]],
    ['Contact', [['email', 'Email'], ['phone', 'Phone'], ['supportHours', 'Support hours']]],
    ['Grievance officer', [['grievanceOfficerName', 'Name'], ['grievanceOfficerDesignation', 'Designation'], ['grievanceOfficerEmail', 'Email'], ['grievanceOfficerPhone', 'Phone']]],
    ['Questions about personal data', [['dataContactName', 'Name'], ['dataContactEmail', 'Email'], ['dataContactPhone', 'Phone'], ['boardComplaintUrl', 'Complaint page of the Data Protection Board', 'wide']], 'Shown in the privacy notice. If you leave the email and phone empty, the grievance officer is shown.'],
    ['Store pickup', [['pickupAddress', 'Pickup address', 'wide'], ['pickupHours', 'Pickup hours']]],
  ];
  const BIZ = GROUPS.flatMap(([, fields]) => fields.map(([k]) => k));
  const MONEY = [['returnWindowDays', 'Return window (days)'], ['shippingFee', 'Delivery fee (₹)'], ['freeShippingAbove', 'Free delivery above (₹)']];
  const KEEP = [['orderRetentionDays', 'Personal details on orders (days)'], ['complaintRetentionDays', 'Personal details on finished complaints (days)'], ['auditRetentionDays', 'Audit log (days)'],
    ['deletionGraceDays', 'Wait before closing an account (days)'], ['inactiveAccountDays', 'Account counts as unused after (days)']];
  const NUMS = [...MONEY, ...KEEP];
  const FLAGS = [['pickupEnabled', 'Store pickup'], ['onlinePaymentEnabled', 'Online payment (Razorpay)'],
    ['codEnabled', 'Cash on delivery'], ['whatsappOrderEnabled', 'WhatsApp ordering'], ['showVisitorCount', 'Visitor count in the footer']];
  const POLICIES = ['TERMS', 'PRIVACY', 'RETURNS', 'SHIPPING', 'CANCELLATION', 'GRIEVANCE'];

  async function legal(box) {
    box.innerHTML = head('Website', 'Business & legal', 'Shown on the store, invoices and policy pages. Empty fields are not shown to customers.') + `<div id="bizForm">${loading}</div><div class="card" id="polBox"></div>`;
    try {
      const b = await API.admin.business();
      const num = ([k, l]) => `<label class="field">${l}<input class="form-control" type="number" step="any" min="0" name="${k}" value="${b[k] ?? ''}"></label>`;
      $('bizForm').innerHTML = `<form id="bf">
        ${GROUPS.map(([title, fields, note]) => `<fieldset class="card"><legend>${title}</legend>${note ? `<p class="card-note">${note}</p>` : ''}<div class="field-grid">${fields.map(([k, l, wide]) =>
          `<label class="field ${wide || ''}">${l}<input class="form-control" name="${k}" value="${escapeHtml(b[k] || '')}"></label>`).join('')}</div></fieldset>`).join('')}
        <fieldset class="card"><legend>Store options</legend><div class="check-grid">${FLAGS.map(([k, l]) => `<label class="check"><input type="checkbox" name="${k}" ${b[k] ? 'checked' : ''}><span>${l}</span></label>`).join('')}</div>
          <div class="field-grid three">${MONEY.map(num).join('')}</div></fieldset>
        <fieldset class="card"><legend>How long data is kept</legend><p class="card-note">The law asks for at least one year (365 days) for orders, complaints and the audit log.</p><div class="field-grid three">${KEEP.map(num).join('')}</div></fieldset>
        <div class="save-bar"><button class="btn btn-primary">Save business details</button></div></form>`;
      $('bf').onsubmit = async (e) => {
        e.preventDefault();
        const f = e.target.elements, data = {};
        BIZ.forEach((k) => { data[k] = f[k].value.trim(); });
        NUMS.forEach(([k]) => { data[k] = f[k].value === '' ? null : Number(f[k].value); });
        FLAGS.forEach(([k]) => { data[k] = f[k].checked; });
        try { await API.admin.saveBusiness(data); sessionStorage.removeItem('bapi_business'); showToast('Business details saved'); }
        catch (x) { showToast(x.message, 'error'); }
      };
      policyEditor($('polBox'), 'TERMS');
    } catch (e) { $('polBox').hidden = true; err($('bizForm'), e); }
  }

  async function policyEditor(box, type) {
    box.innerHTML = `<div class="card-head"><h2>Policies</h2><select id="polType" class="form-control" aria-label="Policy">${POLICIES.map(t => `<option value="${t}" ${t === type ? 'selected' : ''}>${label(t)}</option>`).join('')}</select></div><div id="polArea">${loading}</div>`;
    $('polType').onchange = () => policyEditor(box, $('polType').value);
    try {
      const hist = await API.admin.policyHistory(type);
      const cur = hist[0] || {};
      $('polArea').innerHTML = `<p class="card-note">${cur.version ? `Version ${cur.version} is live, published ${date(cur.publishedAt)} by ${escapeHtml(cur.publishedBy || 'staff')}. <a href="../policy.html?type=${type}" target="_blank" rel="noopener">View it in the store</a>` : 'Not published yet. The store shows its built-in text.'}</p>
        <label class="field">Title<input id="polTitle" class="form-control" value="${escapeHtml(cur.title || '')}"></label>
        <label class="field">Text<textarea id="polText" class="form-control" rows="14">${escapeHtml(cur.content || '')}</textarea><small>Start a line with ## for a heading or - for a bullet point.</small></label>
        <label class="field">What changed?<input id="polSummary" class="form-control"></label>
        ${['TERMS', 'PRIVACY'].includes(type) ? '<label class="check"><input type="checkbox" id="polRe"><span>Ask customers to accept this version again</span></label>' : ''}
        <button class="btn btn-primary" id="polPub">Publish new version</button>
        ${hist.length ? `<h3>Earlier versions</h3><ol class="timeline">${hist.map(p => `<li><strong>Version ${p.version}</strong>${p.changeSummary ? `<p>${escapeHtml(p.changeSummary)}</p>` : ''}<small>${date(p.publishedAt)}</small></li>`).join('')}</ol>` : ''}`;
      $('polPub').onclick = async () => {
        if (!await ask({ title: `Publish the ${label(type).toLowerCase()}?`, text: 'Customers see the new version immediately. Older versions are kept.', confirm: 'Publish' })) return;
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
  const ROLES = ['MANAGER', 'SUPPORT']; // the one owner is set on the server
  async function staff(box) {
    box.innerHTML = head('Control', 'Staff & roles') + `<div class="form-columns"><div id="stList">${loading}</div><div>
      <form class="card" id="staffForm"><h2>Add someone</h2>
        <label class="field">Username<input name="username" class="form-control" required autocomplete="off"></label><label class="field">Name<input name="name" class="form-control" autocomplete="off"></label>
        <label class="field">Role<select name="role" class="form-control">${ROLES.map(r => `<option value="${r}" ${r === 'SUPPORT' ? 'selected' : ''}>${label(r)}</option>`).join('')}</select></label>
        <label class="field">Password<input name="password" type="password" autocomplete="new-password" class="form-control" required minlength="10"><small>10 or more characters, with letters and numbers.</small></label>
        <button class="btn btn-primary btn-block">Create account</button></form>
      <div class="card"><h2>What each role can do</h2><dl class="facts stacked"><div><dt>Owner</dt><dd>Everything. There is one owner, and that account cannot be disabled, deleted or given another role.</dd></div><div><dt>Manager</dt><dd>Products, orders, returns, complaints and reports</dd></div><div><dt>Support</dt><dd>Orders and complaints</dd></div></dl></div></div></div>`;
    const run = async (fn, done) => { try { await fn(); showToast(done); } catch (x) { showToast(x.message, 'error'); return; } staff(box); };
    $('staffForm').onsubmit = (e) => { e.preventDefault(); run(() => API.admin.createStaff(Object.fromEntries(new FormData(e.target))), 'Account created'); };
    try {
      const list = (await API.admin.staff()).sort((a, b) => (b.role === 'OWNER') - (a.role === 'OWNER'));
      const locked = (u) => u.role === 'OWNER' && !list.some(x => x.id !== u.id && x.active && x.role === 'OWNER');
      $('stList').innerHTML = `<div class="table-wrap"><table class="admin-table"><thead><tr><th>Person</th><th>Role</th><th>Last login</th><th><span class="sr-only">Actions</span></th></tr></thead><tbody>
        ${list.map(u => `<tr data-id="${escapeHtml(u.id)}"><td><strong>${escapeHtml(u.username)}</strong>${u.active ? '' : ' <span class="pill bad">Disabled</span>'}<small>${escapeHtml(u.name || '')}</small></td>
          <td>${locked(u) ? '<span class="pill lemon">Owner</span>' : `<select class="form-control" data-role aria-label="Role of ${escapeHtml(u.username)}">${(ROLES.includes(u.role) ? ROLES : [u.role, ...ROLES]).map(r => `<option value="${r}" ${r === u.role ? 'selected' : ''}>${label(r)}</option>`).join('')}</select>`}</td>
          <td>${date(u.lastLoginAt)}</td>
          <td><div class="actions"><button class="btn btn-sm btn-outline" data-reset>New password</button>
          ${locked(u) ? '' : `<button class="btn btn-sm btn-outline" data-toggle="${!u.active}">${u.active ? 'Disable' : 'Enable'}</button>
          <button class="btn btn-sm btn-outline danger" data-delete>Delete</button>`}</div></td></tr>`).join('')}
        </tbody></table></div>`;
      const table = $('stList').querySelector('table');
      const person = (el) => list.find(u => u.id === el.closest('tr').dataset.id);
      table.onclick = async (e) => {
        const b = e.target.closest('button');
        if (!b) return;
        const u = person(b);
        if (b.dataset.toggle) {
          const on = b.dataset.toggle === 'true';
          if (!on && !await ask({ title: `Disable ${u.username}?`, text: 'They will not be able to sign in until you enable the account again.', confirm: 'Disable', danger: true })) return;
          run(() => API.admin.updateStaff(u.id, { active: on }), on ? 'Account enabled' : 'Account disabled');
        } else if ('delete' in b.dataset) {
          if (!await ask({ title: `Delete ${u.username}?`, text: 'The account is removed for good and that person is signed out at once. The audit log keeps a record of what they did.', confirm: 'Delete account', danger: true })) return;
          run(() => API.admin.deleteStaff(u.id), 'Account deleted');
        } else {
          const pw = await ask({ title: `New password for ${u.username}`, confirm: 'Set password', field: { label: 'New password (10 or more characters, letters and numbers)', type: 'password', required: true, minlength: 10 } });
          if (pw) run(() => API.admin.updateStaff(u.id, { password: pw }), 'Password changed');
        }
      };
      table.onchange = async (e) => {
        if (!e.target.matches('[data-role]')) return;
        const u = person(e.target), to = e.target.value;
        if (await ask({ title: `Make ${u.username} ${to === 'MANAGER' ? 'a manager' : 'support staff'}?`, text: 'This changes what they can see and do.', confirm: 'Change role' }))
          await run(() => API.admin.updateStaff(u.id, { role: to }), 'Role changed');
        e.target.value = u.role;
      };
    } catch (e) { err($('stList'), e); }
  }

  // ---------- Security & audit ----------
  const statTiles = (list) => `<div class="tiles">${list.map(([l, v]) => `<div class="tile"><b>${v ?? 0}</b><span>${l}</span></div>`).join('')}</div>`;
  const SEVERITY = { INFO: ['', 'Info'], WARN: ['warn', 'Warning'], ALERT: ['bad', 'Alert'] };
  async function security(box, { severity = '', page = 0 } = {}) {
    box.innerHTML = head('Control', 'Security & audit', 'Sign-in problems and a record of what staff changed.') + `<div id="secStats">${loading}</div><div id="secLog"></div>`;
    try {
      const [s, log] = await Promise.all([API.admin.security(), AdminRole.isOwner() ? API.admin.audit(page, severity) : null]);
      $('secStats').innerHTML = statTiles([['Failed staff logins, 24 hours', s.failedStaffLogins24h], ['Failed customer logins, 24 hours', s.failedCustomerLogins24h],
        ['Lockouts, 24 hours', s.lockouts24h], ['Forbidden pages tried, 7 days', s.denied7d], ['Warnings, 7 days', s.warnings7d], ['Alerts, 7 days', s.alerts7d]]);
      if (!log) { $('secLog').innerHTML = '<p class="table-note">Only the owner can see the full audit log.</p>'; return; }
      const pages = Math.max(1, log.totalPages ?? log.page?.totalPages ?? 1);
      $('secLog').innerHTML = `<div class="block-head"><h2>Audit log</h2><select id="sevF" class="form-control" aria-label="Filter by level"><option value="">All levels</option>${Object.entries(SEVERITY).map(([v, [, l]]) => `<option value="${v}" ${v === severity ? 'selected' : ''}>${l}</option>`).join('')}</select></div>
        <div class="table-wrap"><table class="admin-table"><thead><tr><th>When</th><th>Level</th><th>Who</th><th>Action</th><th>Details</th><th>IP address</th></tr></thead><tbody>
        ${log.content.length ? log.content.map(a => `<tr><td class="nowrap">${date(a.at)}</td><td><span class="pill ${(SEVERITY[a.severity] || [''])[0]}">${escapeHtml((SEVERITY[a.severity] || [0, a.severity])[1])}</span></td><td>${escapeHtml(a.actor || '')}</td><td>${escapeHtml(label(a.action))}</td>
          <td class="break">${escapeHtml([a.target, a.details].filter(Boolean).join(', '))}</td><td class="mono">${escapeHtml(a.ip || '')}${a.via ? `<small>via ${escapeHtml(a.via)}</small>` : ''}</td></tr>`).join('') : `<tr><td colspan="6">${empty('security', 'Nothing recorded at this level')}</td></tr>`}</tbody></table></div>
        <div class="btn-row pager"><button class="btn btn-sm btn-outline" id="logNew" ${page ? '' : 'disabled'}>Newer</button><span class="muted mono">Page ${page + 1} of ${pages}, ${plural(log.totalElements ?? log.page?.totalElements ?? 0, 'entry', 'entries')}</span>
          <button class="btn btn-sm btn-outline" id="logOld" ${page + 1 < pages ? '' : 'disabled'}>Older</button></div>
        <p class="table-note">The IP address is what the visitor’s browser or proxy reported, and it can be faked. “Via” is the server that really connected.</p>
        <form class="card narrow" id="incForm"><h2>Record a security incident</h2><p class="card-note">Keeps a dated note in the audit log. If customer data was involved, record it under Data protection instead.</p>
          <label class="field">What happened?<input id="incSum" class="form-control" required></label><label class="field">What did you do about it?<input id="incAct" class="form-control"></label>
          <button class="btn btn-outline">Record incident</button></form>`;
      $('sevF').onchange = () => security(box, { severity: $('sevF').value });
      const turn = (p) => security(box, { severity, page: p }).then(() => $('secLog').scrollIntoView({ block: 'start' }));
      $('logNew').onclick = () => turn(page - 1);
      $('logOld').onclick = () => turn(page + 1);
      $('incForm').onsubmit = async (e) => {
        e.preventDefault();
        try { await API.admin.reportIncident($('incSum').value, $('incAct').value); showToast('Incident recorded'); security(box); }
        catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('secStats'), e); }
  }

  // ---------- Compliance ----------
  async function compliance(box) {
    box.innerHTML = head('Control', 'Compliance', 'What still needs filling in before the store is fully set up, and how the last month went.', `<button class="btn btn-outline" id="cmpDl" disabled>${icon('download')}Download report</button>`) + `<div id="cmp">${loading}</div>`;
    try {
      const r = await API.admin.compliance();
      const sla = r.complaintSla || {};
      const checks = Object.entries(r.checks), done = checks.filter(([, ok]) => ok).length;
      const name = (k) => k.replace(/^Published policy: (\w+)$/, (_, t) => `${label(t)} published`);
      $('cmp').innerHTML = `<div class="card"><div class="card-head"><h2>Store set-up</h2><span class="muted mono">${done} of ${checks.length} done</span></div>
          <ul class="checklist">${checks.map(([k, ok]) => `<li class="${ok ? 'done' : ''}">${ok ? icon('check') : '<i></i>'}<span>${escapeHtml(name(k))}<span class="sr-only">${ok ? ' (done)' : ' (to do)'}</span></span></li>`).join('')}</ul></div>
        <div class="block-head"><h2>Last 30 days</h2></div>
        ${statTiles([['Orders', r.orders30d], ['Cancelled', r.cancelled30d], ['Money received', formatPrice(r.revenue30d)], ['Refunded', formatPrice(r.refunded30d)]])}
        ${statTiles([['Complaints', r.complaints30d], ['Acknowledged in 48 hours', r.complaintsAckedIn48h], ['Late to acknowledge', sla.ackOverdue], ['Late to resolve', sla.resolveOverdue]])}
        ${statTiles([['Returns to review', r.returnsPending], ['Open complaints', r.complaintsOpen], ['Deletion requests', r.deletionRequestsPending]])}
        ${AdminRole.isOwner() ? `<div class="card narrow"><h2>Data clean-up</h2><p class="card-note">Twice a day the store closes accounts that are due, erases closed accounts after one year, and removes personal details from old orders and complaints.</p><button class="btn btn-outline" id="retBtn">Run it now</button></div>` : ''}`;
      $('cmpDl').disabled = false;
      $('cmpDl').onclick = () => saveJson(r, 'compliance-report.json');
      if ($('retBtn')) $('retBtn').onclick = async () => {
        if (!await ask({ title: 'Run the clean-up now?', text: 'Accounts that are due are closed or erased, and old orders and complaints lose their personal details. This cannot be undone.', confirm: 'Run clean-up', danger: true })) return;
        try { const x = await API.admin.runRetention(); showToast(`${plural(x.accountsClosed, 'account', 'accounts')} closed, ${x.accountsErased} erased, ${plural(x.ordersAnonymised, 'order', 'orders')} cleaned`); compliance(box); }
        catch (x) { showToast(x.message, 'error'); }
      };
    } catch (e) { err($('cmp'), e); }
  }

  const SECTIONS = { dashboard, orders, returns, complaints, customers, legal, staff, security, compliance };
  window.AdminSections = SECTIONS; // admin-dpdp.js adds its own
  const baseShow = window.showSection;
  window.showSection = function (name, opts = { fromMenu: true }) {
    baseShow(name);
    if (SECTIONS[name]) SECTIONS[name]($('ops-' + name), opts);
  };

  window.AdminOps = { date, saveJson, err };
  // Come back to the section that was open before a reload, if this role may see it (after every script has loaded)
  window.addEventListener('DOMContentLoaded', () => {
  const wanted = location.hash.slice(1);
  const link = /^[a-z]+$/i.test(wanted) && document.querySelector(`.sidebar-nav a[data-section="${wanted}"]`);
  showSection(link && !link.hidden ? wanted : 'dashboard');
  if (link && !link.hidden && wanted !== 'dashboard') refreshCounts();
  });
})();
