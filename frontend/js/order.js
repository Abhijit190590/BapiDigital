/** Order detail for the signed-in customer. */
(function () {
  const $ = (id) => document.getElementById(id);
  const V = window.OrderView;
  const num = new URLSearchParams(location.search).get('n');
  let order = null, myReturns = [];

  function itemsTable(o) {
    return `<table class="data-table"><thead><tr><th>Item</th><th>Qty</th><th>Price</th><th>Total</th></tr></thead><tbody>
      ${o.items.map(i => `<tr><td><a href="product.html?id=${encodeURIComponent(i.productId)}">${escapeHtml(i.name)}</a></td>
        <td>${i.quantity}</td><td>${formatPrice(i.unitPrice)}</td><td>${formatPrice(i.lineTotal)}</td></tr>`).join('')}
      </tbody><tfoot>
      <tr><td colspan="3">Subtotal</td><td>${formatPrice(o.subtotal)}</td></tr>
      <tr><td colspan="3">Delivery</td><td>${o.shippingFee ? formatPrice(o.shippingFee) : 'Free'}</td></tr>
      <tr class="total"><td colspan="3">Total</td><td>${formatPrice(o.total)}</td></tr>
      ${o.refundedAmount ? `<tr><td colspan="3">Refunded</td><td>−${formatPrice(o.refundedAmount)}</td></tr>` : ''}
      </tfoot></table>`;
  }

  function where(o) {
    if (o.fulfilment === 'PICKUP') return '<p>🏬 Collect from our store. We will let you know when it is ready.</p>';
    const a = o.shippingAddress || {};
    return `<p>🚚 ${escapeHtml(a.name || '')}<br>${escapeHtml([a.line1, a.line2].filter(Boolean).join(', '))}<br>
      ${escapeHtml(a.city || '')}, ${escapeHtml(a.state || '')} ${escapeHtml(a.pincode || '')}<br>${escapeHtml(a.phone || '')}</p>`;
  }

  function actions(o) {
    const a = [];
    if (o.status === 'PENDING_PAYMENT') a.push('<button class="btn btn-primary" data-act="pay">Pay now</button>');
    if (o.paymentMethod === 'WHATSAPP' && o.status === 'PLACED') a.push('<button class="btn btn-primary" data-act="whatsapp">Send order on WhatsApp</button>');
    if (['PENDING_PAYMENT', 'PLACED', 'CONFIRMED'].includes(o.status)) a.push('<button class="btn btn-outline" data-act="cancel">Cancel order</button>');
    if (['DELIVERED', 'PICKED_UP'].includes(o.status)) a.push('<button class="btn btn-outline" data-act="return">Return or replace</button>');
    if (o.invoiceNumber) a.push(`<a class="btn btn-outline" href="invoice.html?n=${encodeURIComponent(o.orderNumber)}" target="_blank">Invoice</a>`);
    a.push(`<a class="btn btn-ghost" href="grievance.html?order=${encodeURIComponent(o.orderNumber)}">Report a problem</a>`);
    return `<div class="order-actions">${a.join('')}</div>`;
  }

  function render() {
    const o = order;
    $('orderTitle').textContent = 'Order ' + o.orderNumber;
    $('orderMeta').innerHTML = `Placed ${V.date(o.createdAt, true)} · ${V.pill(o.status)}`;
    const history = o.history.slice().reverse().map(h => `<li><strong>${escapeHtml(V.STATUS[h.status] || h.status)}</strong>
      <span class="muted">${V.date(h.at, true)}</span>${h.note ? `<p>${escapeHtml(h.note)}</p>` : ''}</li>`).join('');
    const rets = myReturns.map(r => `<li>${escapeHtml(r.number)} — ${r.type === 'RETURN' ? 'Refund' : 'Replacement'} ${V.pill(r.status, V.RET)}
      ${r.history.length && r.history[r.history.length - 1].note ? `<p class="muted">${escapeHtml(r.history[r.history.length - 1].note)}</p>` : ''}</li>`).join('');
    $('orderBody').innerHTML = `
      ${V.tracker(o)}
      ${actions(o)}
      ${o.trackingNumber ? `<div class="notice">📦 Shipped with <strong>${escapeHtml(o.courier || 'courier')}</strong>, tracking number <strong>${escapeHtml(o.trackingNumber)}</strong></div>` : ''}
      <div class="order-grid">
        <section class="panel"><h2>Items</h2>${itemsTable(o)}</section>
        <section class="panel"><h2>Delivery</h2>${where(o)}
          <h2>Payment</h2><p>${escapeHtml(V.METHOD[o.paymentMethod] || o.paymentMethod)} — ${escapeHtml(V.PAY[o.paymentStatus] || o.paymentStatus)}</p></section>
      </div>
      ${rets ? `<section class="panel"><h2>Returns</h2><ul class="plain-list">${rets}</ul></section>` : ''}
      <section class="panel"><h2>Order updates</h2><ul class="timeline">${history}</ul></section>`;
  }

  async function load() {
    try {
      [order, myReturns] = await Promise.all([API.account.order(num), API.account.returns()]);
      myReturns = myReturns.filter(r => r.orderNumber === num);
      render();
    } catch (e) {
      $('orderBody').innerHTML = `<p class="notice error">${escapeHtml(e.message)}</p>`;
    }
  }

  function openReturn() {
    $('returnItems').innerHTML = order.items.map(i => `<label class="return-item"><input type="number" min="0" max="${i.quantity}" value="0"
      data-id="${escapeHtml(i.productId)}" aria-label="Quantity of ${escapeHtml(i.name)}"> <span>${escapeHtml(i.name)} (bought ${i.quantity})</span></label>`).join('');
    $('returnDialog').showModal();
  }

  async function payNow() {
    const opts = await API.legal.checkoutOptions();
    if (!opts.online) { showToast('Online payment is not available right now.', 'error'); return; }
    if (!window.Razorpay) await new Promise((ok, fail) => {
      const s = document.createElement('script');
      s.src = 'https://checkout.razorpay.com/v1/checkout.js'; s.onload = ok; s.onerror = fail;
      document.head.appendChild(s);
    });
    new window.Razorpay({
      key: opts.razorpayKeyId, order_id: order.razorpayOrderId, currency: 'INR', amount: Math.round(order.total * 100),
      name: 'Bapi Digital', description: 'Order ' + order.orderNumber,
      handler: async (res) => {
        try { await API.account.verifyPayment({ orderNumber: order.orderNumber, ...res }); showToast('Payment received. Thank you!'); }
        catch (e) { showToast(e.message, 'error'); }
        load();
      },
    }).open();
  }

  document.addEventListener('DOMContentLoaded', () => {
    if (!API.account.isLoggedIn()) { location.replace('account.html?next=' + encodeURIComponent(location.pathname.split('/').pop() + location.search)); return; }
    if (!num) { location.replace('account.html#orders'); return; }
    $('orderNew').hidden = !new URLSearchParams(location.search).has('new');
    load();
    $('orderBody').addEventListener('click', async (e) => {
      const act = e.target.closest('[data-act]')?.dataset.act;
      if (act === 'pay') payNow().catch(err => showToast(err.message || 'Could not open payment', 'error'));
      if (act === 'whatsapp') Shop.openWhatsApp(V.waMessage(order));
      if (act === 'return') openReturn();
      if (act === 'cancel') {
        const reason = prompt('Why are you cancelling? (optional)');
        if (reason === null) return;
        try { await API.account.cancelOrder(num, reason); showToast('Order cancelled'); load(); }
        catch (err) { showToast(err.message, 'error'); }
      }
    });
    $('rCancel').addEventListener('click', () => $('returnDialog').close());
    $('returnForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      const items = [...$('returnItems').querySelectorAll('input')].map(i => ({ productId: i.dataset.id, quantity: Number(i.value) }))
        .filter(i => i.quantity > 0);
      if (!items.length) { showToast('Choose how many of which item to return.', 'error'); return; }
      try {
        await API.account.requestReturn({ orderNumber: num, type: $('rType').value, reason: $('rReason').value, details: $('rDetails').value, items });
        $('returnDialog').close();
        showToast('Return requested. We will contact you shortly.');
        load();
      } catch (err) { showToast(err.message, 'error'); }
    });
  });
})();
