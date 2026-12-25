/** Shared order labels for the store (order page, account page). */
window.OrderView = (function () {
  const STATUS = {
    PENDING_PAYMENT: 'Awaiting payment', PLACED: 'Placed', CONFIRMED: 'Confirmed', PACKED: 'Packed',
    SHIPPED: 'Shipped', OUT_FOR_DELIVERY: 'Out for delivery', READY_FOR_PICKUP: 'Ready for pickup',
    DELIVERED: 'Delivered', PICKED_UP: 'Collected', RETURNED_TO_STORE: 'Could not be delivered', CANCELLED: 'Cancelled',
  };
  const PAY = { PENDING: 'Not paid yet', PAID: 'Paid', FAILED: 'Failed', REFUND_PENDING: 'Refund in progress', REFUNDED: 'Refunded', PARTIALLY_REFUNDED: 'Partly refunded' };
  const METHOD = { ONLINE: 'Online (Razorpay)', COD: 'Cash on delivery / at store', WHATSAPP: 'WhatsApp order' };
  const RET = { REQUESTED: 'Requested', APPROVED: 'Approved', REJECTED: 'Rejected', RECEIVED: 'Item received', REFUNDED: 'Refunded', REPLACED: 'Replaced' };
  const STEPS_DELIVERY = ['PLACED', 'CONFIRMED', 'PACKED', 'SHIPPED', 'OUT_FOR_DELIVERY', 'DELIVERED'];
  const STEPS_PICKUP = ['PLACED', 'CONFIRMED', 'PACKED', 'READY_FOR_PICKUP', 'PICKED_UP'];
  const date = (d, time) => d ? new Date(d).toLocaleString('en-IN', time ? { dateStyle: 'medium', timeStyle: 'short' } : { dateStyle: 'medium' }) : '';
  const pill = (s, map = STATUS) => `<span class="status-pill s-${escapeHtml(s)}">${escapeHtml(map[s] || s)}</span>`;

  /** Progress bar of the order's steps; cancelled orders show their history only. */
  function tracker(o) {
    if (['CANCELLED', 'PENDING_PAYMENT', 'RETURNED_TO_STORE'].includes(o.status)) return '';
    const steps = o.fulfilment === 'PICKUP' ? STEPS_PICKUP : STEPS_DELIVERY;
    const at = steps.indexOf(o.status);
    return `<ol class="tracker">${steps.map((s, i) => `<li class="${i <= at ? 'done' : ''}${i === at ? ' current' : ''}">${STATUS[s]}</li>`).join('')}</ol>`;
  }
  function waMessage(order) {
    const lines = order.items.map((i, n) => `${n + 1}. ${i.name} × ${i.quantity} — ${formatPrice(i.lineTotal)}`).join('\n');
    const where = order.fulfilment === 'PICKUP' ? 'Store pickup'
      : `${order.shippingAddress.line1}, ${order.shippingAddress.city} ${order.shippingAddress.pincode}`;
    return `*Order ${order.orderNumber}*\n\n${lines}\n\n*Total: ${formatPrice(order.total)}*\n${where}\n\nPlease confirm my order.`;
  }
  return { waMessage, STATUS, PAY, METHOD, RET, date, pill, tracker };
})();
