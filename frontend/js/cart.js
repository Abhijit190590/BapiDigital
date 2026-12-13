/**
 * Bapi Digital - Cart page (checkout is on checkout.html)
 */
(function () {
  const $ = (id) => document.getElementById(id);

  function render() {
    const cart = Shop.readCart();
    $('cartEmpty').hidden = cart.length > 0;
    $('cartLayout').hidden = cart.length === 0;
    if (!cart.length) return;

    $('cartLines').innerHTML = cart.map(item => {
      const link = escapeHtml(`product.html?id=${encodeURIComponent(item.id)}`);
      const max = item.stock == null ? 99 : Math.min(99, item.stock);
      return `
        <div class="cart-line" data-id="${escapeHtml(item.id)}">
          <a href="${link}"><img src="${item.image ? safeImageUrl(item.image) : escapeHtml(getPlaceholderImage())}" alt="${escapeHtml(item.name)}"></a>
          <div>
            <a class="cart-line-name" href="${link}">${escapeHtml(item.name)}</a>
            <div class="cart-line-unit">${formatPrice(item.price)} each${item.stock != null && item.stock <= 5 ? ` · only ${item.stock} left` : ''}</div>
            <div class="cart-line-controls">
              <div class="qty">
                <button type="button" data-step="-1" aria-label="Decrease quantity">−</button>
                <input type="number" min="1" max="${max}" value="${item.qty}" aria-label="Quantity for ${escapeHtml(item.name)}">
                <button type="button" data-step="1" aria-label="Increase quantity">+</button>
              </div>
              <button type="button" class="link-btn" data-remove>Remove</button>
            </div>
          </div>
          <div class="cart-line-total">${formatPrice(item.price * item.qty)}</div>
        </div>`;
    }).join('');

    $('sumCount').textContent = Shop.cartCount(cart);
    $('sumSubtotal').textContent = formatPrice(Shop.cartTotal(cart));
    $('sumTotal').textContent = formatPrice(Shop.cartTotal(cart));
  }

  // Prices/stock may have changed since items were added: refresh from the server
  async function refreshFromServer() {
    const cart = Shop.readCart();
    if (!cart.length) return;
    let changed = false;
    await Promise.all(cart.map(async item => {
      try {
        const p = await API.getProduct(item.id);
        const price = Shop.effectivePrice(p);
        const stock = Number.isInteger(p.stock) ? p.stock : null;
        if (price !== item.price || stock !== item.stock) { item.price = price; item.stock = stock; changed = true; }
      } catch (e) {
        if (/404|not found/i.test(e.message)) { item.removed = true; changed = true; }
      }
    }));
    if (!changed) return;
    const kept = cart.filter(i => !i.removed && i.stock !== 0)
      .map(i => ({ ...i, qty: i.stock == null ? i.qty : Math.min(i.qty, i.stock) }));
    if (kept.length < cart.length) showToast('Some items are no longer available and were removed.', 'warning');
    localStorage.setItem('bapi_cart', JSON.stringify(kept));
    Shop.updateBadges();
    render();
  }

  function bindLines() {
    $('cartLines').addEventListener('click', e => {
      const line = e.target.closest('.cart-line');
      if (!line) return;
      const id = line.dataset.id;
      if (e.target.closest('[data-remove]')) { Shop.removeFromCart(id); render(); return; }
      const step = e.target.closest('[data-step]');
      if (step) {
        const input = line.querySelector('input');
        Shop.setCartQty(id, (parseInt(input.value, 10) || 1) + Number(step.dataset.step));
        render();
      }
    });
    $('cartLines').addEventListener('change', e => {
      const line = e.target.closest('.cart-line');
      if (line && e.target.matches('input')) { Shop.setCartQty(line.dataset.id, e.target.value); render(); }
    });
    $('clearCart').addEventListener('click', () => {
      if (confirm('Remove all items from your cart?')) { Shop.clearCart(); render(); }
    });
  }

  render();
  bindLines();
  refreshFromServer();
})();
