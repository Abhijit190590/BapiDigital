/**
 * Bapi Digital - API Service Layer
 * Centralizes all backend communication
 */
const API = (() => {
  const BASE_URL = (function () {
    if (window.API_BASE_URL) return window.API_BASE_URL;
    const host = window.location.hostname;
    if (host === 'localhost' || host === '127.0.0.1' || host === '') {
      return 'http://localhost:8081/api';
    }
    return '/api';
  })();

  function getToken() {
    return localStorage.getItem('bapi_token');
  }

  function setToken(token) {
    localStorage.setItem('bapi_token', token);
  }

  function clearToken() {
    localStorage.removeItem('bapi_token');
    localStorage.removeItem('bapi_user');
  }

  function isLoggedIn() {
    const token = getToken();
    if (!token) return false;
    // Treat an expired or malformed JWT as logged out
    try {
      const payload = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
      if (payload.exp && payload.exp * 1000 <= Date.now()) { clearToken(); return false; }
      return true;
    } catch (e) {
      clearToken();
      return false;
    }
  }

  // Customer (shopper) session is stored separately from the staff session
  function getCustomerToken() { return localStorage.getItem('bapi_ctoken'); }
  function clearCustomer() { localStorage.removeItem('bapi_ctoken'); localStorage.removeItem('bapi_customer'); }
  function isCustomerLoggedIn() {
    const t = getCustomerToken();
    if (!t) return false;
    try {
      const p = JSON.parse(atob(t.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
      if (p.exp && p.exp * 1000 <= Date.now()) { clearCustomer(); return false; }
      return true;
    } catch (e) { clearCustomer(); return false; }
  }

  /**
   * options.auth: 'staff' (default) sends the admin token, 'customer' the shopper token.
   * 401 = session ended (token cleared); 403 = not allowed for this role (session kept).
   */
  async function request(url, options = {}) {
    const headers = { 'Content-Type': 'application/json', ...options.headers };
    const isCustomer = options.auth === 'customer';
    const token = isCustomer ? getCustomerToken() : getToken();
    if (token) headers['Authorization'] = `Bearer ${token}`;
    let res;
    try {
      res = await fetch(`${BASE_URL}${url}`, { ...options, headers });
    } catch (err) {
      throw new Error('Cannot connect to the server. Please check your internet connection and try again.');
    }
    const data = await res.json().catch(() => ({}));
    if (res.ok) return data;
    const loginCall = url === '/auth/login' || url === '/customer/login';
    if (res.status === 401 && !loginCall && token) {
      if (isCustomer) {
        clearCustomer();
      } else {
        clearToken();
        if (window.location.pathname.includes('admin') && !window.location.pathname.includes('login')) {
          window.location.href = 'login.html';
        }
      }
      throw new Error('Your session has expired. Please log in again.');
    }
    const err = new Error(data.error || `Request failed (${res.status})`);
    err.status = res.status;
    throw err;
  }

  const C = (url, method = 'GET', body) => request(url, {
    method, auth: 'customer', body: body === undefined ? undefined : JSON.stringify(body) });
  const S = (url, method = 'GET', body) => request(url, {
    method, body: body === undefined ? undefined : JSON.stringify(body) });

  // Auth
  async function login(username, password) {
    const data = await request('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username, password }),
    });
    setToken(data.token);
    localStorage.setItem('bapi_user', JSON.stringify({ username: data.username, role: data.role }));
    return data;
  }

  function logout() {
    clearToken();
    window.location.href = 'login.html';
  }

  // Products (Public)
  // Fetch every page so lists are not cut off after the first 20 products
  async function getProducts() {
    const all = [];
    for (let page = 0; page < 50; page++) {
      const data = await request(`/products?page=${page}&size=100`);
      const items = data.content || data;
      all.push(...items);
      if (!data.content || data.last || items.length === 0) break;
    }
    return all;
  }
  async function getProduct(id) { return request(`/products/${encodeURIComponent(id)}`); }
  async function searchProducts(query) { return request(`/products/search?q=${encodeURIComponent(query)}`); }
  async function getProductsByCategory(category) { return request(`/products/category/${encodeURIComponent(category)}`); }
  async function getRecentProducts() { return request('/products/recent'); }

  // Products (Admin)
  async function createProduct(product) {
    return request('/admin/products', { method: 'POST', body: JSON.stringify(product) });
  }
  async function updateProduct(id, product) {
    return request(`/admin/products/${id}`, { method: 'PUT', body: JSON.stringify(product) });
  }
  async function deleteProduct(id) {
    return request(`/admin/products/${id}`, { method: 'DELETE' });
  }

  // Config
  async function getWhatsAppNumber() {
    const data = await request('/config/whatsapp');
    return data.whatsappNumber;
  }
  async function updateWhatsAppNumber(number) {
    return request('/admin/config/whatsapp', {
      method: 'PUT',
      body: JSON.stringify({ whatsappNumber: number }),
    });
  }

  async function getSiteSettings() {
    return request('/config/settings');
  }
  async function updateSiteSettings(settings) {
    return request('/admin/config/settings', {
      method: 'PUT',
      body: JSON.stringify(settings),
    });
  }

  // Gallery
  async function getGallery() { return request('/gallery'); }
  async function uploadGalleryImage(image) {
    return request('/gallery/admin/upload', {
      method: 'POST',
      body: JSON.stringify(image),
    });
  }
  async function deleteGalleryImage(id) {
    return request(`/gallery/admin/${id}`, { method: 'DELETE' });
  }


  // Categories
  async function getCategories() { return request('/categories'); }
  async function createCategory(category) {
    return request('/categories/admin', { method: 'POST', body: JSON.stringify(category) });
  }
  async function deleteCategory(id) {
    return request(`/categories/admin/${id}`, { method: 'DELETE' });
  }

  // ----- Legal & store info (public) -----
  const legal = {
    business: () => request('/legal/business'),
    policies: () => request('/legal/policies'),
    notice: () => request('/legal/notice'),
    policy: (type) => request(`/legal/policies/${encodeURIComponent(type)}`),
    checkoutOptions: () => request('/legal/checkout-options'),
  };

  // ----- Customer account -----
  function saveCustomer(data) {
    if (data.token) localStorage.setItem('bapi_ctoken', data.token);
    if (data.customer) localStorage.setItem('bapi_customer', JSON.stringify({ name: data.customer.name, email: data.customer.email }));
    return data;
  }
  const account = {
    isLoggedIn: isCustomerLoggedIn,
    logout: clearCustomer,
    async register(d) { return saveCustomer(await request('/customer/register', { method: 'POST', body: JSON.stringify(d) })); },
    async login(email, password) { return saveCustomer(await request('/customer/login', { method: 'POST', body: JSON.stringify({ email, password }) })); },
    me: () => C('/customer/me'),
    update: (d) => C('/customer/me', 'PUT', d),
    async changePassword(oldPassword, newPassword) { return saveCustomer(await C('/customer/change-password', 'POST', { oldPassword, newPassword })); },
    async logoutAll() { await C('/customer/logout-all', 'POST', {}); clearCustomer(); },
    setConsent: (type, granted, language) => C('/customer/consents', 'PUT', { type, granted, language }),
    async changeEmail(password, email) { const customer = await C('/customer/change-email', 'POST', { password, email }); saveCustomer({ customer }); return customer; },
    saveNominee: (d) => C('/customer/nominee', 'PUT', d),
    privacySummary: () => C('/customer/privacy-summary'),
    breachNotices: () => C('/customer/breach-notices'),
    pendingPolicies: () => C('/customer/pending-policies'),
    acceptPolicy: (type, version) => C('/customer/accept-policy', 'POST', { type, version }),
    exportData: () => C('/customer/data-export'),
    requestDeletion: (cancel) => C('/customer/delete-request', 'POST', { cancel: !!cancel }),
    orders: () => C('/orders'),
    order: (n) => C(`/orders/${encodeURIComponent(n)}`),
    placeOrder: (d) => C('/orders', 'POST', d),
    cancelOrder: (n, reason) => C(`/orders/${encodeURIComponent(n)}/cancel`, 'POST', { reason }),
    verifyPayment: (d) => C('/payments/verify', 'POST', d),
    returns: () => C('/customer/returns'),
    requestReturn: (d) => C('/customer/returns', 'POST', d),
    complaints: () => C('/customer/complaints'),
  };

  // ----- Grievances (public; a logged-in customer is linked automatically) -----
  const complaints = {
    file: (d) => request('/complaints', { method: 'POST', auth: 'customer', body: JSON.stringify(d) }),
    track: (ticket, email) => request('/complaints/track', { method: 'POST', body: JSON.stringify({ ticket, email }) }),
  };

  // ----- Staff operations -----
  const admin = {
    me: () => S('/auth/me'),
    changePassword: async (oldPassword, newPassword) => {
      const d = await S('/auth/change-password', 'POST', { oldPassword, newPassword });
      if (d.token) setToken(d.token);
      return d;
    },
    products: async () => (await S('/admin/products?size=500')).content,
    moderate: (id, hidden, note) => S(`/admin/products/${encodeURIComponent(id)}/moderation`, 'PUT', { hidden, note }),
    orders: (status) => S(`/admin/orders?size=100${status ? '&status=' + encodeURIComponent(status) : ''}`),
    orderCount: async (status) => { const p = await S(`/admin/orders?size=1&status=${encodeURIComponent(status)}`); return p.totalElements ?? p.page?.totalElements ?? 0; },
    order: (n) => S(`/admin/orders/${encodeURIComponent(n)}`),
    setOrderStatus: (n, d) => S(`/admin/orders/${encodeURIComponent(n)}/status`, 'PUT', d),
    returns: () => S('/admin/returns'),
    updateReturn: (n, d) => S(`/admin/returns/${encodeURIComponent(n)}`, 'PUT', d),
    complaints: () => S('/admin/complaints'),
    complaintContact: (t) => S(`/admin/complaints/${encodeURIComponent(t)}/contact`),
    respondComplaint: (t, d) => S(`/admin/complaints/${encodeURIComponent(t)}`, 'PUT', d),
    customers: (q) => S(`/admin/customers${q ? '?q=' + encodeURIComponent(q) : ''}`),
    customerContact: (id) => S(`/admin/customers/${encodeURIComponent(id)}/contact`),
    customer: (id) => S(`/admin/customers/${encodeURIComponent(id)}`),
    setCustomerActive: (id, active, reason) => S(`/admin/customers/${encodeURIComponent(id)}/status`, 'PUT', { active, reason }),
    eraseCustomer: (id) => S(`/admin/customers/${encodeURIComponent(id)}`, 'DELETE'),
    staff: () => S('/admin/staff'),
    createStaff: (d) => S('/admin/staff', 'POST', d),
    updateStaff: (id, d) => S(`/admin/staff/${encodeURIComponent(id)}`, 'PUT', d),
    deleteStaff: (id) => S(`/admin/staff/${encodeURIComponent(id)}`, 'DELETE'),
    saveBusiness: (d) => S('/admin/legal/business', 'PUT', d),
    policyHistory: (t) => S(`/admin/legal/policies/${encodeURIComponent(t)}/history`),
    publishPolicy: (t, d) => S(`/admin/legal/policies/${encodeURIComponent(t)}`, 'POST', d),
    security: () => S('/admin/security'),
    compliance: () => S('/admin/compliance'),
    audit: (page, severity) => S(`/admin/audit?page=${page || 0}${severity ? '&severity=' + severity : ''}`),
    runRetention: () => S('/admin/retention/run', 'POST', {}),
    visits: () => S('/admin/visits'),
    dpdp: () => S('/admin/dpdp'),
    saveProcessors: (list) => S('/admin/dpdp/processors', 'PUT', list),
    dpdpConfirm: (key, done) => S(`/admin/dpdp/confirm/${key}`, 'PUT', { done }),
    saveNotice: (lang, text) => S(`/admin/dpdp/notice/${lang}`, 'PUT', { text }),
    saveBreach: (b) => b.id ? S(`/admin/dpdp/breaches/${encodeURIComponent(b.id)}`, 'PUT', b) : S('/admin/dpdp/breaches', 'POST', b),
    breachStep: (id, step) => S(`/admin/dpdp/breaches/${encodeURIComponent(id)}/${step}`, 'POST', {}),
    breachContacts: (id) => S(`/admin/dpdp/breaches/${encodeURIComponent(id)}/contacts`),
    inactiveNoticeSent: (id) => S(`/admin/dpdp/inactive/${encodeURIComponent(id)}`, 'POST', {}),
    openClosed: (id, reason) => S(`/admin/dpdp/closed/${encodeURIComponent(id)}`, 'POST', { reason }),
    reportIncident: (summary, actions) => S('/admin/audit/incident', 'POST', { summary, actions }),
  };

  // Visitor count: no id is sent, only whether this browser was counted before
  const visit = (d) => request('/visits', { method: 'POST', body: JSON.stringify(d) });

  // Admin Stats
  async function getStats() { return request('/admin/stats'); }
  
  return {
    login, logout, isLoggedIn, getToken, clearToken,
    getProducts, getProduct, searchProducts, getProductsByCategory, getRecentProducts,
    createProduct, updateProduct, deleteProduct,
    getWhatsAppNumber, updateWhatsAppNumber,
    getStats, getSiteSettings, updateSiteSettings,
    getGallery, uploadGalleryImage, deleteGalleryImage,
    getCategories, createCategory, deleteCategory,
    legal, account, complaints, admin, visit,
  };

})();

// ========== Utility Functions ==========

/** Escape a value for safe use inside HTML text or a quoted attribute. */
function escapeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

/** Allow only http(s), relative, and data:image URLs in src attributes. */
function safeImageUrl(url) {
  const u = String(url ?? '').trim();
  if (/^data:image\//i.test(u) || /^https?:\/\//i.test(u) || /^[./]/.test(u) || /^[\w-]+\.(png|jpe?g|gif|webp|svg)$/i.test(u)) {
    return escapeHtml(u);
  }
  return escapeHtml(getPlaceholderImage());
}
function showToast(message, type = 'success') {
  let container = document.querySelector('.toast-container');
  if (!container) {
    container = document.createElement('div');
    container.className = 'toast-container';
    document.body.appendChild(container);
  }
  const toast = document.createElement('div');
  toast.className = `toast ${type}`;
  toast.textContent = message;
  container.appendChild(toast);
  setTimeout(() => { toast.style.opacity = '0'; setTimeout(() => toast.remove(), 300); }, 3500);
}

function formatPrice(price) {
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 0 }).format(price);
}

function getWhatsAppLink(number, productName, price) {
  const message = `Hello, I want to buy ${productName} for ${formatPrice(price)}. Please provide details.`;
  return `https://wa.me/${number}?text=${encodeURIComponent(message)}`;
}

function createSkeletonCards(count = 8) {
  let html = '';
  for (let i = 0; i < count; i++) {
    html += `<div class="skeleton-card"><div class="skeleton skeleton-image"></div><div class="skeleton-body"><div class="skeleton skeleton-line"></div><div class="skeleton skeleton-line"></div><div class="skeleton skeleton-line"></div></div></div>`;
  }
  return html;
}

function getPlaceholderImage() {
  return 'data:image/svg+xml,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="400" height="400" fill="%2316213E"><rect width="400" height="400"/><text x="50%" y="50%" font-family="sans-serif" font-size="18" fill="%236C6C8A" text-anchor="middle" dy=".3em">No Image</text></svg>');
}

function getCategoryIcon(category) {
  const icons = { 'CLOTHES': '👕', 'PHOTOS': '📸', 'STUDIO_ITEMS': '🎬' };
  return icons[category] || '📦';
}

function getCategoryLabel(category) {
  const labels = { 'CLOTHES': 'Clothes', 'PHOTOS': 'Photo Prints', 'STUDIO_ITEMS': 'Studio Items' };
  return labels[category] || category;
}

function fileToBase64(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = reject;
    reader.readAsDataURL(file);
  });
}
