/**
 * Bapi Digital - Home page
 * Hero images, category chips, Featured and New arrivals. Cards come from common.js (Shop).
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
      renderHeroArt();
      renderFeatured();
      renderRecent();
    } catch (err) {
      console.error('Init error:', err);
      featuredGrid.innerHTML = `<div class="empty-state"><div class="empty-icon">⚠️</div>
        <h3>We couldn't load products</h3><p>Please refresh the page in a moment.</p></div>`;
      document.getElementById('recentSection').hidden = true;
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

  function renderHeroArt() {
    const withImages = allProducts.filter(p => p.images && p.images.length).slice(0, 4);
    const art = document.getElementById('heroArt');
    if (!art || withImages.length < 2) { if (art) art.style.display = 'none'; return; }
    art.innerHTML = withImages.map(p => `<img src="${safeImageUrl(p.images[0])}" alt="">`).join('');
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
