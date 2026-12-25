/** Checkout: delivery or store pickup; Razorpay, pay on delivery/pickup, or WhatsApp. */
(function () {
  const $ = (id) => document.getElementById(id);
  const V = window.OrderView;
  let opts = {}, me = null;
  // The same for every try of this checkout, so pressing the button twice or losing the connection gives one order
  const requestId = () => Array.from(crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, '0')).join('');
  let checkoutId = requestId();

  function choice(name, value, title, desc, checked) {
    return `<label class="choice"><input type="radio" name="${name}" value="${value}" ${checked ? 'checked' : ''}>
      <span><strong>${title}</strong><small>${desc}</small></span></label>`;
  }
  const val = (name) => (document.querySelector(`input[name="${name}"]:checked`) || {}).value;

  function renderChoices() {
    const ful = [choice('ful', 'DELIVERY', '🚚 Home delivery', 'Delivered to your address', true)];
    if (opts.pickup) ful.push(choice('ful', 'PICKUP', '🏬 Collect from our store',
      escapeHtml([opts.pickupAddress, opts.pickupHours].filter(Boolean).join(' · ') || 'We will tell you when it is ready'), false));
    $('fulfilChoices').innerHTML = ful.join('');
    renderPay();
  }

  function renderPay() {
    const pickup = val('ful') === 'PICKUP';
    const pay = [];
    if (opts.online) pay.push(choice('pay', 'ONLINE', '💳 Pay online', 'UPI, cards, net banking, wallets (Razorpay)', true));
    if (opts.cod || pickup) pay.push(choice('pay', 'COD', pickup ? '💵 Pay at the store' : '💵 Cash on delivery', 'Pay when you receive it', !opts.online));
    if (opts.whatsapp) pay.push(choice('pay', 'WHATSAPP', '💬 Order on WhatsApp', 'We confirm the order and payment with you on WhatsApp', !pay.length));
    $('payChoices').innerHTML = pay.join('') || '<p>No payment method is available right now.</p>';
    $('addressBox').hidden = pickup;
    renderSummary();
  }

  function renderAddress() {
    const saved = (me.addresses || []);
    const a = saved[0] || {};
    const f = (id, label, v, extra = '') => `<div class="form-field"><label for="${id}">${label}</label><input id="${id}" value="${escapeHtml(v || '')}" ${extra}></div>`;
    $('addressBox').innerHTML = `<h3>Delivery address</h3><div class="form-grid two-col">
      ${f('aName', 'Full name *', a.name || me.name, 'autocomplete="name" maxlength="80"')}
      ${f('aPhone', 'Phone *', a.phone || me.phone, 'type="tel" autocomplete="tel" maxlength="15"')}
      ${f('aLine1', 'House / street *', a.line1, 'autocomplete="address-line1" maxlength="150"')}
      ${f('aLine2', 'Area / landmark', a.line2, 'autocomplete="address-line2" maxlength="150"')}
      ${f('aCity', 'City *', a.city, 'autocomplete="address-level2" maxlength="60"')}
      ${f('aState', 'State *', a.state, 'autocomplete="address-level1" maxlength="60"')}
      ${f('aPin', 'PIN code *', a.pincode, 'inputmode="numeric" autocomplete="postal-code" maxlength="6"')}
      </div><label class="consent"><input type="checkbox" id="aSave" ${saved.length ? '' : 'checked'}><span>Save this address to my account</span></label>`;
  }

  function totals() {
    const cart = Shop.readCart();
    const subtotal = Shop.cartTotal(cart);
    const pickup = val('ful') === 'PICKUP';
    const free = pickup || (opts.freeShippingAbove != null && subtotal >= opts.freeShippingAbove);
    const shipping = free ? 0 : Number(opts.shippingFee || 0);
    return { cart, subtotal, shipping, total: subtotal + shipping };
  }

  function renderSummary() {
    const t = totals();
    $('sumLines').innerHTML = t.cart.map(i => `<div class="summary-row"><span>${escapeHtml(i.name)} × ${i.qty}</span><span>${formatPrice(i.price * i.qty)}</span></div>`).join('');
    $('sumSubtotal').textContent = formatPrice(t.subtotal);
    $('sumShipping').textContent = t.shipping ? formatPrice(t.shipping) : 'Free';
    $('sumTotal').textContent = formatPrice(t.total);
    const pay = val('pay');
    $('placeBtn').textContent = pay === 'ONLINE' ? `Pay ${formatPrice(t.total)}` : pay === 'WHATSAPP' ? 'Place order & open WhatsApp' : 'Place order';
  }

  function address() {
    const g = (id) => $(id).value.trim();
    return { label: 'Home', name: g('aName'), phone: g('aPhone'), line1: g('aLine1'), line2: g('aLine2'),
      city: g('aCity'), state: g('aState'), pincode: g('aPin') };
  }

  function loadRazorpay() {
    if (window.Razorpay) return Promise.resolve();
    return new Promise((ok, fail) => {
      const s = document.createElement('script');
      s.src = 'https://checkout.razorpay.com/v1/checkout.js';
      s.onload = ok;
      s.onerror = () => fail(new Error('Could not load the payment window. Check your connection.'));
      document.head.appendChild(s);
    });
  }

  async function payOnline(order) {
    await loadRazorpay();
    return new Promise((resolve) => {
      const rzp = new window.Razorpay({
        key: opts.razorpayKeyId, order_id: order.razorpayOrderId, amount: Math.round(order.total * 100), currency: 'INR',
        name: 'Bapi Digital', description: 'Order ' + order.orderNumber,
        prefill: { name: me.name, email: me.email, contact: me.phone || '' },
        theme: { color: getComputedStyle(document.documentElement).getPropertyValue('--primary').trim() || '#6366f1' },
        handler: async (res) => {
          try {
            await API.account.verifyPayment({ orderNumber: order.orderNumber, ...res });
            resolve(true);
          } catch (e) { showToast(e.message, 'error'); resolve(false); }
        },
        modal: { ondismiss: () => resolve(false) },
      });
      rzp.open();
    });
  }

  async function place() {
    if (!$('coTerms').checked) { showToast('Please accept the Terms and policies.', 'error'); $('coTerms').focus(); return; }
    const pay = val('pay');
    if (!pay) { showToast('Please choose a payment method.', 'error'); return; }
    const ful = val('ful');
    const body = { items: Shop.readCart().map(i => ({ productId: i.id, quantity: i.qty })), fulfilment: ful,
      paymentMethod: pay, note: $('coNote').value, acceptTerms: true, requestId: checkoutId, expectedTotal: Math.round(totals().total * 100) / 100 };
    if (ful === 'DELIVERY') {
      body.address = address();
      if (!/^\d{6}$/.test(body.address.pincode) || !body.address.line1 || !body.address.city || !body.address.state || !body.address.name) {
        showToast('Please complete the delivery address.', 'error'); return;
      }
    }
    const btn = $('placeBtn');
    btn.disabled = true;
    // Browsers allow a new window only directly after the click, not after the order was saved
    const chat = pay === 'WHATSAPP' ? window.open('', '_blank') : null;
    try {
      if (ful === 'DELIVERY' && $('aSave').checked) {
        await API.account.update({ addresses: [body.address, ...(me.addresses || []).filter(a => a.line1 !== body.address.line1 || a.pincode !== body.address.pincode)].slice(0, 5) }).catch(() => {});
      }
      const order = await API.account.placeOrder(body);
      Shop.clearCart();
      checkoutId = requestId();
      if (pay === 'ONLINE') {
        const paid = await payOnline(order);
        if (!paid) showToast('Payment not completed. You can retry from the order page within 30 minutes.', 'error');
      } else if (pay === 'WHATSAPP') {
        await Shop.openWhatsApp(V.waMessage(order), chat); // if the window was blocked, the order page has a button
      }
      location.href = `order.html?n=${encodeURIComponent(order.orderNumber)}&new=1`;
    } catch (e) {
      if (chat) chat.close();
      showToast(e.message, 'error');
      // The price or stock may have changed: show the new total before the next try
      if ((e.status === 409 || e.status === 400) && await Shop.refreshCart()) {
        if (!Shop.readCart().length) { location.replace('cart.html'); return; }
        renderSummary();
      } else if (e.status === 409) {
        opts = await API.legal.checkoutOptions().catch(() => opts);
        renderSummary();
      }
    } finally {
      btn.disabled = false;
    }
  }

  document.addEventListener('DOMContentLoaded', async () => {
    if (!Shop.readCart().length) { location.replace('cart.html'); return; }
    if (!API.account.isLoggedIn()) { $('needLogin').hidden = false; return; }
    try {
      [opts, me] = await Promise.all([API.legal.checkoutOptions(), API.account.me()]);
    } catch (e) {
      if (!API.account.isLoggedIn()) { $('needLogin').hidden = false; return; }
      showToast(e.message, 'error'); return;
    }
    if (await Shop.refreshCart() && !Shop.readCart().length) { location.replace('cart.html'); return; }
    $('checkoutLayout').hidden = false;
    $('testModeNote').hidden = !(opts.online && opts.testMode);
    renderAddress();
    renderChoices();
    document.getElementById('checkoutForm').addEventListener('change', (e) => {
      if (e.target.name === 'ful') renderPay(); else if (e.target.name === 'pay') renderSummary();
    });
    $('placeBtn').addEventListener('click', place);
  });
})();
