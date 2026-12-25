/** Printable invoice for a confirmed order. */
(async function () {
  const box = document.getElementById('invoice');
  document.getElementById('printBtn').addEventListener('click', () => window.print());
  const n = new URLSearchParams(location.search).get('n');
  const d = (x) => x ? new Date(x).toLocaleDateString('en-IN', { dateStyle: 'medium' }) : '';
  try {
    const [o, b] = await Promise.all([API.account.order(n), API.legal.business()]);
    if (!o.invoiceNumber) { box.innerHTML = '<p>The invoice is issued once the order is confirmed.</p>'; return; }
    const a = o.shippingAddress || {};
    const seller = [b.legalName || 'Bapi Digital', b.registeredAddress, b.gstin && 'GSTIN: ' + b.gstin,
      b.email, b.phone].filter(Boolean).map(escapeHtml).join('<br>');
    const buyer = [o.customerName, [a.line1, a.line2].filter(Boolean).join(', '),
      [a.city, a.state, a.pincode].filter(Boolean).join(', '), o.customerEmail, o.customerPhone]
      .filter(Boolean).map(escapeHtml).join('<br>');
    box.innerHTML = `
      <div class="inv-head"><div><h1>Invoice</h1>${seller}</div>
        <div class="inv-meta"><strong>${escapeHtml(o.invoiceNumber)}</strong><br>Date: ${d(o.invoiceDate)}<br>
        Order: ${escapeHtml(o.orderNumber)}<br>Order date: ${d(o.createdAt)}</div></div>
      <div class="parties"><div><h2>Bill to</h2>${buyer}</div>
        <div><h2>${o.fulfilment === 'PICKUP' ? 'Collected from' : 'Ship to'}</h2>${o.fulfilment === 'PICKUP' ? 'Store pickup' : buyer}</div></div>
      <table><thead><tr><th>#</th><th>Item</th><th>HSN</th><th class="num">Qty</th><th class="num">Rate</th><th>Amount</th></tr></thead><tbody>
        ${o.items.map((i, k) => `<tr><td>${k + 1}</td><td>${escapeHtml(i.name)}</td><td>${escapeHtml(i.hsnCode || '')}</td><td class="num">${i.quantity}</td>
          <td class="num">${formatPrice(i.unitPrice)}</td><td>${formatPrice(i.lineTotal)}</td></tr>`).join('')}
      </tbody><tfoot>
        <tr><td colspan="5">Subtotal</td><td>${formatPrice(o.subtotal)}</td></tr>
        <tr><td colspan="5">Delivery</td><td>${formatPrice(o.shippingFee)}</td></tr>
        <tr class="total"><td colspan="5">Total</td><td>${formatPrice(o.total)}</td></tr>
        ${o.refundedAmount ? `<tr><td colspan="5">Refunded</td><td>−${formatPrice(o.refundedAmount)}</td></tr>` : ''}
      </tfoot></table>
      <p>Payment: ${escapeHtml(o.paymentMethod)} — ${escapeHtml(o.paymentStatus)}</p>
      <p class="note">The total is the full amount payable. This is a computer-generated invoice and needs no signature.
        For help, see ${escapeHtml(location.origin)}/grievance.html</p>`;
  } catch (e) {
    box.innerHTML = `<p>${escapeHtml(e.message)}. Please <a href="account.html">sign in</a> to view your invoice.</p>`;
  }
})();
