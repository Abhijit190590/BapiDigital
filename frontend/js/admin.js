/**
 * Bapi Digital - Admin Dashboard Logic
 */
(function () {
  // Guard: redirect if not logged in
  if (!API.isLoggedIn()) { window.location.href = 'login.html'; return; }

  let allProducts = [];
  let uploadedImages = [];
  let currentLogo = null;
  let deleteTargetId = null;
  let settingsLoaded = false;
  let searchTimer = null;

  // Init
  async function init() {
    setupNav();
    await loadDashboard();
  }

  function setupNav() {
    document.querySelectorAll('.sidebar-nav a').forEach(link => {
      link.addEventListener('click', (e) => {
        e.preventDefault();
        // Opening "Add Product" from the menu must not keep a half-finished edit
        if (link.dataset.section === 'addProduct') resetForm();
        showSection(link.dataset.section);
      });
    });

    // Mobile Sidebar Toggle
    const sidebar = document.getElementById('sidebar');
    const toggle = document.getElementById('sidebarToggle');
    const overlay = document.getElementById('sidebarOverlay');

    const toggleSidebar = () => {
      const isOpen = sidebar.classList.toggle('open');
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
    document.querySelectorAll('.admin-section').forEach(s => s.style.display = 'none');
    document.getElementById(`sec-${section}`).style.display = 'block';
    document.querySelectorAll('.sidebar-nav a').forEach(a => a.classList.remove('active'));
    const activeLink = document.querySelector(`.sidebar-nav a[data-section="${section}"]`);
    if (activeLink) activeLink.classList.add('active');

    // Close mobile sidebar
    document.getElementById('sidebar').classList.remove('open');
    const overlay = document.getElementById('sidebarOverlay');
    if (overlay) overlay.classList.remove('active');

    if (section === 'products') loadProducts();
    if (section === 'dashboard') loadDashboard();
    if (section === 'categories') loadCategories();
    if (section === 'whatsapp') loadWhatsApp();
    if (section === 'customize') loadSettings();
    if (section === 'gallery') loadGallery();
    if (section === 'addProduct') {
      loadCategoryDropdown();
      document.getElementById('productFormTitle').innerHTML = '➕ <span class="highlight">Add Product</span>';
    }
  };


  async function loadDashboard() {
    try {
      const stats = await API.getStats();
      document.getElementById('statProducts').textContent = stats.totalProducts;
      document.getElementById('statWhatsApp').textContent = stats.whatsappNumber ? '+' + stats.whatsappNumber : 'Not set — add it in WhatsApp Config';
    } catch (err) {
      showToast(err.message, 'error');
    }
  }

  // Products are loaded once, then searched/filtered in the browser
  async function loadProducts() {
    const tbody = document.getElementById('productsTableBody');
    if (!tbody) return;
    tbody.innerHTML = '<tr><td colspan="6" style="text-align:center;padding:40px;">Loading...</td></tr>';
    try {
      allProducts = await (window.AdminRole?.canEditCatalog() ? API.admin.products() : API.getProducts());
      fillAdminCategoryFilter();
      renderProductRows();
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="6" style="text-align:center;padding:40px;color:var(--danger);">${escapeHtml(err.message)}</td></tr>`;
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
    if (!list.length) {
      tbody.innerHTML = '<tr><td colspan="6" style="text-align:center;padding:40px;color:var(--text-muted);">No products found.</td></tr>';
      return;
    }
    tbody.innerHTML = list.map(p => {
      const img = p.images && p.images.length ? safeImageUrl(p.images[0]) : escapeHtml(getPlaceholderImage());
      const date = p.createdAt ? new Date(p.createdAt).toLocaleDateString('en-IN') : 'N/A';
      const sale = p.salePrice > 0 && p.salePrice < p.price;
      const price = sale
        ? `${formatPrice(p.salePrice)} <s style="color:var(--text-muted);font-weight:400">${formatPrice(p.price)}</s>`
        : formatPrice(p.price);
      const stock = p.stock == null ? '<span style="color:var(--text-muted)">—</span>'
        : p.stock === 0 ? '<span style="color:#dc2626;font-weight:600">Out</span>'
        : p.stock <= 5 ? `<span style="color:#d97706;font-weight:600">${p.stock}</span>` : p.stock;
      return `<tr>
        <td><div class="product-cell"><img src="${img}" class="product-thumb" alt="${escapeHtml(p.name)}"><span>${escapeHtml(p.name)}</span></div></td>
        <td>${escapeHtml(p.category || '')}${p.featured ? ' ⭐' : ''}${p.hidden ? ' <span class="pill-hidden" title="' + escapeHtml(p.moderationNote || '') + '">Hidden</span>' : ''}</td>
        <td style="font-weight:600;">${price}</td>
        <td>${stock}</td>
        <td>${date}</td>
        <td><div class="actions">
          <button class="action-btn edit" onclick="editProduct('${escapeHtml(p.id)}')" title="Edit">✏️</button>
          <button class="action-btn" onclick="moderateProduct('${escapeHtml(p.id)}', ${!p.hidden})" title="${p.hidden ? 'Show in store' : 'Hide from store'}">${p.hidden ? '👁️' : '🚫'}</button>
          <button class="action-btn delete" onclick="openDeleteModal('${escapeHtml(p.id)}')" title="Delete">🗑️</button>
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
        preview.innerHTML = `<img src="${safeImageUrl(settings.logoUrl)}" style="width:100%; height:100%; object-fit:contain;">`;
        currentLogo = settings.logoUrl;
      }
      
      // Colors
      document.getElementById('colorPrimary').value = settings.colorPrimary || '#6366f1';
      document.getElementById('colorBgPrimary').value = settings.colorBgPrimary || '#fcfcfd';
      document.getElementById('colorTextPrimary').value = settings.colorTextPrimary || '#1e293b';
      document.getElementById('colorBgDark').value = settings.colorBgDark || '#0f172a';
      document.getElementById('colorTextDark').value = settings.colorTextDark || '#f1f5f9';

      // Page Content
      document.getElementById('siteHeroTitle').value = settings.siteHeroTitle || '';
      document.getElementById('siteHeroDesc').value = settings.siteHeroDesc || '';
      document.getElementById('siteAboutTitle').value = settings.siteAboutTitle || '';
      document.getElementById('siteAboutDesc').value = settings.siteAboutDesc || '';
      document.getElementById('sitePrivacyPolicy').value = settings.sitePrivacyPolicy || '';
      document.getElementById('siteTermsOfService').value = settings.siteTermsOfService || '';
      document.getElementById('siteShippingPolicy').value = settings.siteShippingPolicy || '';
      settingsLoaded = true;

    } catch (err) {
      showToast(err.message, 'error');
    }
  }

  async function loadGallery() {
    const grid = document.getElementById('adminGalleryGrid');
    grid.innerHTML = 'Loading gallery...';
    try {
      const images = await API.getGallery();
      grid.innerHTML = images.map(img => `
        <div class="product-card" style="padding: 10px;">
          <img src="${safeImageUrl(img.imageUrl)}" style="width:100%; aspect-ratio:1; object-fit:cover; border-radius:var(--radius-md);">
          <div style="display:flex; justify-content:space-between; align-items:center; margin-top:10px;">
            <span style="font-size:0.8rem; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;">${escapeHtml(img.caption || 'No caption')}</span>
            <button class="btn btn-danger btn-sm" onclick="deleteGalleryImage('${escapeHtml(img.id)}')">🗑️</button>
          </div>
        </div>
      `).join('');
    } catch (err) {
      grid.textContent = 'Error loading gallery: ' + err.message;
    }
  }

  window.uploadGalleryImage = async function(event) {
    const file = event.target.files[0];
    const caption = document.getElementById('galleryCaption').value.trim();
    if (!file) return;
    
    try {
      const base64 = await fileToBase64(file);
      await API.uploadGalleryImage({ imageUrl: base64, caption: caption || 'Gallery Image' });
      showToast('Image uploaded to gallery!');
      document.getElementById('galleryCaption').value = '';
      loadGallery();
    } catch (err) {
      showToast(err.message, 'error');
    }
  };

  window.deleteGalleryImage = async function(id) {
    if (!confirm('Delete this image from gallery?')) return;
    try {
      await API.deleteGalleryImage(id);
      showToast('Image deleted!');
      loadGallery();
    } catch (err) {
      showToast(err.message, 'error');
    }
  };

  async function loadCategories() {
    const tbody = document.getElementById('categoriesTableBody');
    tbody.innerHTML = '<tr><td colspan="3" style="text-align:center;padding:40px;">Loading...</td></tr>';
    try {
      const categories = await API.getCategories();
      if (categories.length === 0) {
        tbody.innerHTML = '<tr><td colspan="3" style="text-align:center;padding:40px;color:var(--text-muted);">No categories yet.</td></tr>';
        return;
      }
      tbody.innerHTML = categories.map(c => `
        <tr>
          <td>${escapeHtml(c.icon || '📦')}</td>
          <td>${escapeHtml(c.name)}</td>
          <td><button class="action-btn delete" onclick="deleteCategory('${escapeHtml(c.id)}')" title="Delete">🗑️</button></td>
        </tr>
      `).join('');
    } catch (err) {
      tbody.innerHTML = `<tr><td colspan="3" style="text-align:center;padding:40px;color:var(--danger);">${escapeHtml(err.message)}</td></tr>`;
    }
  }

  window.saveCategory = async function () {
    const name = document.getElementById('catName').value.trim();
    const icon = document.getElementById('catIcon').value.trim();
    if (!name) { showToast('Category name is required', 'error'); return; }
    try {
      await API.createCategory({ name, icon });
      showToast('Category added!');
      document.getElementById('catName').value = '';
      document.getElementById('catIcon').value = '';
      loadCategories();
    } catch (err) {
      showToast(err.message, 'error');
    }
  };

  window.deleteCategory = async function (id) {
    if (!confirm('Delete this category? Products in this category will remain but lose the category link.')) return;
    try {
      await API.deleteCategory(id);
      showToast('Category deleted!');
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
      select.innerHTML = '<option value="">-- Select Category --</option>' + 
                         categories.map(c => `<option value="${escapeHtml(c.name)}">${escapeHtml(c.icon || '📦')} ${escapeHtml(c.name)}</option>`).join('');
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
      showToast('WhatsApp number updated!');
    } catch (err) {
      showToast(err.message, 'error');
    }
  };



  const THEME_PRESETS = {
    // [primary, light bg, light text, dark bg, dark text]
    'modern-indigo': ['#6366f1', '#fcfcfd', '#1e293b', '#0f172a', '#f1f5f9'],
    'sleek-dark':    ['#8b5cf6', '#0f172a', '#f1f5f9', '#020617', '#e2e8f0'],
    'minimal-white': ['#111827', '#ffffff', '#111827', '#111827', '#f9fafb'],
    'ocean-blue':    ['#0ea5e9', '#f0f9ff', '#0c4a6e', '#082f49', '#e0f2fe'],
    'sunset-orange': ['#f97316', '#fff7ed', '#431407', '#1c0a00', '#ffedd5'],
  };

  // Fills the colour pickers; the admin still clicks "Save All Changes" to publish
  window.applyThemePreset = function (name) {
    const preset = THEME_PRESETS[name];
    if (!preset) return;
    document.getElementById('colorPrimary').value = preset[0];
    document.getElementById('colorBgPrimary').value = preset[1];
    document.getElementById('colorTextPrimary').value = preset[2];
    document.getElementById('colorBgDark').value = preset[3];
    document.getElementById('colorTextDark').value = preset[4];
    showToast('Preset applied. Click "Save All Changes" to publish it.');
  };

  window.handleLogoUpload = async function (event) {
    const file = event.target.files[0];
    if (!file) return;
    
    try {
      const base64 = await fileToBase64(file);
      currentLogo = base64;
      document.getElementById('logoPreview').innerHTML = `<img src="${safeImageUrl(base64)}" style="width:100%; height:100%; object-fit:contain;">`;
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
      showToast('Site settings updated successfully!');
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
      if (file.size > 4 * 1024 * 1024) { showToast(`${file.name} is too large (max 4MB)`, 'error'); continue; }
      const base64 = await fileToBase64(file);
      uploadedImages.push(base64);
    }
    renderImagePreviews();
    event.target.value = '';
  };

  function renderImagePreviews() {
    const container = document.getElementById('imagePreviews');
    container.innerHTML = uploadedImages.map((img, i) =>
      `<div class="image-preview">
        <img src="${safeImageUrl(img)}" alt="Preview">
        <div class="remove-img" onclick="removeImage(${i})" title="Remove">✕</div>
        <div style="position:absolute;bottom:4px;left:4px;right:4px;display:flex;justify-content:space-between;">
          <button type="button" class="btn btn-sm" onclick="moveImage(${i}, -1)" ${i === 0 ? 'disabled' : ''} title="Move left">◀</button>
          ${i === 0 ? '<span style="background:#0008;color:#fff;font-size:11px;padding:2px 6px;border-radius:4px">Main</span>' : ''}
          <button type="button" class="btn btn-sm" onclick="moveImage(${i}, 1)" ${i === uploadedImages.length - 1 ? 'disabled' : ''} title="Move right">▶</button>
        </div>
      </div>`
    ).join('');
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
 
    try {
      if (btn) btn.classList.add('btn-loading');
      if (id) {
        await API.updateProduct(id, product);
        showToast('Product updated successfully!');
      } else {
        if (uploadedImages.length === 0) { 
          showToast('Please upload at least one image', 'error'); 
          if (btn) btn.classList.remove('btn-loading');
          return; 
        }
        await API.createProduct(product);
        showToast('Product created successfully!');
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
      renderImagePreviews();
  
      document.getElementById('productFormTitle').innerHTML = '✏️ <span class="highlight">Edit Product</span>';
      showSection('addProduct');
    };

  // Delete Product
  window.openDeleteModal = function (id) {
    deleteTargetId = id;
    const target = allProducts.find(p => p.id === id);
    const name = target ? target.name : '';
    document.getElementById('deleteProductName').textContent = name;
    document.getElementById('deleteModal').classList.add('active');
  };

  window.closeDeleteModal = function () {
    document.getElementById('deleteModal').classList.remove('active');
    deleteTargetId = null;
  };

  window.confirmDelete = async function () {
    if (!deleteTargetId) return;
    try {
      await API.deleteProduct(deleteTargetId);
      showToast('Product deleted!');
      closeDeleteModal();
      loadProducts();
      loadDashboard();
    } catch (err) {
      showToast(err.message, 'error');
    }
  };

  // Reset Form
  window.moderateProduct = async function (id, hide) {
    const note = hide ? prompt('Why hide this product? (kept for staff)') : '';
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
