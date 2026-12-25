/**
 * Bapi Digital - Common storefront logic
 * Theme, header/menu, cart + wishlist storage, product cards, WhatsApp, site settings.
 * Loaded on every storefront page after api.js.
 */
(function () {
  // --- Theme (applied immediately to avoid a flash of the wrong theme) ---
  const savedTheme = localStorage.getItem('bapi_theme') || 'light';
  document.documentElement.setAttribute('data-theme', savedTheme);

  function initTheme() {
    const toggle = document.getElementById('themeToggle');
    if (!toggle) return;
    toggle.addEventListener('click', () => {
      const next = document.documentElement.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
      document.documentElement.setAttribute('data-theme', next);
      localStorage.setItem('bapi_theme', next);
    });
  }

  // --- Mobile menu ---
  function initNavigation() {
    const toggle = document.getElementById('navToggle');
    const nav = document.getElementById('navLinks');
    if (!toggle || !nav) return;
    toggle.addEventListener('click', () => {
      const open = nav.classList.toggle('open');
      toggle.setAttribute('aria-expanded', String(open));
      toggle.classList.toggle('is-open', open);
    });
  }

  // --- Footer ---
  function initFooter() {
    const year = document.getElementById('footerYear');
    if (year) year.textContent = new Date().getFullYear();
  }

  // --- Cart storage (localStorage is the single source of truth) ---
  const CART_KEY = 'bapi_cart';
  const WISH_KEY = 'bapi_wishlist';
  const MAX_IMG = 200000; // don't copy huge base64 images into localStorage

  function readJson(key) {
    try { const v = JSON.parse(localStorage.getItem(key)); return Array.isArray(v) ? v : []; }
    catch (e) { return []; }
  }

  function readCart() {
    return readJson(CART_KEY).filter(i => i && i.id).map(i => ({
      id: i.id,
      name: i.name,
      price: Number(i.price) || 0,
      image: i.image || null,
      stock: Number.isInteger(i.stock) ? i.stock : null,
      qty: Math.max(1, parseInt(i.qty, 10) || 1),
    }));
  }

  function writeCart(cart) {
    try {
      localStorage.setItem(CART_KEY, JSON.stringify(cart));
      updateBadges();
      return true;
    } catch (e) {
      showToast('Cart storage is full. Please remove some items.', 'error');
      return false;
    }
  }

  const MAX_QTY = 20; // the server accepts at most 20 of one item per order
  function maxQty(item) { return item.stock == null ? MAX_QTY : Math.min(MAX_QTY, item.stock); }

  function addToCart(product, qty = 1, { openBag: open = false } = {}) {
    if (product.stock === 0) { showToast('Sorry, this item is out of stock.', 'error'); return false; }
    const cart = readCart();
    let line = cart.find(i => i.id === product.id);
    if (!line) {
      const img = Array.isArray(product.images) ? product.images[0] : null;
      line = { id: product.id, name: product.name, price: 0, image: img && img.length <= MAX_IMG ? img : null, stock: null, qty: 0 };
      cart.push(line);
    }
    // Always refresh price/stock from the latest product data
    line.price = effectivePrice(product);
    line.stock = Number.isInteger(product.stock) ? product.stock : null;
    const before = line.qty;
    const wanted = before + qty;
    line.qty = Math.min(wanted, maxQty(line));
    if (!writeCart(cart)) return false;
    if (line.qty === before) { showToast(line.qty >= MAX_QTY ? `You can order up to ${MAX_QTY} of one item.` : `You already have all ${line.qty} available in your cart.`, 'warning'); return false; }
    if (line.qty < wanted) showToast(`${line.qty >= MAX_QTY ? `You can order up to ${MAX_QTY} of one item` : `Only ${line.qty} available`} — added ${line.qty - before} to cart.`, 'warning');
    else if (!open) showToast(`Added ${product.name} to cart`);
    if (open) openBag();
    return true;
  }

  function setCartQty(id, qty) {
    const cart = readCart();
    const line = cart.find(i => i.id === id);
    if (!line) return;
    line.qty = Math.max(1, Math.min(parseInt(qty, 10) || 1, maxQty(line)));
    writeCart(cart);
  }

  function removeFromCart(id) { writeCart(readCart().filter(i => i.id !== id)); }
  function clearCart() { writeCart([]); }
  function cartCount(cart = readCart()) { return cart.reduce((n, i) => n + i.qty, 0); }
  function cartTotal(cart = readCart()) { return cart.reduce((s, i) => s + i.price * i.qty, 0); }

  /** Prices and stock may have changed since items were added. Updates the cart and says if anything changed. */
  async function refreshCart() {
    const cart = readCart();
    let changed = false;
    await Promise.all(cart.map(async item => {
      try {
        const p = await API.getProduct(item.id);
        const price = effectivePrice(p);
        const stock = Number.isInteger(p.stock) ? p.stock : null;
        if (price !== item.price || stock !== item.stock || item.qty > MAX_QTY) { item.price = price; item.stock = stock; changed = true; }
      } catch (e) {
        if (e.status === 404) { item.removed = true; changed = true; }
      }
    }));
    if (!changed) return false;
    const kept = cart.filter(i => !i.removed && i.stock !== 0).map(i => ({ ...i, qty: Math.min(i.qty, maxQty(i)) }));
    if (kept.length < cart.length) showToast('Some items are no longer available and were removed.', 'warning');
    writeCart(kept);
    return true;
  }

  // --- Wishlist ---
  function readWishlist() { return readJson(WISH_KEY).filter(x => typeof x === 'string'); }
  function toggleWishlist(id) {
    let list = readWishlist();
    const on = !list.includes(id);
    list = on ? [...list, id] : list.filter(x => x !== id);
    localStorage.setItem(WISH_KEY, JSON.stringify(list));
    updateBadges();
    return on;
  }

  function updateBadges() {
    const c = document.getElementById('cartCount');
    if (c) c.textContent = cartCount();
    const w = document.getElementById('wishlistCount');
    if (w) { const n = readWishlist().length; w.textContent = n; w.hidden = n === 0; }
  }

  // --- Pricing helpers ---
  function onSale(p) { return p.salePrice != null && p.salePrice > 0 && p.salePrice < p.price; }
  function effectivePrice(p) { return onSale(p) ? p.salePrice : p.price; }
  function priceHtml(p) {
    if (!onSale(p)) return `<span class="price-now">${formatPrice(p.price)}</span>`;
    const off = Math.round((1 - p.salePrice / p.price) * 100);
    return `<span class="price-now">${formatPrice(p.salePrice)}</span>
            <span class="price-was">${formatPrice(p.price)}</span>
            <span class="price-off">${off}% off</span>`;
  }
  function stockState(p) {
    if (p.stock == null) return 'in';
    if (p.stock <= 0) return 'out';
    return p.stock <= 5 ? 'low' : 'in';
  }

  const CHAT_ICON = '<svg class="icon" viewBox="0 0 24 24" aria-hidden="true"><path d="M4 20l1.3-4A8 8 0 1 1 8.5 19L4 20Z"/></svg>';

  // --- Bag drawer: slides in after "Add to cart"; the full cart page stays at cart.html ---
  let bag = null;
  function renderBag() {
    const cart = readCart();
    bag.querySelector('.bag-items').innerHTML = cart.length ? cart.map(i => `
      <div class="bag-item" data-id="${escapeHtml(i.id)}">
        <img src="${i.image ? safeImageUrl(i.image) : escapeHtml(getPlaceholderImage())}" alt="">
        <div>
          <a href="${escapeHtml(`product.html?id=${encodeURIComponent(i.id)}`)}">${escapeHtml(i.name)}</a>
          <div class="bag-price">${formatPrice(i.price)}</div>
          <div class="bag-row">
            <div class="bag-qty">
              <button type="button" data-step="-1" aria-label="Decrease quantity of ${escapeHtml(i.name)}">−</button>
              <span>${i.qty}</span>
              <button type="button" data-step="1" aria-label="Increase quantity of ${escapeHtml(i.name)}">+</button>
            </div>
            <button type="button" class="bag-remove" data-remove aria-label="Remove ${escapeHtml(i.name)}">Remove</button>
          </div>
        </div>
      </div>`).join('') : '<p class="bag-empty">Your cart is empty</p>';
    bag.querySelector('.bag-foot').hidden = !cart.length;
    bag.querySelector('#bagTotal').textContent = formatPrice(cartTotal(cart));
  }
  function openBag() {
    if (!bag) {
      bag = document.createElement('dialog');
      bag.className = 'bag';
      bag.setAttribute('aria-labelledby', 'bagTitle');
      bag.innerHTML = `
        <div class="bag-head"><h2 id="bagTitle">Your cart</h2>
          <button type="button" class="bag-close" data-close aria-label="Close cart">×</button></div>
        <div class="bag-items"></div>
        <div class="bag-foot">
          <div class="bag-row"><span>Subtotal</span><span id="bagTotal"></span></div>
          <a class="btn btn-primary btn-lg" href="checkout.html">Checkout →</a>
          <a class="btn btn-outline" href="cart.html">View cart</a>
        </div>`;
      bag.addEventListener('click', (e) => {
        if (e.target === bag && e.clientX < bag.getBoundingClientRect().left || e.target.closest('[data-close]')) { bag.close(); return; }
        const id = e.target.closest('.bag-item')?.dataset.id;
        if (!id) return;
        const step = e.target.closest('[data-step]');
        if (step) {
          const line = readCart().find(i => i.id === id);
          if (line) setCartQty(id, line.qty + Number(step.dataset.step));
        } else if (e.target.closest('[data-remove]')) removeFromCart(id);
        else return;
        const pressed = step?.dataset.step;
        renderBag();
        // Re-rendering drops keyboard focus; put it back where the shopper was
        const row = [...bag.querySelectorAll('.bag-item')].find(r => r.dataset.id === id);
        (row && pressed ? row.querySelector(`[data-step="${pressed}"]`) : bag.querySelector('[data-close]')).focus();
      });
      document.body.appendChild(bag);
    }
    renderBag();
    if (!bag.open) bag.showModal();
  }

  // --- Product cards (home, shop, wishlist) ---
  const productRegistry = new Map();

  function productCardHtml(p, wishlist) {
    productRegistry.set(p.id, p);
    const id = escapeHtml(p.id);
    const link = escapeHtml(`product.html?id=${encodeURIComponent(p.id)}`);
    const img = p.images && p.images.length ? safeImageUrl(p.images[0]) : escapeHtml(getPlaceholderImage());
    const state = stockState(p);
    const badge = state === 'out' ? '<span class="card-badge out">Out of stock</span>'
      : onSale(p) ? '<span class="card-badge">Sale</span>'
      : state === 'low' ? `<span class="card-badge low">Only ${p.stock} left</span>` : '';
    const wished = wishlist.includes(p.id);
    return `
      <article class="product-card">
        ${badge}
        <button class="wishlist-btn ${wished ? 'active' : ''}" data-action="wishlist" data-id="${id}"
                aria-label="${wished ? 'Remove from' : 'Add to'} wishlist" aria-pressed="${wished}">${wished ? '♥' : '♡'}</button>
        <a class="img-container" href="${link}" tabindex="-1">
          <img src="${img}" alt="${escapeHtml(p.name)}" loading="lazy" decoding="async">
        </a>
        <a class="product-info" href="${link}">
          <span class="product-category">${escapeHtml(p.category || '')}</span>
          <span class="product-name">${escapeHtml(p.name)}</span>
          <span class="price-row">${priceHtml(p)}</span>
        </a>
        <div class="product-actions">
          <button class="btn-cart" data-action="cart" data-id="${id}" ${state === 'out' ? 'disabled' : ''}>
            ${state === 'out' ? 'Out of stock' : 'Add to cart'}</button>
          <button class="btn-whatsapp" data-action="whatsapp" data-id="${id}" aria-label="Ask about this on WhatsApp">${CHAT_ICON}</button>
        </div>
      </article>`;
  }

  function renderProductGrid(products, grid, emptyHtml) {
    if (!grid) return;
    if (!products || products.length === 0) {
      grid.innerHTML = emptyHtml || `<div class="empty-state"><div class="empty-icon">🔍</div>
        <h3>No products found</h3><p>Try a different search or clear the filters.</p></div>`;
      return;
    }
    const wishlist = readWishlist();
    grid.innerHTML = products.map(p => productCardHtml(p, wishlist)).join('');
  }

  // --- WhatsApp ---
  let cachedWhatsApp = null;
  function getShopWhatsApp() {
    if (!cachedWhatsApp) {
      cachedWhatsApp = API.getWhatsAppNumber()
        .then(n => {
          const digits = String(n || '').replace(/\D/g, '');
          if (!digits) throw new Error('WhatsApp ordering is not set up yet. Please contact the store directly.');
          return digits;
        })
        .catch(err => { cachedWhatsApp = null; throw err; });
    }
    return cachedWhatsApp;
  }

  /** `win` is a window the caller already opened (null when the browser blocked it). */
  async function openWhatsApp(message, win) {
    const given = win !== undefined;
    // Open the window synchronously (inside the click) so pop-up blockers allow it
    if (!given) win = window.open('', '_blank');
    try {
      const number = await getShopWhatsApp();
      const url = `https://wa.me/${number}?text=${encodeURIComponent(message)}`;
      if (win) win.location.href = url; else if (!given) window.location.href = url;
      return true;
    } catch (err) {
      if (win) win.close();
      showToast(err.message || 'Error connecting to WhatsApp', 'error');
      return false;
    }
  }

  async function initFloatingWhatsApp() {
    if (location.pathname.includes('/admin/')) return; // customer-facing only
    try {
      const number = await getShopWhatsApp();
      const a = document.createElement('a');
      a.href = `https://wa.me/${number}?text=${encodeURIComponent('Hello Bapi Digital, I have a question.')}`;
      a.className = 'whatsapp-float';
      a.target = '_blank';
      a.rel = 'noopener';
      a.setAttribute('aria-label', 'Chat with us on WhatsApp');
      a.innerHTML = CHAT_ICON;
      document.body.appendChild(a);
      const contact = document.getElementById('footerContact');
      if (contact) contact.textContent = `WhatsApp: +${number}`;
    } catch (err) {
      console.info('WhatsApp button hidden:', err.message); // expected until a number is set
    }
  }

  // One delegated handler for every product card button
  document.addEventListener('click', (e) => {
    const btn = e.target.closest('[data-action][data-id]');
    if (!btn) return;
    const product = productRegistry.get(btn.dataset.id);
    if (!product) return;
    const action = btn.dataset.action;
    if (action === 'cart') {
      addToCart(product, 1, { openBag: true });
    } else if (action === 'wishlist') {
      const on = toggleWishlist(product.id);
      btn.classList.toggle('active', on);
      btn.textContent = on ? '♥' : '♡';
      btn.setAttribute('aria-pressed', String(on));
      btn.setAttribute('aria-label', `${on ? 'Remove from' : 'Add to'} wishlist`);
      document.dispatchEvent(new CustomEvent('wishlist:change', { detail: { id: product.id, on } }));
    } else if (action === 'whatsapp') {
      openWhatsApp(`Hi, I'm interested in "${product.name}" (${formatPrice(effectivePrice(product))}). Is it available?\n${location.origin}/product.html?id=${product.id}`);
    }
  });

  window.addEventListener('storage', (e) => { if (e.key === CART_KEY || e.key === WISH_KEY) updateBadges(); });

  // --- Business identity (from the admin "Business & Legal" page), cached for 10 minutes ---
  let businessPromise = null;
  function getBusiness() {
    if (businessPromise) return businessPromise;
    try {
      const c = JSON.parse(sessionStorage.getItem('bapi_business') || 'null');
      if (c && Date.now() - c.at < 600000) return (businessPromise = Promise.resolve(c.data));
    } catch (e) { /* ignore */ }
    businessPromise = API.legal.business().then(d => {
      sessionStorage.setItem('bapi_business', JSON.stringify({ at: Date.now(), data: d }));
      return d;
    }).catch(() => ({}));
    return businessPromise;
  }

  async function initBusinessFooter() {
    const el = document.getElementById('footerBusiness');
    if (!el) return;
    const b = await getBusiness();
    const lines = [];
    if (b.legalName) lines.push(`<strong>${escapeHtml(b.legalName)}</strong>`);
    if (b.registeredAddress) lines.push(escapeHtml(b.registeredAddress));
    if (b.gstin) lines.push('GSTIN: ' + escapeHtml(b.gstin));
    if (b.email) lines.push(`<a href="mailto:${escapeHtml(b.email)}">${escapeHtml(b.email)}</a>`);
    if (b.phone) lines.push(`<a href="tel:${escapeHtml(b.phone)}">${escapeHtml(b.phone)}</a>`);
    if (b.grievanceOfficerName) lines.push(`Grievance officer: <a href="grievance.html">${escapeHtml(b.grievanceOfficerName)}</a>`);
    el.innerHTML = lines.join('<br>');
  }

  /**
   * Visitor count. The browser keeps only the date it was last counted, and sends two yes/no answers:
   * no IP address, cookie or id is stored. Staff looking at the store and automated browsers are not counted.
   */
  async function countVisit() {
    const bar = document.querySelector('.footer-bottom');
    if (!bar || location.pathname.includes('/admin/')) return;
    const today = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
    const last = localStorage.getItem('bapi_visit');
    const count = !API.isLoggedIn() && !navigator.webdriver;
    try {
      const { total } = await API.visit({ count, firstToday: last !== today, firstEver: !last });
      if (count) localStorage.setItem('bapi_visit', today);
      if (total == null) return;
      const el = document.createElement('span');
      el.className = 'visitor-count';
      el.textContent = `${total.toLocaleString('en-IN')} ${total === 1 ? 'visitor' : 'visitors'}`;
      bar.append(el);
    } catch (e) { /* the number is optional */ }
  }

  /** The Google map loads only when someone asks for it, so Google gets nothing before that. */
  function initMap() {
    const btn = document.getElementById('showMap');
    if (!btn) return;
    btn.addEventListener('click', () => {
      const f = document.createElement('iframe');
      f.title = 'Bapi Digital location on Google Maps';
      f.src = btn.dataset.src;
      f.allowFullscreen = true;
      btn.closest('.map-frame').replaceChildren(f);
    });
  }

  /** Marks the account icon when a shopper is signed in. */
  function initAccountBadge() {
    const btn = document.getElementById('accountBtn');
    if (btn && API.account.isLoggedIn()) {
      btn.classList.add('signed-in');
      btn.setAttribute('aria-label', 'My account (signed in)');
    }
  }

  window.Shop = {
    renderProductGrid, productCardHtml, priceHtml, onSale, effectivePrice, stockState,
    getWhatsAppNumber: getShopWhatsApp, openWhatsApp,
    addToCart, refreshCart, MAX_QTY, openBag, registerProduct: (p) => productRegistry.set(p.id, p), setCartQty, removeFromCart, clearCart, readCart, cartCount, cartTotal,
    readWishlist, toggleWishlist, updateBadges, getBusiness,
  };

  // --- Global Settings ---
  async function applyGlobalSettings() {
    try {
      const settings = await API.getSiteSettings();
      if (!settings) return;

      const root = document.documentElement;
      
      // Saving any setting in the admin also stores the colour pickers, so a shop that never chose
      // colours has the original defaults saved. Those must not override the current theme.
      const OLD_DEFAULTS = { colorPrimary: '#6366f1', colorBgPrimary: '#fcfcfd', colorTextPrimary: '#1e293b', colorBgDark: '#0f172a', colorTextDark: '#f1f5f9' };
      const keys = Object.keys(OLD_DEFAULTS);
      if (keys.every(k => !settings[k] || settings[k].toLowerCase() === OLD_DEFAULTS[k])) keys.forEach(k => { settings[k] = null; });

      // Apply Colors
      if (settings.colorPrimary) root.style.setProperty('--dynamic-primary', settings.colorPrimary);
      if (settings.colorBgPrimary) root.style.setProperty('--dynamic-bg-main', settings.colorBgPrimary);
      if (settings.colorTextPrimary) root.style.setProperty('--dynamic-text-main', settings.colorTextPrimary);
      if (settings.colorBgDark) root.style.setProperty('--dynamic-bg-dark', settings.colorBgDark);
      if (settings.colorTextDark) root.style.setProperty('--dynamic-text-dark', settings.colorTextDark);
      
      // Apply Logo
      if (settings.logoUrl) {
        document.querySelectorAll('.logo-icon').forEach(img => {
          if (img.tagName === 'IMG') {
            img.src = settings.logoUrl;
          } else {
            // For any remaining spans, replace with img
            const logoImg = document.createElement('img');
            logoImg.src = settings.logoUrl;
            logoImg.className = 'logo-icon';
            img.parentNode.replaceChild(logoImg, img);
          }
        });
      }
      
      // Admin saves keys prefixed with "site" (see admin.js saveSettings); accept old keys too
      const pick = (key) => settings['site' + key.charAt(0).toUpperCase() + key.slice(1)] || settings[key];
      const highlightBrand = (text, cls) =>
        escapeHtml(text).split('Bapi Digital').join(`<span class="${cls}">Bapi Digital</span>`);

      // Apply Hero Content (only if it exists on the current page)
      const heroTitle = pick('heroTitle');
      const heroH1 = document.querySelector('.store-hero h1, .hero h1');
      if (heroTitle && heroH1) heroH1.innerHTML = highlightBrand(heroTitle, 'gradient-text');
      const heroDesc = pick('heroDesc');
      const heroP = document.querySelector('.store-hero p, .hero p');
      if (heroDesc && heroP) heroP.textContent = heroDesc;

      // Apply About Page Content
      const aboutTitle = pick('aboutTitle');
      const aboutH1 = document.getElementById('aboutTitle');
      if (aboutTitle && aboutH1) aboutH1.innerHTML = highlightBrand(aboutTitle, 'highlight');
      const aboutDesc = pick('aboutDesc');
      const aboutP = document.getElementById('aboutDesc');
      if (aboutDesc && aboutP) aboutP.textContent = aboutDesc;

      // Policy pages ship with full default text. A versioned policy published in the admin
      // ("Business & Legal") wins; the older free-text site setting is the fallback.
      const policyContent = document.getElementById('policyContent');
      if (policyContent) {
        const path = window.location.pathname;
        const type = path.includes('privacy') ? 'PRIVACY' : path.includes('terms') ? 'TERMS' : path.includes('shipping') ? 'SHIPPING' : null;
        const custom = type === 'PRIVACY' ? pick('privacyPolicy') : type === 'TERMS' ? pick('termsOfService') : type === 'SHIPPING' ? pick('shippingPolicy') : '';
        const published = type ? await API.legal.policy(type).catch(() => null) : null;
        if (published && published.content) {
          policyContent.style.whiteSpace = 'pre-line';
          policyContent.textContent = published.content.replace(/^##\s+/gm, '');
          const note = document.createElement('p');
          note.className = 'muted';
          note.textContent = `Version ${published.version}, effective ${new Date(published.effectiveFrom).toLocaleDateString('en-IN', { dateStyle: 'long' })}`;
          policyContent.before(note);
        } else if (custom && custom.trim()) {
          policyContent.style.whiteSpace = 'pre-line';
          policyContent.textContent = custom;
        }
      }
    } catch (err) {
      console.error('Error applying global settings:', err);
    }
  }

  // --- Initial setup ---
  document.addEventListener('DOMContentLoaded', () => {
    initTheme();
    initNavigation();
    initFooter();
    initBusinessFooter();
    initAccountBadge();
    initMap();
    countVisit();
    updateBadges();
    initFloatingWhatsApp();
    applyGlobalSettings();
  });
})();
