/** Checkout: every order is collected from the store. Pay there, or order on WhatsApp. */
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
    $('pickupInfo').textContent = [opts.pickupAddress, opts.pickupHours].filter(Boolean).join(' · ') || 'We will tell you when your order is ready to collect.';
    $('coPhone').value = me.phone || '';
    const pay = [choice('pay', 'STORE', '🏬 Pay at the store', 'Pay when you collect your order', true)];
    if (opts.whatsapp) pay.push(choice('pay', 'WHATSAPP', '💬 Order on WhatsApp', 'We confirm the order and payment with you on WhatsApp', false));
    $('payChoices').innerHTML = pay.join('');
    renderSummary();
  }

  const totals = () => { const cart = Shop.readCart(); return { cart, total: Shop.cartTotal(cart) }; };

  function renderSummary() {
    const t = totals();
    $('sumLines').innerHTML = t.cart.map(i => `<div class="summary-row"><span>${escapeHtml(i.name)} × ${i.qty}</span><span>${formatPrice(i.price * i.qty)}</span></div>`).join('');
    $('sumTotal').textContent = formatPrice(t.total);
    $('placeBtn').textContent = val('pay') === 'WHATSAPP' ? 'Place order & open WhatsApp' : 'Place order';
  }

  async function place() {
    if (!$('coTerms').checked) { showToast('Please accept the Terms and policies.', 'error'); $('coTerms').focus(); return; }
    const pay = val('pay');
    if (!pay) { showToast('Please choose a payment method.', 'error'); return; }
    const phone = $('coPhone').value.trim();
    if (!/^\+?\d{10,13}$/.test(phone.replace(/[\s-]/g, ''))) { showToast('Please enter your mobile number.', 'error'); $('coPhone').focus(); return; }
    const body = { items: Shop.readCart().map(i => ({ productId: i.id, quantity: i.qty })),
      paymentMethod: pay, note: $('coNote').value, acceptTerms: true, requestId: checkoutId, expectedTotal: Math.round(totals().total * 100) / 100 };
    const btn = $('placeBtn');
    btn.disabled = true;
    // Browsers allow a new window only directly after the click, not after the order was saved
    const chat = pay === 'WHATSAPP' ? window.open('', '_blank') : null;
    try {
      if (phone !== me.phone) me = await API.account.update({ name: me.name, phone });
      const order = await API.account.placeOrder(body);
      Shop.clearCart();
      checkoutId = requestId();
      if (pay === 'WHATSAPP') {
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
    renderChoices();
    document.getElementById('checkoutForm').addEventListener('change', (e) => {
      if (e.target.name === 'pay') renderSummary();
    });
    $('placeBtn').addEventListener('click', place);
  });
})();
