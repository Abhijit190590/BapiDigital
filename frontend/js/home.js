/**
 * Bapi Digital - Home page
 * Hero gallery passage, category chips, Featured and New arrivals. Cards come from common.js (Shop).
 */
(function () {
  let allProducts = [];

  const featuredGrid = document.getElementById('featuredGrid');
  const recentGrid = document.getElementById('recentGrid');

  async function init() {
    loadContact();
    loadCategories();
    featuredGrid.innerHTML = createSkeletonCards(4);
    try {
      allProducts = await API.getProducts(); // newest first
      renderPassage(allProducts);
      renderFeatured();
      renderRecent();
    } catch (err) {
      console.error('Init error:', err);
      featuredGrid.innerHTML = `<div class="empty-state"><div class="empty-icon">⚠️</div>
        <h3>We couldn't load products</h3><p>Please refresh the page in a moment.</p></div>`;
      document.getElementById('recentSection').hidden = true;
      if (!allProducts.length) renderPassage([]); // still draw the room behind the headline
    }
  }

  async function loadContact() {
    const phone = document.getElementById('displayPhone');
    const link = document.getElementById('whatsappLink');
    try {
      const number = await Shop.getWhatsAppNumber();
      phone.textContent = '+' + number;
      link.href = `https://wa.me/${number}?text=${encodeURIComponent('Hello, I have a query regarding your products.')}`;
    } catch (e) {
      phone.textContent = 'Not available yet';
      link.hidden = true;
    }
  }

  async function loadCategories() {
    try {
      const categories = await API.getCategories();
      if (!categories.length) return;
      document.getElementById('categoryChips').innerHTML = categories.map(c =>
        `<a class="chip" href="products.html?category=${encodeURIComponent(c.name)}">${escapeHtml(c.icon || '📦')} ${escapeHtml(c.name)}</a>`
      ).join('');
      document.getElementById('categoriesSection').hidden = false;
    } catch (e) { /* categories are optional on the home page */ }
  }

  // The gallery passage in the hero (js/passage.js). Featured products hang first.
  function renderPassage(products) {
    const root = document.getElementById('passage');
    const card = document.getElementById('passageCard');
    const featuredFirst = [...products.filter(p => p.featured), ...products.filter(p => !p.featured)];
    const withImages = featuredFirst.filter(p => p.images && p.images.length && safeImageUrl(p.images[0]));
    const passage = Passage.mount(root, withImages, {
      onFocus(p) {
        card.hidden = !p;
        if (!p) return;
        const out = Shop.stockState(p) === 'out';
        card.innerHTML = `
          <span class="passage-kicker">${escapeHtml(p.category || '')}</span>
          <h2>${escapeHtml(p.name)}</h2>
          <div class="price-row">${Shop.priceHtml(p)}</div>
          <a class="btn btn-outline" href="${escapeHtml(`product.html?id=${encodeURIComponent(p.id)}`)}">View details</a>
          <button type="button" class="btn btn-primary" data-action="cart" data-id="${escapeHtml(p.id)}" ${out ? 'disabled' : ''}>${out ? 'Out of stock' : 'Add to cart'}</button>`;
        Shop.registerProduct(p);
      },
    });
    document.getElementById('passagePrev').addEventListener('click', passage.prev);
    document.getElementById('passageNext').addEventListener('click', passage.next);
  }

  // Products marked "featured" in the admin; until any are marked, show the newest 8
  function featuredProducts() {
    const flagged = allProducts.filter(p => p.featured);
    return (flagged.length ? flagged : allProducts).slice(0, 8);
  }

  function renderFeatured() {
    Shop.renderProductGrid(featuredProducts(), featuredGrid, `<div class="empty-state"><div class="empty-icon">🛍️</div>
      <h3>New products coming soon</h3><p>Check back shortly.</p></div>`);
  }

  // Newest products not already shown in Featured
  function renderRecent() {
    const shown = new Set(featuredProducts().map(p => p.id));
    const recent = allProducts.filter(p => !shown.has(p.id)).slice(0, 8);
    document.getElementById('recentSection').hidden = recent.length === 0;
    Shop.renderProductGrid(recent, recentGrid);
  }

  init();
})();
