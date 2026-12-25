/**
 * Bapi Digital - Admin Dashboard Logic
 */
(function () {
  const { icon, ask, empty, loading } = AdminUI;
  // Guard: redirect if not logged in
  if (!API.isLoggedIn()) { window.location.href = 'login.html'; return; }

  let allProducts = [];
  let uploadedImages = [];
  let currentLogo = null;
  let openedStock = null;
  let settingsLoaded = false;
  let searchTimer = null;

  // Init
  function init() {
    setupNav();
    ['colorPrimary', 'colorBgPrimary', 'colorTextPrimary', 'colorBgDark', 'colorTextDark'].forEach(id =>
      document.getElementById(id).addEventListener('input', previewColors));
  }

  function setupNav() {
    document.querySelectorAll('.sidebar-nav a').forEach(link => {
      link.addEventListener('click', (e) => {
        e.preventDefault();
        showSection(link.dataset.section);
      });
    });

    // Mobile Sidebar Toggle
    const sidebar = document.getElementById('sidebar');
    const toggle = document.getElementById('sidebarToggle');
    document.querySelector('.sidebar-brand').addEventListener('click', (e) => { e.preventDefault(); showSection('dashboard'); });
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape' && sidebar.classList.contains('open')) toggleSidebar(); });
    const overlay = document.getElementById('sidebarOverlay');

    const toggleSidebar = () => {
      const isOpen = sidebar.classList.toggle('open');
      toggle.setAttribute('aria-expanded', String(isOpen));
      if (overlay) overlay.classList.toggle('active', isOpen);
    };

    if (toggle) {
      toggle.addEventListener('click', (e) => {
        e.stopPropagation();
        toggleSidebar();
      });
    }

    if (overlay) {
      overlay.addEventListener('click', () => {
        toggleSidebar();
      });
    }
  }

  // Expose showSection globally
  window.showSection = function (section) {
    document.querySelectorAll('.admin-section').forEach(s => { s.hidden = s.id !== `sec-${section}`; });
    // The product form belongs to Products in the menu
    const menuName = section === 'addProduct' ? 'products' : section;
    document.querySelectorAll('.sidebar-nav a').forEach(a => {
      const on = a.dataset.section === menuName;
      a.classList.toggle('active', on);
      if (on) { a.setAttribute('aria-current', 'page'); document.title = `${a.firstChild.nextSibling.textContent.trim()} — Bapi Digital Admin`; }
      else a.removeAttribute('aria-current');
    });
    // Reloading the page comes back to the same section
    history.replaceState(null, '', '#' + menuName);
    window.scrollTo(0, 0);

    // Close mobile sidebar
    document.getElementById('sidebar').classList.remove('open');
    document.getElementById('sidebarToggle').setAttribute('aria-expanded', 'false');
    document.getElementById('sidebarOverlay').classList.remove('active');

    if (section === 'products') loadProducts();
    if (section === 'categories') loadCategories();
    if (section === 'whatsapp') loadWhatsApp();
    if (section === 'customize') loadSettings();
    if (section === 'gallery') loadGallery();
    if (section === 'addProduct') {
      loadCategoryDropdown();
      document.getElementById('productFormTitle').textContent = document.getElementById('editProductId').value ? 'Edit product' : 'Add product';
    }
  };

  // A new product must never start from a half-finished edit, which would overwrite that product
  window.newProduct = function () { resetForm(); showSection('addProduct'); };

  // Products are loaded once, then searched/filtered in the browser
  async function loadProducts() {
    const tbody = document.getElementById('productsTableBody');
    if (!tbody) return;
    tbody.innerHTML = `<tr><td colspan="6">${loading}</td></tr>`;
    try {
      allProducts = await (window.AdminRole?.canEditCatalog() ? API.admin.products() : API.getProducts());
      fillAdminCategoryFilter();
      renderProductRows();
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="6" class="ops-error">${escapeHtml(err.message)}</td></tr>`;
    }
  }

  function fillAdminCategoryFilter() {
    const sel = document.getElementById('adminCategoryFilter');
    if (!sel) return;
    const keep = sel.value;
    const cats = [...new Set(allProducts.map(p => p.category).filter(Boolean))].sort();
    sel.innerHTML = '<option value="">All categories</option>' +
      cats.map(c => `<option value="${escapeHtml(c)}">${escapeHtml(c)}</option>`).join('');
    sel.value = keep;
  }

  function renderProductRows() {
    const tbody = document.getElementById('productsTableBody');
    const q = (document.getElementById('adminProductSearch').value || '').trim().toLowerCase();
    const cat = document.getElementById('adminCategoryFilter')?.value || '';
    const st = document.getElementById('adminStockFilter')?.value || '';
    const list = allProducts.filter(p => {
      if (q && ![p.name, p.description, p.category].some(v => (v || '').toLowerCase().includes(q))) return false;
      if (cat && p.category !== cat) return false;
      if (st === 'out' && p.stock !== 0) return false;
      if (st === 'low' && !(p.stock > 0 && p.stock <= 5)) return false;
      if (st === 'sale' && !(p.salePrice > 0 && p.salePrice < p.price)) return false;
      if (st === 'featured' && !p.featured) return false;
      return true;
    });
    document.getElementById('productCount').textContent = list.length === allProducts.length ? `${list.length} in total` : `${list.length} of ${allProducts.length}`;
    if (!list.length) {
      tbody.innerHTML = `<tr><td colspan="6">${allProducts.length ? empty('search', 'No products match', 'Try another word or clear the filters.')
        : empty('products', 'No products yet', 'Products you add appear here and in the store.')}</td></tr>`;
      return;
    }
    tbody.innerHTML = list.map(p => {
      const img = p.images && p.images.length ? safeImageUrl(p.images[0]) : escapeHtml(getPlaceholderImage());
      const date = p.createdAt ? new Date(p.createdAt).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '—';
      const sale = p.salePrice > 0 && p.salePrice < p.price;
      const price = sale ? `${formatPrice(p.salePrice)} <s>${formatPrice(p.price)}</s>` : formatPrice(p.price);
      const stock = p.stock == null ? '<span class="muted" title="Stock is not counted">—</span>'
        : p.stock === 0 ? '<span class="pill bad">Out</span>' : p.stock <= 5 ? `<span class="pill warn">${p.stock} left</span>` : p.stock;
      const id = escapeHtml(p.id), name = escapeHtml(p.name);
      return `<tr>
        <td><div class="product-cell"><img src="${img}" class="product-thumb" alt="" loading="lazy"><div><strong>${name}</strong>
          ${p.featured ? '<span class="pill lemon">Featured</span>' : ''}${p.hidden ? ` <span class="pill" title="${escapeHtml(p.moderationNote || '')}">Hidden</span>` : ''}</div></div></td>
        <td>${escapeHtml(p.category || '—')}</td>
        <td class="num">${price}</td>
        <td class="num">${stock}</td>
        <td class="nowrap">${date}</td>
        <td class="catalog-only"><div class="actions">
          <button class="icon-btn" onclick="editProduct('${id}')" title="Edit" aria-label="Edit ${name}">${icon('edit')}</button>
          <button class="icon-btn" onclick="moderateProduct('${id}', ${!p.hidden})" title="${p.hidden ? 'Show in store' : 'Hide from store'}" aria-label="${p.hidden ? 'Show' : 'Hide'} ${name}">${icon(p.hidden ? 'eye' : 'hide')}</button>
          <button class="icon-btn danger" onclick="removeProduct('${id}')" title="Delete" aria-label="Delete ${name}">${icon('trash')}</button>
        </div></td>
      </tr>`;
    }).join('');
  }

  window.adminSearchProducts = function () {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(renderProductRows, 200);
  };

  async function loadWhatsApp() {
    try {
      const number = await API.getWhatsAppNumber();
      document.getElementById('waNumber').value = number;
    } catch (err) {
      showToast(err.message, 'error');
    }
  }

  async function loadSettings() {
    try {
      const settings = await API.getSiteSettings();
      
      // Logo
      if (settings.logoUrl) {
        const preview = document.getElementById('logoPreview');
        preview.innerHTML = `<img src="${safeImageUrl(settings.logoUrl)}" alt="Current logo">`;
        currentLogo = settings.logoUrl;
      }
      
      // Colors
      // The original indigo defaults were saved with every settings change; they are not a choice
      const storedColors = (settings.colorPrimary || '#6366f1').toLowerCase() !== '#6366f1';
      document.getElementById('colorPrimary').value = (storedColors && settings.colorPrimary) || '#3a3550';
      document.getElementById('colorBgPrimary').value = (storedColors && settings.colorBgPrimary) || '#fff9ec';
      document.getElementById('colorTextPrimary').value = (storedColors && settings.colorTextPrimary) || '#3a3550';
      document.getElementById('colorBgDark').value = (storedColors && settings.colorBgDark) || '#1f1b2b';
      document.getElementById('colorTextDark').value = (storedColors && settings.colorTextDark) || '#fbf1de';

      // Page Content
      document.getElementById('siteHeroTitle').value = settings.siteHeroTitle || '';
      document.getElementById('siteHeroDesc').value = settings.siteHeroDesc || '';
      document.getElementById('siteAboutTitle').value = settings.siteAboutTitle || '';
      document.getElementById('siteAboutDesc').value = settings.siteAboutDesc || '';
      document.getElementById('sitePrivacyPolicy').value = settings.sitePrivacyPolicy || '';
      document.getElementById('siteTermsOfService').value = settings.siteTermsOfService || '';
      document.getElementById('siteShippingPolicy').value = settings.siteShippingPolicy || '';
      document.getElementById('themePreset').value = '';
      settingsLoaded = true;
      previewColors();
    } catch (err) {
      showToast(err.message, 'error');
    }
  }

  async function loadGallery() {
    const grid = document.getElementById('adminGalleryGrid');
    grid.innerHTML = loading;
    try {
      const images = await API.getGallery();
      grid.innerHTML = images.length ? images.map(img => `
        <figure class="print"><img src="${safeImageUrl(img.imageUrl)}" alt="${escapeHtml(img.caption || '')}" loading="lazy">
          <figcaption><span>${escapeHtml(img.caption || 'No caption')}</span>
          <button class="icon-btn danger" onclick="deleteGalleryImage('${escapeHtml(img.id)}')" title="Delete" aria-label="Delete photo">${icon('trash')}</button></figcaption></figure>`).join('')
        : empty('gallery', 'No photos yet', 'Upload your best work to show it on the Gallery page.');
    } catch (err) {
      grid.textContent = 'Error loading gallery: ' + err.message;
    }
  }

  window.uploadGalleryImage = async function(event) {
    const file = event.target.files[0];
    const caption = document.getElementById('galleryCaption').value.trim();
    if (!file) return;
    
    try {
      const base64 = await photoToBase64(file);
      if (!await ask({ title: 'Did everyone in this photo agree?', text: 'Anyone who can be recognised must agree to be shown. For a child, a parent must agree. If the photo shows no people, just continue.', confirm: 'Yes, upload it' })) {
        event.target.value = '';
        return;
      }
      await API.uploadGalleryImage({ imageUrl: base64, caption: caption || 'Gallery Image', peopleAgreed: true });
      showToast('Photo added to the gallery');
      document.getElementById('galleryCaption').value = '';
      loadGallery();
    } catch (err) {
      showToast(err.message, 'error');
    }
    event.target.value = ''; // so the same file can be chosen again
  };

  window.deleteGalleryImage = async function(id) {
    if (!await ask({ title: 'Delete this photo?', text: 'It will be removed from the Gallery page. This cannot be undone.', confirm: 'Delete', danger: true })) return;
    try {
      await API.deleteGalleryImage(id);
      showToast('Photo deleted');
      loadGallery();
    } catch (err) {
      showToast(err.message, 'error');
    }
  };

  async function loadCategories() {
    const tbody = document.getElementById('categoriesTableBody');
    tbody.innerHTML = `<tr><td colspan="2">${loading}</td></tr>`;
    try {
      const categories = await API.getCategories();
      tbody.innerHTML = categories.length ? categories.map(c => `
        <tr>
          <td><span class="cat-icon">${escapeHtml(c.icon || '')}</span><strong>${escapeHtml(c.name)}</strong></td>
          <td><div class="actions"><button class="icon-btn danger" onclick="deleteCategory('${escapeHtml(c.id)}')" title="Delete" aria-label="Delete ${escapeHtml(c.name)}">${icon('trash')}</button></div></td>
        </tr>`).join('') : `<tr><td colspan="2">${empty('categories', 'No categories yet', 'Add one before adding products.')}</td></tr>`;
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="2" class="ops-error">${escapeHtml(err.message)}</td></tr>`;
    }
  }

  window.saveCategory = async function () {
    const name = document.getElementById('catName').value.trim();
    const icon = document.getElementById('catIcon').value.trim();
    if (!name) { showToast('Category name is required', 'error'); return; }
    try {
      await API.createCategory({ name, icon });
      showToast('Category added');
      document.getElementById('catName').value = '';
      document.getElementById('catIcon').value = '';
      loadCategories();
    } catch (err) {
      showToast(err.message, 'error');
    }
  };

  window.deleteCategory = async function (id) {
    if (!await ask({ title: 'Delete this category?', text: 'Its products stay in the store but lose the category link.', confirm: 'Delete', danger: true })) return;
    try {
      await API.deleteCategory(id);
      showToast('Category deleted');
      loadCategories();
    } catch (err) {
      showToast(err.message, 'error');
    }
  };

  async function loadCategoryDropdown() {
    const select = document.getElementById('prodCategory');
    const keep = select.value;
    try {
      const categories = await API.getCategories();
      select.innerHTML = '<option value="">Choose a category</option>' + 
                         categories.map(c => `<option value="${escapeHtml(c.name)}">${escapeHtml(c.name)}</option>`).join('');
      if (categories.length === 0) {
        select.innerHTML = '<option value="">No categories available</option>';
      }
      if (keep) select.value = keep;
    } catch (err) {
      console.error('Error loading categories for dropdown:', err);
    }
  }

  window.saveWhatsApp = async function () {
    const number = document.getElementById('waNumber').value.trim();
    if (!number) { showToast('Please enter a phone number', 'error'); return; }
    try {
      await API.updateWhatsAppNumber(number);
      showToast('WhatsApp number saved');
    } catch (err) {
      showToast(err.message, 'error');
    }
  };



  const THEME_PRESETS = {
    // [primary, light bg, light text, dark bg, dark text]
    'gallery':       ['#3a3550', '#fff9ec', '#3a3550', '#1f1b2b', '#fbf1de'],
    // One shade off the original defaults, which the store treats as "no colours chosen" (js/common.js)
    'modern-indigo': ['#6366f0', '#fcfcfd', '#1e293b', '#0f172a', '#f1f5f9'],
    'sleek-dark':    ['#8b5cf6', '#0f172a', '#f1f5f9', '#020617', '#e2e8f0'],
    'minimal-white': ['#111827', '#ffffff', '#111827', '#111827', '#f9fafb'],
    'ocean-blue':    ['#0ea5e9', '#f0f9ff', '#0c4a6e', '#082f49', '#e0f2fe'],
    'sunset-orange': ['#f97316', '#fff7ed', '#431407', '#1c0a00', '#ffedd5'],
  };

  // Fills the colour pickers; the admin still clicks "Save changes" to publish
  window.applyThemePreset = function (name) {
    const preset = THEME_PRESETS[name];
    if (!preset) return;
    document.getElementById('colorPrimary').value = preset[0];
    document.getElementById('colorBgPrimary').value = preset[1];
    document.getElementById('colorTextPrimary').value = preset[2];
    document.getElementById('colorBgDark').value = preset[3];
    document.getElementById('colorTextDark').value = preset[4];
    previewColors();
    showToast('Preset applied. Save changes to publish it.');
  };

  function previewColors() {
    const c = (id) => document.getElementById(id).value;
    [['previewLight', 'colorBgPrimary', 'colorTextPrimary'], ['previewDark', 'colorBgDark', 'colorTextDark']].forEach(([id, bg, text]) => {
      const box = document.getElementById(id);
      box.style.background = c(bg);
      box.style.color = c(text);
      box.querySelector('i').style.background = c('colorPrimary');
    });
  }

  window.handleLogoUpload = async function (event) {
    const file = event.target.files[0];
    if (!file) return;
    
    try {
      const base64 = await photoToBase64(file, 512, 'image/png');
      currentLogo = base64;
      document.getElementById('logoPreview').innerHTML = `<img src="${safeImageUrl(base64)}" alt="New logo">`;
    } catch (err) {
      showToast('Error uploading logo', 'error');
    }
  };

  window.saveSettings = async function () {
    // Saving without loaded settings would overwrite the stored logo and texts with blanks
    if (!settingsLoaded) { showToast('Settings did not load. Reload the page before saving.', 'error'); return; }
    const settings = {
      colorPrimary: document.getElementById('colorPrimary').value,
      colorBgPrimary: document.getElementById('colorBgPrimary').value,
      colorTextPrimary: document.getElementById('colorTextPrimary').value,
      colorBgDark: document.getElementById('colorBgDark').value,
      colorTextDark: document.getElementById('colorTextDark').value,
      logoUrl: currentLogo,
      siteHeroTitle: document.getElementById('siteHeroTitle').value,
      siteHeroDesc: document.getElementById('siteHeroDesc').value,
      siteAboutTitle: document.getElementById('siteAboutTitle').value,
      siteAboutDesc: document.getElementById('siteAboutDesc').value,
      sitePrivacyPolicy: document.getElementById('sitePrivacyPolicy').value,
      siteTermsOfService: document.getElementById('siteTermsOfService').value,
      siteShippingPolicy: document.getElementById('siteShippingPolicy').value,
    };
  
    try {
      await API.updateSiteSettings(settings);
      showToast('Changes saved. The store is updated.');
    } catch (err) {
      showToast(err.message, 'error');
    }
  };



  // Image Upload

  window.handleImageUpload = async function (event) {
    const files = Array.from(event.target.files);
    if (uploadedImages.length + files.length > 5) {
      showToast('Maximum 5 images allowed', 'warning');
      return;
    }
    for (const file of files) {
      if (file.size > 20 * 1024 * 1024) { showToast(`${file.name} is too large (max 20 MB)`, 'error'); continue; }
      try { uploadedImages.push(await photoToBase64(file)); } catch (e) { showToast(e.message, 'error'); }
    }
    renderImagePreviews();
    event.target.value = '';
  };

  function renderImagePreviews() {
    const container = document.getElementById('imagePreviews');
    container.innerHTML = uploadedImages.map((img, i) => `
      <div class="image-preview"><img src="${safeImageUrl(img)}" alt="Photo ${i + 1}">${i === 0 ? '<span class="pill lemon">Main</span>' : ''}
        <div class="image-tools">
          <button type="button" class="icon-btn" onclick="moveImage(${i}, -1)" ${i === 0 ? 'disabled' : ''} aria-label="Move photo ${i + 1} left">${icon('back')}</button>
          <button type="button" class="icon-btn" onclick="moveImage(${i}, 1)" ${i === uploadedImages.length - 1 ? 'disabled' : ''} aria-label="Move photo ${i + 1} right">${icon('next')}</button>
          <button type="button" class="icon-btn danger" onclick="removeImage(${i})" aria-label="Remove photo ${i + 1}">${icon('trash')}</button>
        </div></div>`).join('');
  }

  // Reorder images; the first image is the main one shown in the shop
  window.moveImage = function (index, dir) {
    const j = index + dir;
    if (j < 0 || j >= uploadedImages.length) return;
    [uploadedImages[index], uploadedImages[j]] = [uploadedImages[j], uploadedImages[index]];
    renderImagePreviews();
  };

  window.removeImage = function (index) {
    uploadedImages.splice(index, 1);
    renderImagePreviews();
  };

  // Save Product
  window.saveProduct = async function (e) {
    // Handle event for loading state
    const btn = e?.target?.closest('button') || document.querySelector('#sec-addProduct .btn-primary');
    
    const id = document.getElementById('editProductId').value;
    const name = document.getElementById('prodName').value.trim();
    const price = parseFloat(document.getElementById('prodPrice').value);
    const category = document.getElementById('prodCategory').value;
    const description = document.getElementById('prodDesc').value.trim();
 
    if (!name) { showToast('Product name is required', 'error'); return; }
    if (isNaN(price) || price <= 0) { showToast('Valid price is required', 'error'); return; }
 
    const featured = document.getElementById('prodFeatured').checked;
    const saleRaw = document.getElementById('prodSalePrice').value.trim();
    const stockRaw = document.getElementById('prodStock').value.trim();
    const salePrice = saleRaw === '' ? null : parseFloat(saleRaw);
    const stock = stockRaw === '' ? null : parseInt(stockRaw, 10);
    if (salePrice !== null && (isNaN(salePrice) || salePrice <= 0 || salePrice >= price)) {
      showToast('Sale price must be more than 0 and lower than the price', 'error'); return;
    }
    if (stock !== null && (isNaN(stock) || stock < 0)) { showToast('Stock cannot be negative', 'error'); return; }
    if (!category) { showToast('Please choose a category', 'error'); return; }
    const val = (id) => document.getElementById(id).value.trim();
    const product = { name, price, salePrice, stock, category, description, featured,
      brand: val('prodBrand'), manufacturer: val('prodManufacturer'), countryOfOrigin: val('prodOrigin'),
      warranty: val('prodWarranty'), hsnCode: val('prodHsn'), specifications: val('prodSpecs'),
      returnable: document.getElementById('prodReturnable').checked };
    // Always send current uploadedImages state (even if empty to clear images)
    product.images = uploadedImages;
    if (id) product.stockWas = openedStock; // units sold while the form was open stay sold
 
    try {
      if (btn) btn.classList.add('btn-loading');
      if (id) {
        await API.updateProduct(id, product);
        showToast('Product saved');
      } else {
        if (uploadedImages.length === 0) { 
          showToast('Please upload at least one image', 'error'); 
          if (btn) btn.classList.remove('btn-loading');
          return; 
        }
        await API.createProduct(product);
        showToast('Product added to the store');
      }
      resetForm();
      showSection('products');
    } catch (err) {
      showToast(err.message, 'error');
    } finally {
      if (btn) btn.classList.remove('btn-loading');
    }
  };



  // Edit Product
    window.editProduct = async function (id) {
      const product = allProducts.find(p => p.id === id);
      if (!product) return;
  
      await loadCategoryDropdown();
      document.getElementById('editProductId').value = id;
      document.getElementById('prodName').value = product.name;
      document.getElementById('prodPrice').value = product.price;
      document.getElementById('prodCategory').value = product.category;
      document.getElementById('prodDesc').value = product.description || '';
      document.getElementById('prodFeatured').checked = !!product.featured;
      document.getElementById('prodSalePrice').value = product.salePrice ?? '';
      document.getElementById('prodStock').value = product.stock ?? '';
      [['prodBrand', 'brand'], ['prodManufacturer', 'manufacturer'], ['prodOrigin', 'countryOfOrigin'], ['prodWarranty', 'warranty'],
        ['prodHsn', 'hsnCode'], ['prodSpecs', 'specifications']].forEach(([id, k]) => { document.getElementById(id).value = product[k] || ''; });
      document.getElementById('prodReturnable').checked = product.returnable !== false;
      uploadedImages = [...(product.images || [])];
      openedStock = product.stock ?? null;
      renderImagePreviews();
  
      showSection('addProduct');
    };

  // Delete Product
  window.removeProduct = async function (id) {
    const target = allProducts.find(p => p.id === id);
    if (!target || !await ask({ title: 'Delete this product?', text: `${target.name} will be removed from the store. This cannot be undone.`, confirm: 'Delete', danger: true })) return;
    try {
      await API.deleteProduct(id);
      showToast('Product deleted');
      loadProducts();
    } catch (err) {
      showToast(err.message, 'error');
    }
  };

  window.moderateProduct = async function (id, hide) {
    const note = hide ? await ask({ title: 'Hide from the store?', text: 'Customers will no longer see this product. You can show it again at any time.', confirm: 'Hide product', field: { label: 'Reason (only staff see this)' } }) : '';
    if (hide && note === null) return;
    try {
      await API.admin.moderate(id, hide, note);
      showToast(hide ? 'Product hidden from the store' : 'Product visible again');
      loadProducts();
    } catch (err) { showToast(err.message, 'error'); }
  };

  window.resetForm = function () {
    document.getElementById('editProductId').value = '';
    document.getElementById('prodName').value = '';
    document.getElementById('prodPrice').value = '';
    document.getElementById('prodCategory').value = '';
    document.getElementById('prodDesc').value = '';
    document.getElementById('prodFeatured').checked = false;
    ['prodBrand', 'prodManufacturer', 'prodOrigin', 'prodWarranty', 'prodHsn', 'prodSpecs'].forEach(id => { document.getElementById(id).value = ''; });
    document.getElementById('prodReturnable').checked = true;
    document.getElementById('prodSalePrice').value = '';
    document.getElementById('prodStock').value = '';
    uploadedImages = [];
    document.getElementById('imagePreviews').innerHTML = '';
  };

  init();
})();
