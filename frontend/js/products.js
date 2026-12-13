/**
 * Bapi Digital - Shop page: search, category/price/availability filters, sorting, pagination.
 * All state lives in the URL (?q=&category=&min=&max=&stock=1&sale=1&sort=&page=) so it can be shared.
 */
(function () {
  const PAGE_SIZE = 12;
  let allProducts = [];
  const $ = (id) => document.getElementById(id);
  const grid = $('productsGrid');
  const search = $('mainSearch');

  const params = new URLSearchParams(location.search);
  const state = {
    q: params.get('q') || '',
    categories: params.getAll('category'),
    min: params.get('min') || '',
    max: params.get('max') || '',
    stock: params.get('stock') === '1',
    sale: params.get('sale') === '1',
    sort: params.get('sort') || 'newest',
    page: Math.max(1, parseInt(params.get('page'), 10) || 1),
  };

  function syncUrl() {
    const p = new URLSearchParams();
    if (state.q) p.set('q', state.q);
    state.categories.forEach(c => p.append('category', c));
    if (state.min) p.set('min', state.min);
    if (state.max) p.set('max', state.max);
    if (state.stock) p.set('stock', '1');
    if (state.sale) p.set('sale', '1');
    if (state.sort !== 'newest') p.set('sort', state.sort);
    if (state.page > 1) p.set('page', state.page);
    history.replaceState(null, '', `${location.pathname}${p.toString() ? '?' + p : ''}`);
  }

  function filtered() {
    const q = state.q.trim().toLowerCase();
    const min = parseFloat(state.min), max = parseFloat(state.max);
    let list = allProducts.filter(p => {
      const price = Shop.effectivePrice(p);
      if (q && ![p.name, p.description, p.category].some(v => (v || '').toLowerCase().includes(q))) return false;
      if (state.categories.length && !state.categories.includes(p.category)) return false;
      if (!isNaN(min) && price < min) return false;
      if (!isNaN(max) && price > max) return false;
      if (state.stock && Shop.stockState(p) === 'out') return false;
      if (state.sale && !Shop.onSale(p)) return false;
      return true;
    });
    const by = {
      'price-asc': (a, b) => Shop.effectivePrice(a) - Shop.effectivePrice(b),
      'price-desc': (a, b) => Shop.effectivePrice(b) - Shop.effectivePrice(a),
      'name': (a, b) => (a.name || '').localeCompare(b.name || ''),
    }[state.sort];
    if (by) list = [...list].sort(by); // "newest" keeps the API order
    return list;
  }

  function render() {
    const list = filtered();
    const pages = Math.max(1, Math.ceil(list.length / PAGE_SIZE));
    state.page = Math.min(state.page, pages);
    const start = (state.page - 1) * PAGE_SIZE;
    Shop.renderProductGrid(list.slice(start, start + PAGE_SIZE), grid);
    $('resultCount').textContent = list.length
      ? `Showing ${start + 1}–${Math.min(start + PAGE_SIZE, list.length)} of ${list.length} product${list.length === 1 ? '' : 's'}`
      : '0 products';
    $('shopTitle').textContent = state.q ? `Results for “${state.q}”`
      : state.categories.length === 1 ? state.categories[0] : 'All products';
    renderPagination(pages);
    syncUrl();
  }

  function renderPagination(pages) {
    const nav = $('pagination');
    if (pages <= 1) { nav.innerHTML = ''; return; }
    let html = `<button data-page="${state.page - 1}" ${state.page === 1 ? 'disabled' : ''} aria-label="Previous page">‹</button>`;
    for (let i = 1; i <= pages; i++) {
      html += `<button data-page="${i}" class="${i === state.page ? 'active' : ''}" ${i === state.page ? 'aria-current="page"' : ''}>${i}</button>`;
    }
    html += `<button data-page="${state.page + 1}" ${state.page === pages ? 'disabled' : ''} aria-label="Next page">›</button>`;
    nav.innerHTML = html;
  }

  function update(changes) {
    Object.assign(state, changes, changes.page ? {} : { page: 1 });
    render();
  }

  async function loadCategoryFilters() {
    try {
      const cats = await API.getCategories();
      $('categoryFilters').innerHTML = cats.length ? cats.map(c => `
        <label class="filter-option"><input type="checkbox" value="${escapeHtml(c.name)}"
          ${state.categories.includes(c.name) ? 'checked' : ''}> ${escapeHtml(c.icon || '📦')} ${escapeHtml(c.name)}</label>`).join('')
        : '<span class="result-count">No categories yet</span>';
    } catch (e) {
      $('categoryFilters').innerHTML = '<span class="result-count">Unavailable</span>';
    }
  }

  function bindControls() {
    // Fill controls from the URL state
    if (search) search.value = state.q;
    $('minPrice').value = state.min;
    $('maxPrice').value = state.max;
    $('inStockOnly').checked = state.stock;
    $('onSaleOnly').checked = state.sale;
    $('sortSelect').value = state.sort;

    // Header search filters live on this page instead of reloading it
    if (search) {
      search.form.addEventListener('submit', (e) => { e.preventDefault(); update({ q: search.value.trim() }); });
      let t;
      search.addEventListener('input', () => { clearTimeout(t); t = setTimeout(() => update({ q: search.value.trim() }), 250); });
    }
    $('categoryFilters').addEventListener('change', () => {
      update({ categories: [...document.querySelectorAll('#categoryFilters input:checked')].map(i => i.value) });
    });
    let pt;
    ['minPrice', 'maxPrice'].forEach(id => $(id).addEventListener('input', () => {
      clearTimeout(pt);
      pt = setTimeout(() => update({ min: $('minPrice').value, max: $('maxPrice').value }), 400);
    }));
    $('inStockOnly').addEventListener('change', e => update({ stock: e.target.checked }));
    $('onSaleOnly').addEventListener('change', e => update({ sale: e.target.checked }));
    $('sortSelect').addEventListener('change', e => update({ sort: e.target.value }));
    $('pagination').addEventListener('click', e => {
      const b = e.target.closest('button[data-page]');
      if (!b || b.disabled) return;
      update({ page: parseInt(b.dataset.page, 10) });
      window.scrollTo({ top: 0, behavior: 'smooth' });
    });
    $('clearFilters').addEventListener('click', () => {
      document.querySelectorAll('#filters input').forEach(i => { if (i.type === 'checkbox') i.checked = false; else i.value = ''; });
      if (search) search.value = '';
      update({ q: '', categories: [], min: '', max: '', stock: false, sale: false });
    });
    $('filtersToggle').addEventListener('click', e => {
      const open = $('filters').classList.toggle('open');
      e.currentTarget.setAttribute('aria-expanded', String(open));
    });
  }

  async function init() {
    grid.innerHTML = createSkeletonCards(8);
    bindControls();
    await loadCategoryFilters();
    try {
      allProducts = await API.getProducts();
      render();
    } catch (err) {
      console.error('Init error:', err);
      grid.innerHTML = `<div class="empty-state"><div class="empty-icon">⚠️</div>
        <h3>We couldn't load products</h3><p>Please refresh the page in a moment.</p></div>`;
    }
  }

  init();
})();
