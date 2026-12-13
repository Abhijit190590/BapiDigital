/**
 * Bapi Digital - Wishlist page (ids saved in localStorage by the ♡ buttons)
 */
(function () {
  const grid = document.getElementById('wishlistGrid');
  const empty = `<div class="empty-state"><div class="empty-icon">♡</div><h3>Your wishlist is empty</h3>
    <p>Tap ♡ on any product to save it here.</p>
    <a href="products.html" class="btn btn-primary" style="margin-top:16px">Browse products</a></div>`;
  let products = [];

  function render() {
    const ids = Shop.readWishlist();
    Shop.renderProductGrid(products.filter(p => ids.includes(p.id)), grid, empty);
  }

  async function init() {
    if (!Shop.readWishlist().length) { grid.innerHTML = empty; return; }
    grid.innerHTML = createSkeletonCards(4);
    try {
      products = await API.getProducts();
      // Forget saved items that no longer exist
      const existing = new Set(products.map(p => p.id));
      const ids = Shop.readWishlist();
      if (ids.some(id => !existing.has(id))) {
        localStorage.setItem('bapi_wishlist', JSON.stringify(ids.filter(id => existing.has(id))));
        Shop.updateBadges();
      }
      render();
    } catch (err) {
      grid.innerHTML = `<div class="empty-state"><div class="empty-icon">⚠️</div><h3>We couldn't load your wishlist</h3><p>Please refresh the page.</p></div>`;
    }
  }

  // Removing an item with ♡ takes it off this page straight away
  document.addEventListener('wishlist:change', render);
  init();
})();
