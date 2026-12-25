/**
 * Bapi Digital - Product detail page
 * Gallery + zoom, sale price, stock, quantity, cart, WhatsApp, related products, SEO tags.
 */
(function () {
  /** Mandatory product information (seller, origin, manufacturer, returns). Blank fields are skipped. */
  async function renderDisclosures(p) {
    const box = document.getElementById('detailDisclosures');
    if (!box) return;
    const b = await Shop.getBusiness();
    const rows = [
      ['Sold by', b.legalName || 'Bapi Digital'], ['Brand', p.brand], ['Manufacturer / importer', p.manufacturer],
      ['Country of origin', p.countryOfOrigin], ['Specifications', p.specifications], ['Warranty', p.warranty],
      ['Returns', p.returnable === false ? 'Not returnable (custom / personalised item)'
        : `Returnable within ${b.returnWindowDays ?? 7} days of delivery — see the Returns policy`],
      ['Price', 'Inclusive of all taxes'],
    ].filter(r => r[1]);
    box.innerHTML = rows.map(([k, v]) => `<dt>${escapeHtml(k)}</dt><dd>${escapeHtml(v)}</dd>`).join('');
  }

  const $ = (id) => document.getElementById(id);
  const productId = new URLSearchParams(location.search).get('id');
  let product = null;
  let images = [];

  function showError() {
    $('loadingState').hidden = true;
    $('errorState').hidden = false;
    document.title = 'Product not found — Bapi Digital';
  }

  function fill(p) {
    const catLink = `products.html?category=${encodeURIComponent(p.category || '')}`;
    document.title = `${p.name} — Bapi Digital`;
    $('breadcrumbCategory').textContent = p.category || 'Products';
    $('breadcrumbCategory').href = catLink;
    $('breadcrumbName').textContent = p.name;
    $('detailCategory').textContent = p.category || '';
    $('detailCategory').href = catLink;
    $('detailName').textContent = p.name;
    $('detailPrice').innerHTML = Shop.priceHtml(p);
    $('detailDesc').textContent = p.description || 'No description available.';
    renderDisclosures(p);
    $('metaCategory').textContent = p.category || '—';
    $('metaDate').textContent = p.createdAt
      ? new Date(p.createdAt).toLocaleDateString('en-IN', { day: 'numeric', month: 'long', year: 'numeric' }) : '—';

    const state = Shop.stockState(p);
    const stock = $('detailStock');
    stock.className = `pdp-stock ${state}`;
    stock.textContent = state === 'out' ? 'Out of stock' : state === 'low' ? `Only ${p.stock} left in stock` : 'In stock';
    if (state === 'out') {
      $('addToCartBtn').disabled = true;
      $('addToCartBtn').textContent = 'Out of stock';
      $('qtyInput').disabled = true;
    }
    $('qtyInput').max = p.stock == null ? Shop.MAX_QTY : Math.max(1, Math.min(Shop.MAX_QTY, p.stock));

    images = p.images && p.images.length ? p.images : [getPlaceholderImage()];
    showImage(0);
    $('galleryThumbs').innerHTML = images.length > 1 ? images.map((img, i) =>
      `<button type="button" class="pdp-thumb ${i === 0 ? 'active' : ''}" data-index="${i}" aria-label="Image ${i + 1}">
         <img src="${safeImageUrl(img)}" alt=""></button>`).join('') : '';
  }

  function showImage(i) {
    $('mainImage').src = images[i];
    $('mainImage').alt = product ? product.name : '';
    document.querySelectorAll('.pdp-thumb').forEach(t => t.classList.toggle('active', Number(t.dataset.index) === i));
  }

  function setMeta(attr, key, value) {
    let el = document.head.querySelector(`meta[${attr}="${key}"]`);
    if (!el) { el = document.createElement('meta'); el.setAttribute(attr, key); document.head.appendChild(el); }
    el.setAttribute('content', value);
  }

  // Search-engine and social-share data for this product
  function applySeo(p) {
    const desc = (p.description || `${p.name} from Bapi Digital`).slice(0, 160);
    const url = location.href;
    const img = p.images && /^(https?:|\/api\/)/.test(p.images[0] || '') ? new URL(p.images[0], location.origin).href : null;
    setMeta('name', 'description', desc);
    setMeta('property', 'og:title', p.name);
    setMeta('property', 'og:description', desc);
    setMeta('property', 'og:type', 'product');
    setMeta('property', 'og:url', url);
    if (img) setMeta('property', 'og:image', img);
    let canon = document.head.querySelector('link[rel="canonical"]');
    if (!canon) { canon = document.createElement('link'); canon.rel = 'canonical'; document.head.appendChild(canon); }
    canon.href = `${location.origin}${location.pathname}?id=${encodeURIComponent(p.id)}`;

    const ld = {
      '@context': 'https://schema.org', '@type': 'Product', name: p.name, description: desc,
      category: p.category || undefined, image: img ? [img] : undefined,
      offers: {
        '@type': 'Offer', priceCurrency: 'INR', price: Shop.effectivePrice(p), url,
        availability: Shop.stockState(p) === 'out' ? 'https://schema.org/OutOfStock' : 'https://schema.org/InStock',
      },
    };
    const script = document.createElement('script');
    script.type = 'application/ld+json';
    script.textContent = JSON.stringify(ld).replace(/</g, '\\u003c');
    document.head.appendChild(script);
  }

  async function loadRelated(p) {
    try {
      const all = await API.getProducts();
      const same = all.filter(x => x.id !== p.id && x.category === p.category);
      const others = all.filter(x => x.id !== p.id && x.category !== p.category);
      const related = [...same, ...others].slice(0, 4);
      if (!related.length) return;
      Shop.renderProductGrid(related, $('relatedGrid'));
      $('relatedSection').hidden = false;
    } catch (e) { /* related products are optional */ }
  }

  function qty() {
    const input = $('qtyInput');
    const max = parseInt(input.max, 10) || Shop.MAX_QTY;
    const v = Math.max(1, Math.min(max, parseInt(input.value, 10) || 1));
    input.value = v;
    return v;
  }

  function bind() {
    $('galleryThumbs').addEventListener('click', e => {
      const t = e.target.closest('.pdp-thumb');
      if (t) showImage(Number(t.dataset.index));
    });
    const openZoom = () => { $('zoomImage').src = $('mainImage').src; $('zoomOverlay').classList.add('active'); };
    const closeZoom = () => $('zoomOverlay').classList.remove('active');
    $('galleryMain').addEventListener('click', openZoom);
    $('galleryMain').addEventListener('keydown', e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openZoom(); } });
    $('zoomOverlay').addEventListener('click', closeZoom);
    document.addEventListener('keydown', e => { if (e.key === 'Escape') closeZoom(); });

    $('qtyMinus').addEventListener('click', () => { $('qtyInput').value = qty() - 1; qty(); });
    $('qtyPlus').addEventListener('click', () => { $('qtyInput').value = qty() + 1; qty(); });
    $('qtyInput').addEventListener('change', qty);
    $('addToCartBtn').addEventListener('click', () => Shop.addToCart(product, qty(), { openBag: true }));
    $('buyNowBtn').addEventListener('click', () => {
      const q = qty();
      Shop.openWhatsApp(`Hi, I'd like to order:\n${product.name} × ${q} — ${formatPrice(Shop.effectivePrice(product) * q)}\n${location.href}\n\nIs it available?`);
    });
  }

  async function init() {
    if (!productId) { showError(); return; }
    try {
      product = await API.getProduct(productId);
    } catch (err) {
      showError();
      return;
    }
    $('loadingState').hidden = true;
    $('productDetail').hidden = false;
    fill(product);
    applySeo(product);
    bind();
    loadRelated(product);
  }

  init();
})();
