/** Order detail for the signed-in customer. */
(function () {
  const $ = (id) => document.getElementById(id);
  const V = window.OrderView;
  const num = new URLSearchParams(location.search).get('n');
  let order = null, shop = {};

  function itemsTable(o) {
    return `<table class="data-table"><thead><tr><th>Item</th><th>Qty</th><th>Price</th><th>Total</th></tr></thead><tbody>
      ${o.items.map(i => `<tr><td><a href="product.html?id=${encodeURIComponent(i.productId)}">${escapeHtml(i.name)}</a></td>
        <td>${i.quantity}</td><td>${formatPrice(i.unitPrice)}</td><td>${formatPrice(i.lineTotal)}</td></tr>`).join('')}
      </tbody><tfoot>
      ${o.shippingFee ? `<tr><td colspan="3">Subtotal</td><td>${formatPrice(o.subtotal)}</td></tr>
      <tr><td colspan="3">Delivery</td><td>${formatPrice(o.shippingFee)}</td></tr>` : ''}
      <tr class="total"><td colspan="3">Total</td><td>${formatPrice(o.total)}</td></tr>
      </tfoot></table>`;
  }

  function where(o) {
    if (o.fulfilment === 'PICKUP') return `<p>🏬 ${{ READY_FOR_PICKUP: 'Your order is ready. Please collect it from our store.', PICKED_UP: 'Collected from our store.', CANCELLED: 'This order was cancelled.' }[o.status] || 'Collect from our store. This page shows when it is ready.'}</p>
      ${escapeHtml([shop.pickupAddress, shop.pickupHours].filter(Boolean).join(' · '))}`;
    const a = o.shippingAddress || {};
    return `<p>🚚 ${escapeHtml(a.name || '')}<br>${escapeHtml([a.line1, a.line2].filter(Boolean).join(', '))}<br>
      ${escapeHtml(a.city || '')}, ${escapeHtml(a.state || '')} ${escapeHtml(a.pincode || '')}<br>${escapeHtml(a.phone || '')}</p>`;
  }

  function actions(o) {
    const a = [];
    if (o.paymentMethod === 'WHATSAPP' && o.status === 'PLACED') a.push('<button class="btn btn-primary" data-act="whatsapp">Send order on WhatsApp</button>');
    if (['PLACED', 'CONFIRMED'].includes(o.status)) a.push('<button class="btn btn-outline" data-act="cancel">Cancel order</button>');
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
    $('orderBody').innerHTML = `
      ${V.tracker(o)}
      ${actions(o)}
      ${o.trackingNumber ? `<div class="notice">📦 Shipped with <strong>${escapeHtml(o.courier || 'courier')}</strong>, tracking number <strong>${escapeHtml(o.trackingNumber)}</strong></div>` : ''}
      <div class="order-grid">
        <section class="panel"><h2>Items</h2>${itemsTable(o)}</section>
        <section class="panel"><h2>${o.fulfilment === 'PICKUP' ? 'Store pickup' : 'Delivery'}</h2>${where(o)}
          <h2>Payment</h2><p>${escapeHtml(V.METHOD[o.paymentMethod] || o.paymentMethod)} — ${escapeHtml(V.PAY[o.paymentStatus] || o.paymentStatus)}</p></section>
      </div>
      <section class="panel"><h2>Order updates</h2><ul class="timeline">${history}</ul></section>`;
  }

  async function load() {
    try {
      [order, shop] = await Promise.all([API.account.order(num), API.legal.checkoutOptions().catch(() => ({}))]);
      render();
    } catch (e) {
      $('orderBody').innerHTML = `<p class="notice error">${escapeHtml(e.message)}</p>`;
    }
  }

  document.addEventListener('DOMContentLoaded', () => {
    if (!API.account.isLoggedIn()) { location.replace('account.html?next=' + encodeURIComponent(location.pathname.split('/').pop() + location.search)); return; }
    if (!num) { location.replace('account.html#orders'); return; }
    $('orderNew').hidden = !new URLSearchParams(location.search).has('new');
    load();
    $('orderBody').addEventListener('click', async (e) => {
      const act = e.target.closest('[data-act]')?.dataset.act;
      if (act === 'whatsapp') Shop.openWhatsApp(V.waMessage(order));
      if (act === 'cancel') {
        const reason = prompt('Why are you cancelling? (optional)');
        if (reason === null) return;
        try { await API.account.cancelOrder(num, reason); showToast('Order cancelled'); load(); }
        catch (err) { showToast(err.message, 'error'); }
      }
    });
  });
})();
