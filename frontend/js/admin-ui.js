/**
 * Bapi Digital admin: shared interface pieces (icons, page headings, dialogs, readable labels).
 * Loaded before admin.js and admin-ops.js.
 */
(function () {
  // Same 24px line style as the store's header icons
  const ICONS = {
    privacy: '<path d="M6 11h12v9.5H6z"/><path d="M8.5 11V7.5a3.5 3.5 0 0 1 7 0V11M12 14.5v2.5"/>',
    dashboard: '<path d="M4 4h7v9H4zM13 4h7v5h-7zM13 11h7v9h-7zM4 15h7v5H4z"/>',
    orders: '<path d="M6 3.5h12V21l-3-1.8L12 21l-3-1.8L6 21V3.5Z"/><path d="M9 8h6M9 12h6"/>',
    returns: '<path d="M4 9h11a5 5 0 0 1 0 10h-5"/><path d="M8 5 4 9l4 4"/>',
    complaints: '<path d="M4 5h16v11.5H11L6.5 20v-3.5H4V5Z"/><path d="M12 8v3.5M12 13.8v.1"/>',
    customers: '<circle cx="9" cy="8.5" r="3.5"/><path d="M2.5 20c.7-3.7 3.2-5.2 6.5-5.2s5.8 1.5 6.5 5.2M15.5 5.3a3.5 3.5 0 0 1 0 6.4M18 15.2c2 .8 3.1 2.4 3.5 4.8"/>',
    products: '<path d="m12 3 8 4.3v9.4L12 21l-8-4.3V7.3L12 3Z"/><path d="m4 7.3 8 4.4 8-4.4M12 11.7V21"/>',
    categories: '<path d="M3.5 12.5V4h8.5l8.5 8.5-8.5 8.5-8.5-8.5Z"/><circle cx="8" cy="8.5" r="1.3"/>',
    gallery: '<path d="M3.5 4.5h17v15h-17z"/><circle cx="9" cy="9.5" r="1.7"/><path d="m4 17.5 5-4.5 3.5 3 3.5-4 4.5 4.5"/>',
    customize: '<path d="M4 7h9M17 7h3M4 17h3M11 17h9"/><circle cx="15" cy="7" r="2"/><circle cx="9" cy="17" r="2"/>',
    whatsapp: '<path d="M4 20.5 5.2 16A8.4 8.4 0 1 1 8.4 19L4 20.5Z"/><path d="M8.8 11.8h.1M12.2 11.8h.1M15.6 11.8h.1"/>',
    legal: '<path d="M12 4v16M8 20h8M5 7h14M5 7l-2.5 6.5a2.7 2.7 0 0 0 5 0L5 7ZM19 7l-2.5 6.5a2.7 2.7 0 0 0 5 0L19 7Z"/>',
    staff: '<circle cx="8" cy="15" r="4.5"/><path d="m11.3 11.7 8.2-8.2M15.5 7.5l3 3"/>',
    security: '<path d="M12 3 5 5.8v5.4c0 4.5 2.8 7.8 7 9.8 4.2-2 7-5.3 7-9.8V5.8L12 3Z"/><path d="m9 11.8 2.2 2.2 4-4.2"/>',
    compliance: '<path d="M6 3.5h8.5L18.5 8v12.5H6v-17Z"/><path d="m9 13.5 2.3 2.3 4-4.3"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    search: '<circle cx="11" cy="11" r="6.5"/><path d="m16 16 4.5 4.5"/>',
    edit: '<path d="M4 20v-4L15.5 4.5l4 4L8 20H4ZM13 7l4 4"/>',
    eye: '<path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12Z"/><circle cx="12" cy="12" r="2.8"/>',
    hide: '<path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12Z"/><circle cx="12" cy="12" r="2.8"/><path d="m4 20 16-16"/>',
    trash: '<path d="M4 6.5h16M9 6.5V4h6v2.5M6 6.5 7 20.5h10l1-14M10 10.5v6M14 10.5v6"/>',
    store: '<path d="M4 9.5 5.5 4h13L20 9.5a2.7 2.7 0 0 1-5.3 0 2.7 2.7 0 0 1-5.4 0A2.7 2.7 0 0 1 4 9.5ZM5.5 12.5V20h13v-7.5M10 20v-4.5h4V20"/>',
    truck: '<path d="M2.5 6h11v10.5h-11zM13.5 10h4l4 3.5v3h-8"/><circle cx="7" cy="17.5" r="2"/><circle cx="17" cy="17.5" r="2"/>',
    logout: '<path d="M14 4H5v16h9M10 12h10.5M17 8.5l3.5 3.5-3.5 3.5"/>',
    theme: '<circle cx="12" cy="12" r="8.5"/><path d="M12 3.5v17a8.5 8.5 0 0 0 0-17Z" fill="currentColor"/>',
    menu: '<path d="M4 7h16M4 12h16M4 17h16"/>',
    close: '<path d="m6 6 12 12M18 6 6 18"/>',
    back: '<path d="M20 12H4M10 6l-6 6 6 6"/>',
    next: '<path d="M4 12h16M14 6l6 6-6 6"/>',
    upload: '<path d="M12 16V4M7 9l5-5 5 5M4 16v4h16v-4"/>',
    download: '<path d="M12 4v12M7 11l5 5 5-5M4 16v4h16v-4"/>',
    star: '<path d="m12 4 2.5 5.1 5.6.8-4 4 .9 5.6-5-2.7-5 2.7.9-5.6-4-4 5.6-.8L12 4Z" fill="currentColor"/>',
    check: '<path d="m5 12.5 4.5 4.5L19 7.5"/>',
  };
  const icon = (name) => `<svg class="icon" viewBox="0 0 24 24" aria-hidden="true">${ICONS[name] || ''}</svg>`;

  // <span data-icon="orders"></span> in the page becomes the drawing
  document.querySelectorAll('[data-icon]').forEach(el => { el.innerHTML = icon(el.dataset.icon); });

  // Stored codes (ORDER_PLACED) shown the way people say them
  const LABELS = {
    PENDING_PAYMENT: 'Awaiting payment', PLACED: 'New', CONFIRMED: 'Confirmed', PACKED: 'Packed', SHIPPED: 'Shipped',
    OUT_FOR_DELIVERY: 'Out for delivery', READY_FOR_PICKUP: 'Ready for pickup', DELIVERED: 'Delivered', PICKED_UP: 'Collected', RETURNED_TO_STORE: 'Came back to the store', REFUND_PENDING: 'Refund not finished', CANCELLED: 'Cancelled',
    COD: 'Cash on delivery', ONLINE: 'Online', WHATSAPP: 'WhatsApp',
    PENDING: 'Not paid', PAID: 'Paid', FAILED: 'Payment failed', REFUNDED: 'Refunded', PARTIALLY_REFUNDED: 'Partly refunded',
    TERMS: 'Terms & conditions', PRIVACY: 'Privacy policy', RETURNS: 'Returns policy', SHIPPING: 'Shipping policy',
    CANCELLATION: 'Cancellation policy', GRIEVANCE: 'Grievance policy',
  };
  const label = (code) => {
    if (!code) return '';
    const text = String(code).replace(/_/g, ' ').toLowerCase();
    return LABELS[code] || text.charAt(0).toUpperCase() + text.slice(1);
  };

  /** Heading used at the top of every section. title and desc are plain text; actions is HTML. */
  const head = (group, title, desc = '', actions = '') => `<header class="page-head"><div>
    <p class="kicker">${escapeHtml(group)}</p><h1>${escapeHtml(title)}</h1>${desc ? `<p class="page-desc">${escapeHtml(desc)}</p>` : ''}</div>
    ${actions ? `<div class="page-actions">${actions}</div>` : ''}</header>`;

  const empty = (name, title, text = '') => `<div class="empty">${icon(name)}<h3>${escapeHtml(title)}</h3>${text ? `<p>${escapeHtml(text)}</p>` : ''}</div>`;
  const loading = '<p class="loading" role="status">Loading…</p>';

  /**
   * Asks the person to confirm, and optionally to type something.
   * Resolves to null when cancelled, the typed text when there is a field, otherwise true.
   */
  function ask({ title, text = '', confirm = 'Confirm', danger = false, field = null }) {
    return new Promise(resolve => {
      const d = document.createElement('dialog');
      d.className = 'dialog';
      d.setAttribute('aria-labelledby', 'dlgTitle');
      d.innerHTML = `<form method="dialog"><h2 id="dlgTitle">${escapeHtml(title)}</h2>
        ${text ? `<p>${escapeHtml(text)}</p>` : ''}
        ${field ? `<label class="field">${escapeHtml(field.label)}<input class="form-control" name="value" type="${field.type || 'text'}"
          ${field.type === 'password' ? 'autocomplete="new-password"' : 'autocomplete="off"'} ${field.required ? 'required' : ''} ${field.minlength ? `minlength="${field.minlength}"` : ''}></label>` : ''}
        <div class="dialog-actions"><button type="button" class="btn btn-outline" data-cancel>Cancel</button>
        <button type="submit" class="btn ${danger ? 'btn-danger' : 'btn-primary'}">${escapeHtml(confirm)}</button></div></form>`;
      document.body.appendChild(d);
      let answer = null;
      d.querySelector('form').addEventListener('submit', () => { answer = field ? d.querySelector('[name=value]').value.trim() : true; });
      d.querySelector('[data-cancel]').addEventListener('click', () => d.close());
      d.addEventListener('close', () => { d.remove(); resolve(answer); });
      d.showModal();
      // A destructive choice should not be one accidental Enter away
      if (danger && !field) d.querySelector('[data-cancel]').focus();
    });
  }

  window.AdminUI = { icon, label, head, empty, loading, ask };
})();
